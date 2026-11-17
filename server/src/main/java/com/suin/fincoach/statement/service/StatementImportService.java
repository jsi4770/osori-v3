package com.suin.fincoach.statement.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.suin.fincoach.category.model.service.CategoryService;
import com.suin.fincoach.coaching.model.service.GeminiClient;
import com.suin.fincoach.statement.model.StatementItem;
import com.suin.fincoach.trans.model.vo.Mytrans;
import com.suin.fincoach.trans.service.TransService;

import lombok.extern.slf4j.Slf4j;

// 은행 앱 거래내역 스크린샷 → 일자별/건별 거래 목록(미리보기) → 일괄 저장.
@Service
@Slf4j
public class StatementImportService {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	public static final int MAX_IMAGES = 5;

	@Autowired
	private GeminiClient geminiClient;
	@Autowired
	private CategoryService categoryService;
	@Autowired
	private TransService transService;

	// 추출 실패(Gemini 오류/파싱 실패)면 null.
	public List<StatementItem> parse(int userId, List<MultipartFile> images) throws java.io.IOException {
		LocalDate today = LocalDate.now(KST);
		List<String> outCats = categoryService.getMergedCategories(userId, "OUT");
		List<String> inCats = categoryService.getMergedCategories(userId, "IN");

		List<JSONObject> parts = new ArrayList<>();
		parts.add(geminiClient.textPart("첨부된 은행 앱 거래내역 스크린샷에서 모든 거래를 추출하세요."));
		for (MultipartFile f : images) {
			String mime = f.getContentType() == null ? "image/png" : f.getContentType();
			parts.add(geminiClient.inlineImagePart(mime, f.getBytes()));
		}
		JSONArray contents = new JSONArray();
		contents.add(geminiClient.userTurnWithParts(parts));

		JSONObject res = geminiClient.generateStructured(systemPrompt(today, outCats, inCats), contents, schema(outCats, inCats));
		if (res == null || !(res.get("items") instanceof JSONArray)) {
			return null;
		}

		List<Mytrans> existing = transService.getMyTransactions(userId);
		List<StatementItem> items = new ArrayList<>();
		for (Object o : (JSONArray) res.get("items")) {
			JSONObject j = (JSONObject) o;
			StatementItem it = toItem(j, today, outCats, inCats);
			if (it == null) continue;
			it.setDuplicate(isDuplicate(existing, it));
			items.add(it);
		}
		// 일자 최신순 → 같은 날은 화면 순서 유지(안정 정렬)
		items.sort((a, b) -> b.getDate().compareTo(a.getDate()));
		return items;
	}

	@Transactional
	public int saveAll(int userId, List<StatementItem> items) {
		LocalDate today = LocalDate.now(KST);
		int saved = 0;
		for (StatementItem it : items) {
			LocalDate d = parseDate(it.getDate(), today);
			if (d == null || it.getAmount() <= 0 || it.getTitle() == null || it.getTitle().isBlank()) continue;
			Mytrans mt = Mytrans.builder()
					.userId(userId)
					.type("수입".equals(it.getType()) ? "수입" : "지출")
					.title(it.getTitle().trim())
					.transDate(d)
					.originalAmount(it.getAmount())
					.category(it.getCategory() == null || it.getCategory().isBlank() ? "기타" : it.getCategory())
					.isShared("N")
					.excludeAnalysis("N")
					.currency("KRW")
					.build();
			saved += transService.myTransSave(mt);
		}
		return saved;
	}

	private StatementItem toItem(JSONObject j, LocalDate today, List<String> outCats, List<String> inCats) {
		Object amt = j.get("amount");
		int amount = amt instanceof Number ? Math.abs(((Number) amt).intValue()) : 0;
		LocalDate d = parseDate(j.get("date") == null ? null : String.valueOf(j.get("date")), today);
		String title = j.get("title") == null ? "" : String.valueOf(j.get("title")).trim();
		if (amount <= 0 || d == null || title.isEmpty()) return null;
		boolean income = "수입".equals(String.valueOf(j.get("type")));
		String cat = j.get("category") == null ? "기타" : String.valueOf(j.get("category"));
		List<String> allowed = income ? inCats : outCats;
		if (!allowed.contains(cat)) cat = allowed.contains("기타") ? "기타" : allowed.get(0);
		return StatementItem.builder().date(d.toString()).title(title).amount(amount)
				.type(income ? "수입" : "지출").category(cat).build();
	}

