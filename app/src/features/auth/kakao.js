// 카카오 로그인 공통 설정. 인가 요청(LoginPage)과 토큰 교환(KakaoCallback)이
// 반드시 같은 redirect_uri 를 써야 하므로 한 곳에서 만든다.
// VITE_KAKAO_REDIRECT_URI 가 있으면 그 값으로 고정(카카오 콘솔 등록 값과 동일해야 함),
// 없으면 현재 접속 origin 기준.
export const KAKAO_REST_API_KEY = "0a83fd7608e0074b1c448e2add1f2632";

export const KAKAO_REDIRECT_URI =
  import.meta.env.VITE_KAKAO_REDIRECT_URI ||
  `${window.location.origin}/auth/kakao/callback`;

export const KAKAO_AUTH_URL =
  `https://kauth.kakao.com/oauth/authorize?client_id=${KAKAO_REST_API_KEY}` +
  `&redirect_uri=${encodeURIComponent(KAKAO_REDIRECT_URI)}&response_type=code&prompt=login`;
