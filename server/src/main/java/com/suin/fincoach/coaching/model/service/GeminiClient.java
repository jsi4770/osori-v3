package com.suin.fincoach.coaching.model.service;

import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import lombok.extern.slf4j.Slf4j;

// Gemini generateContent 호출 공통 인프라. 대화형 코칭(자유 텍스트)과 챌린지 추출(구조화 JSON)이
// 함께 사용하므로, systemInstruction/contents 조립과 HTTP 호출/응답 파싱을 여기 한 곳에 모은다.
@Component
@Slf4j
public class GeminiClient {

	@Value("${gemini.api.key:CHANGE_ME}")
	private String geminiApiKey;

	@Value("${gemini.model:gemini-3.5-flash-lite}")
	private String geminiModel;

	private static final String GEMINI_URL =
			"https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s";

	private final RestTemplate restTemplate = new RestTemplate();

	// 직전 호출이 한도 초과(429)로 실패했는지 — 스레드(요청)별로 보관해 호출부가 사용자에게 정확한 안내를 하게 한다.
	private static final ThreadLocal<Boolean> QUOTA_EXCEEDED = new ThreadLocal<>();

	// 직전 call()이 429로 끝났는지 읽고 지운다.
	public boolean consumeQuotaExceeded() {
		boolean v = Boolean.TRUE.equals(QUOTA_EXCEEDED.get());
		QUOTA_EXCEEDED.remove();
		return v;
	}
	private final JSONParser jsonParser = new JSONParser();

	// 자유 텍스트 응답(넛지/채팅/트렌드 코칭 멘트 등)
	public String generateText(String systemPrompt, JSONArray contents) {
		String responseBody = call(systemPrompt, contents, null);
		return responseBody == null ? null : parseText(responseBody);
	}

	// 구조화된 JSON 응답(챌린지 추출 등) — responseSchema로 응답 형식을 강제한다.
	public JSONObject generateStructured(String systemPrompt, JSONArray contents, JSONObject responseSchema) {
		String responseBody = call(systemPrompt, contents, responseSchema);
		if (responseBody == null) {
			return null;
		}
		String text = parseText(responseBody);
		if (text == null) {
			return null;
		}
		try {
			return (JSONObject) jsonParser.parse(text);
		} catch (Exception e) {
			log.warn("Gemini 구조화 응답 파싱 실패: {}", e.getMessage());
			return null;
		}
	}

	private String call(String systemPrompt, JSONArray contents, JSONObject responseSchema) {
		QUOTA_EXCEEDED.remove();
		try {
			JSONObject systemInstruction = new JSONObject();
			JSONArray sysParts = new JSONArray();
			sysParts.add(textPart(systemPrompt));
			systemInstruction.put("parts", sysParts);

			JSONObject body = new JSONObject();
			body.put("systemInstruction", systemInstruction);
			body.put("contents", contents);

			if (responseSchema != null) {
				JSONObject generationConfig = new JSONObject();
				generationConfig.put("responseMimeType", "application/json");
				generationConfig.put("responseSchema", responseSchema);
				body.put("generationConfig", generationConfig);
			}

			HttpHeaders headers = new HttpHeaders();
			headers.setContentType(MediaType.APPLICATION_JSON);
			HttpEntity<String> entity = new HttpEntity<>(body.toString(), headers);

			String url = String.format(GEMINI_URL, geminiModel, geminiApiKey);
			// 일시적 오류(429 한도/503 과부하/5xx)는 한 번만 재시도한다.
			for (int attempt = 1; attempt <= 2; attempt++) {
				try {
					ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);
					if (response.getStatusCode() == HttpStatus.OK) {
						return response.getBody();
					}
					log.warn("Gemini 응답 상태 이상: {}", response.getStatusCode());
					return null;
				} catch (HttpStatusCodeException e) {
					int code = e.getStatusCode().value();
					// 원인 파악용: 상태코드와 응답 본문(키는 URL에만 있고 본문엔 없음)을 남긴다.
					log.warn("Gemini 호출 실패 (시도 {}/2) status={} body={}", attempt, code, truncate(e.getResponseBodyAsString(), 600));
					if (code == 429) {
						QUOTA_EXCEEDED.set(true);
					}
					// 일일 한도 초과는 몇 초 뒤 재시도해도 소용없으므로 곧바로 포기한다.
					String errBody = e.getResponseBodyAsString();
					boolean dailyQuota = errBody != null && (errBody.contains("per day") || errBody.contains("PerDay"));
					boolean transientError = (code == 429 && !dailyQuota) || code >= 500;
					if (!transientError || attempt == 2) {
						return null;
					}
					Thread.sleep(1500);
				}
			}
		} catch (Exception e) {
			log.warn("Gemini 호출 실패: {}", e.toString());
		}
		return null;
	}

	private static String truncate(String s, int max) {
		return s == null ? null : (s.length() <= max ? s : s.substring(0, max) + "...");
	}

	private String parseText(String responseBody) {
		try {
			JSONObject root = (JSONObject) jsonParser.parse(responseBody);
			JSONArray candidates = (JSONArray) root.get("candidates");
			if (candidates == null || candidates.isEmpty()) {
				// 입력이 차단된 경우 promptFeedback.blockReason 에 이유가 담긴다.
				log.warn("Gemini 응답에 candidates 없음 promptFeedback={}", root.get("promptFeedback"));
				return null;
			}
			JSONObject content = (JSONObject) ((JSONObject) candidates.get(0)).get("content");
			if (content == null) {
				log.warn("Gemini 응답에 content 없음 finishReason={}", ((JSONObject) candidates.get(0)).get("finishReason"));
				return null;
			}
			JSONArray parts = (JSONArray) content.get("parts");
			if (parts == null || parts.isEmpty()) {
				return null;
			}
			String text = (String) ((JSONObject) parts.get(0)).get("text");
			return (text == null || text.isBlank()) ? null : text.trim();
		} catch (Exception e) {
			log.warn("Gemini 응답 파싱 실패: {}", e.getMessage());
			return null;
		}
	}

	public JSONObject textPart(String text) {
		JSONObject part = new JSONObject();
		part.put("text", text);
		return part;
	}

	public JSONObject turn(String role, String text) {
		JSONObject turn = new JSONObject();
		turn.put("role", role);
		JSONArray parts = new JSONArray();
		parts.add(textPart(text));
		turn.put("parts", parts);
		return turn;
	}

	public JSONObject userTurn(String text) {
		return turn("user", text);
	}

	// 이미지(스크린샷 등) 입력용 part — base64 인라인 데이터로 Gemini 비전에 전달한다.
	@SuppressWarnings("unchecked")
	public JSONObject inlineImagePart(String mimeType, byte[] data) {
		JSONObject inline = new JSONObject();
		inline.put("mime_type", mimeType);
		inline.put("data", java.util.Base64.getEncoder().encodeToString(data));
		JSONObject part = new JSONObject();
		part.put("inline_data", inline);
		return part;
	}

	@SuppressWarnings("unchecked")
	public JSONObject userTurnWithParts(java.util.List<JSONObject> parts) {
		JSONObject turn = new JSONObject();
		turn.put("role", "user");
		JSONArray arr = new JSONArray();
		arr.addAll(parts);
		turn.put("parts", arr);
		return turn;
	}

}