	// 파싱 실패 → null, 미래 날짜(연도 추정 오류) → 오늘로 당김이 아니라 한 해 전으로 보정
	private LocalDate parseDate(String s, LocalDate today) {
		if (s == null) return null;
		try {
			LocalDate d = LocalDate.parse(s.trim());
			if (d.isAfter(today)) d = d.minusYears(1);
			return d.isAfter(today) ? null : d;
		} catch (Exception e) {
			return null;
		}
	}

	private boolean isDuplicate(List<Mytrans> existing, StatementItem it) {
		if (existing == null) return false;
		String type = it.getType();
		return existing.stream().anyMatch(m -> m.getTransDate() != null
				&& m.getTransDate().toString().equals(it.getDate())
				&& m.getOriginalAmount() == it.getAmount()
				&& Objects.equals(m.getType(), type)
				&& m.getTitle() != null && m.getTitle().trim().equals(it.getTitle()));
	}

	private String systemPrompt(LocalDate today, List<String> outCats, List<String> inCats) {
		return "당신은 은행/카드 앱의 거래내역 목록 스크린샷을 구조화 데이터로 옮기는 도우미입니다. "
				+ "오늘 날짜는 " + today + "입니다. 화면에 보이는 모든 거래를 빠짐없이 한 건씩 추출하세요. "
				+ "날짜는 yyyy-MM-dd로 쓰고, 연도가 화면에 없으면 오늘 기준 가장 최근의(미래가 아닌) 날짜로 추정하세요. "
				+ "날짜 구분선(예: '11월 14일') 아래의 거래는 그 날짜에 속합니다. "
				+ "금액은 부호 없는 양의 정수(원)입니다. 출금/결제/이체 보냄은 type=지출, 입금/급여/이체 받음은 type=수입입니다. "
				+ "title은 가맹점명 또는 적요(보낸/받는 사람)입니다. 잔액·누적합계·광고·상단 요약 값은 거래가 아니므로 제외하세요. "
				+ "여러 이미지에 같은 거래가 겹쳐 보이면 한 번만 포함하세요. "
				+ "지출 카테고리는 [" + String.join(", ", outCats) + "] 중에서, 수입 카테고리는 ["
				+ String.join(", ", inCats) + "] 중에서만 고르고 애매하면 '기타'로 하세요.";
	}

	@SuppressWarnings("unchecked")
	private JSONObject schema(List<String> outCats, List<String> inCats) {
		java.util.Set<String> all = new java.util.LinkedHashSet<>(outCats);
		all.addAll(inCats);
		JSONObject category = new JSONObject();
		category.put("type", "STRING");
		JSONArray catEnum = new JSONArray();
		catEnum.addAll(all);
		category.put("enum", catEnum);

		JSONObject type = new JSONObject();
		type.put("type", "STRING");
		JSONArray typeEnum = new JSONArray();
		typeEnum.add("지출");
		typeEnum.add("수입");
		type.put("enum", typeEnum);

		JSONObject props = new JSONObject();
		props.put("date", str());
		props.put("title", str());
		JSONObject amount = new JSONObject();
		amount.put("type", "INTEGER");
		props.put("amount", amount);
		props.put("type", type);
		props.put("category", category);

		JSONObject item = new JSONObject();
		item.put("type", "OBJECT");
		item.put("properties", props);
		JSONArray req = new JSONArray();
		req.add("date"); req.add("title"); req.add("amount"); req.add("type"); req.add("category");
		item.put("required", req);

		JSONObject items = new JSONObject();
		items.put("type", "ARRAY");
		items.put("items", item);

		JSONObject root = new JSONObject();
		root.put("type", "OBJECT");
		JSONObject rootProps = new JSONObject();
		rootProps.put("items", items);
		root.put("properties", rootProps);
		JSONArray rootReq = new JSONArray();
		rootReq.add("items");
		root.put("required", rootReq);
		return root;
	}

	@SuppressWarnings("unchecked")
	private JSONObject str() {
		JSONObject o = new JSONObject();
		o.put("type", "STRING");
		return o;
	}
}
