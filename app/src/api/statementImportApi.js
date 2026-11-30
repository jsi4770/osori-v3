import api from "./axios";
import { compressImage } from "./compressImage";

export const statementImportApi = {

    // 스크린샷(최대 5장) → 추출된 거래 목록(저장 전 미리보기용)
    parse: async ({ userId, files }) => {
        const form = new FormData();
        form.append('userId', userId);
        const small = await Promise.all(files.map(compressImage));
        small.forEach((f) => form.append('images', f));
        const response = await api.post('/trans/import/parse', form, {
            headers: { 'Content-Type': 'multipart/form-data' },
            timeout: 60000,
        });
        return response.data;
    },

    save: async ({ userId, items }) => {
        const response = await api.post('/trans/import/save', { userId, items });
        return response.data;
    },
};

export default statementImportApi;
