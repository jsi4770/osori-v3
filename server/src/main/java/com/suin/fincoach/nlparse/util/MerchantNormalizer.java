package com.suin.fincoach.nlparse.util;

import java.util.Map;
import java.util.Set;

// 가맹점 이름 정규화. 표기 흔들림("스벅"/"스타벅스"/"스타 벅스")을 하나의 대표명으로 모으고,
// "편의점/약국"처럼 특정 가게가 아닌 범용명사는 가맹점으로 취급하지 않는다(캐시 오염 방지).
public final class MerchantNormalizer {

	private MerchantNormalizer() {
	}

	// 범용명사: 가맹점이 아니라 업종/장소 이름. 비교는 공백 제거 + 소문자 기준.
	private static final Set<String> GENERIC_NOUNS = Set.of(
			"편의점", "약국", "미용실", "미용", "병원", "의원", "마트", "슈퍼", "슈퍼마켓", "식당", "음식점",
			"카페", "커피숍", "빵집", "제과점", "서점", "문구점", "세탁소", "주유소", "정류장", "백화점",
			"시장", "전통시장", "헬스장", "학원", "은행", "회사", "가게", "술집", "주점", "치킨집", "분식집",
			"고깃집", "노래방", "pc방", "피시방", "찜질방", "목욕탕", "택시", "버스", "지하철", "온라인",
			"인터넷", "배달", "앱", "집", "학교", "친구", "엄마", "아빠", "부모님");

	// 별칭 -> 대표명 (키는 공백 제거 + 소문자).
	private static final Map<String, String> ALIASES = Map.ofEntries(
			Map.entry("스벅", "스타벅스"),
			Map.entry("starbucks", "스타벅스"),
			Map.entry("맥날", "맥도날드"),
			Map.entry("mcdonalds", "맥도날드"),
			Map.entry("버거킹", "버거킹"),
			Map.entry("롯리", "롯데리아"),
			Map.entry("kfc", "KFC"),
			Map.entry("cu", "CU"),
			Map.entry("씨유", "CU"),
			Map.entry("gs25", "GS25"),
			Map.entry("지에스25", "GS25"),
			Map.entry("세븐일레븐", "세븐일레븐"),
			Map.entry("세븐", "세븐일레븐"),
			Map.entry("이마트24", "이마트24"),
			Map.entry("투썸", "투썸플레이스"),
			Map.entry("이디야커피", "이디야"),
			Map.entry("컴포즈커피", "컴포즈"),
			Map.entry("올영", "올리브영"),
			Map.entry("쿠팡이츠", "쿠팡이츠"),
			Map.entry("배민", "배달의민족"),
			Map.entry("baemin", "배달의민족"),
			Map.entry("카카오택시", "카카오T"),
			Map.entry("카카오t", "카카오T"),
			Map.entry("카택", "카카오T"),
			Map.entry("넷플", "넷플릭스"),
			Map.entry("netflix", "넷플릭스"),
			Map.entry("유튜브프리미엄", "유튜브프리미엄"),
			Map.entry("다이소", "다이소"));

	private static String key(String merchant) {
		return merchant.replaceAll("\\s+", "").toLowerCase();
	}

	// 범용명사면 true.
	public static boolean isGeneric(String merchant) {
		return merchant == null || merchant.isBlank() || GENERIC_NOUNS.contains(key(merchant));
	}

	// 표시/저장용 대표명. 별칭이 없으면 앞뒤 공백만 정리한 원본.
	public static String canonical(String merchant) {
		if (merchant == null) {
			return null;
		}
		String trimmed = merchant.trim();
		String alias = ALIASES.get(key(trimmed));
		return alias != null ? alias : trimmed;
	}

	// 캐시 키용: 대표명 -> 공백 제거 + 소문자.
	public static String cacheKey(String merchant) {
		return key(canonical(merchant));
	}
}
