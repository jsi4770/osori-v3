// 업로드 전 이미지 축소. 폰 스크린샷(2~4MB PNG)을 그대로 여러 장 올리면 서버 요청 한도(10MB)를 넘고,
// Gemini 응답도 느려진다. 긴 변을 MAX_EDGE로 줄이고 JPEG로 재인코딩한다(글자는 충분히 읽히는 해상도).
// 디코딩/인코딩 어느 단계든 실패하면(HEIC 미지원 브라우저 등) 원본을 그대로 돌려준다.
const MAX_EDGE = 2200;
const QUALITY = 0.85;
const SKIP_BELOW_BYTES = 600 * 1024; // 이미 작은 파일은 건드리지 않는다

export async function compressImage(file) {
  try {
    if (!file.type.startsWith('image/') || file.size < SKIP_BELOW_BYTES) return file;
    const bitmap = await createImageBitmap(file);
    const scale = Math.min(1, MAX_EDGE / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = '#fff'; // 투명 PNG가 JPEG에서 검게 나오지 않도록
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    bitmap.close?.();
    const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', QUALITY));
    if (!blob || blob.size >= file.size) return file; // 오히려 커지면 원본 유지
    return new File([blob], file.name.replace(/\.[^.]+$/, '') + '.jpg', { type: 'image/jpeg' });
  } catch {
    return file;
  }
}
