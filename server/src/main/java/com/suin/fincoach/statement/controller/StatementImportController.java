package com.suin.fincoach.statement.controller;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.suin.fincoach.coaching.model.service.GeminiCallBudget;
import com.suin.fincoach.statement.model.StatementItem;
import com.suin.fincoach.statement.service.StatementImportService;

@RestController
@RequestMapping("/trans/import")
@CrossOrigin
public class StatementImportController {

	@Autowired
	private StatementImportService service;
	@Autowired
	private GeminiCallBudget geminiCallBudget;
	@Autowired
	private com.suin.fincoach.coaching.model.service.GeminiClient geminiClient;

	@Value("${coaching.llm.enabled:false}")
	private boolean llmEnabled;
	@Value("${coaching.llm.daily-limit:50}")
	private int dailyLimit;

	// 스크린샷 → 거래 목록(미리보기). 저장하지 않는다.
	@PostMapping("/parse")
	public ResponseEntity<?> parse(@RequestParam int userId, @RequestParam("images") List<MultipartFile> images) throws Exception {
		if (!llmEnabled) {
			return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
					.body(Map.of("message", "AI 기능이 현재 비활성화되어 있습니다."));
		}
		if (images == null || images.isEmpty() || images.size() > StatementImportService.MAX_IMAGES) {
			return ResponseEntity.badRequest()
					.body(Map.of("message", "이미지는 1~" + StatementImportService.MAX_IMAGES + "장까지 올릴 수 있어요."));
		}
		for (MultipartFile f : images) {
			String ct = f.getContentType();
			if (ct == null || !ct.startsWith("image/")) {
				return ResponseEntity.badRequest().body(Map.of("message", "이미지 파일만 올릴 수 있어요."));
			}
		}
		if (geminiCallBudget.incrementAndGetTodayCalls() > dailyLimit) {
			return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
					.body(Map.of("message", "오늘의 AI 호출 한도(" + dailyLimit + "회)를 초과했습니다. 잠시 후 다시 시도해주세요."));
		}
		List<StatementItem> items = service.parse(userId, images);
		if (items == null && geminiClient.consumeQuotaExceeded()) {
			// 읽기 실패와 구분: Gemini 사용량 한도(무료 티어 일일 한도 등)에 걸린 경우
			return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
					.body(Map.of("message", "AI 사용량 한도에 도달했어요. 잠시 후(또는 내일) 다시 시도해주세요."));
		}
		if (items == null) {
			return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
					.body(Map.of("message", "스크린샷을 읽지 못했어요. 다시 시도하거나 더 선명한 화면으로 올려주세요."));
		}
		return ResponseEntity.ok(Map.of("items", items));
	}

	// 미리보기에서 확정한 목록을 한 트랜잭션으로 저장.
	@PostMapping("/save")
	public ResponseEntity<?> save(@RequestBody Map<String, Object> body) {
		int userId = body.get("userId") instanceof Number ? ((Number) body.get("userId")).intValue() : 0;
		com.fasterxml.jackson.databind.ObjectMapper om = new com.fasterxml.jackson.databind.ObjectMapper();
		List<StatementItem> items = om.convertValue(body.get("items"),
				new com.fasterxml.jackson.core.type.TypeReference<List<StatementItem>>() {});
		if (userId <= 0 || items == null || items.isEmpty()) {
			return ResponseEntity.badRequest().body(Map.of("message", "저장할 내역이 없습니다."));
		}
		int saved = service.saveAll(userId, items);
		return ResponseEntity.ok(Map.of("saved", saved));
	}
}
