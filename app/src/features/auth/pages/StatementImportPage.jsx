import React, { useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import statementImportApi from '../../../api/statementImportApi';
import { useAuth } from '../../../context/AuthContext';
import { useFeedback } from '../../../context/FeedbackContext';
import { EXPENSE_CATEGORIES, INCOME_CATEGORIES } from '../../../constants/categories';
import './StatementImportPage.css';

const MAX_IMAGES = 5;
const won = (n) => Number(n).toLocaleString('ko-KR') + '원';

// 은행 앱 거래내역 스크린샷 → 일자별/건별 미리보기 → 선택한 건만 거래내역에 일괄 저장.
export default function StatementImportPage() {
  const { user } = useAuth();
  const { toast } = useFeedback();
  const navigate = useNavigate();
  const inputRef = useRef(null);

  const [files, setFiles] = useState([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  // 미리보기 행: { ...item, id, checked }
  const [rows, setRows] = useState(null);

  const addFiles = (list) => {
    const imgs = Array.from(list || []).filter((f) => f.type.startsWith('image/'));
    setFiles((prev) => [...prev, ...imgs].slice(0, MAX_IMAGES));
    setRows(null);
  };

  const analyze = async () => {
    if (!files.length || loading) return;
    setLoading(true);
    try {
      const data = await statementImportApi.parse({ userId: user?.userId, files });
      const items = (data.items || []).map((it, i) => ({ ...it, id: i, checked: !it.duplicate }));
      if (!items.length) toast('거래내역을 찾지 못했어요. 목록이 보이는 화면으로 다시 올려주세요.', { type: 'error' });
      setRows(items);
    } catch (e) {
      toast(
        e?.response?.data?.message
          || (e?.response?.status === 413 ? '사진 용량이 너무 커요. 장수를 줄여서 다시 올려주세요.' : '분석에 실패했어요. 잠시 후 다시 시도해주세요.'),
        { type: 'error' });
    } finally {
      setLoading(false);
    }
  };

  const patch = (id, changes) => setRows((prev) => prev.map((r) => (r.id === id ? { ...r, ...changes } : r)));

  const grouped = useMemo(() => {
    const map = new Map();
    (rows || []).forEach((r) => {
      if (!map.has(r.date)) map.set(r.date, []);
      map.get(r.date).push(r);
    });
    return Array.from(map.entries());
  }, [rows]);

  const selected = (rows || []).filter((r) => r.checked);
  const outSum = selected.filter((r) => r.type === '지출').reduce((s, r) => s + r.amount, 0);
  const inSum = selected.filter((r) => r.type === '수입').reduce((s, r) => s + r.amount, 0);

  const save = async () => {
    if (!selected.length || saving) return;
    setSaving(true);
    try {
      const items = selected.map(({ date, title, amount, type, category }) => ({ date, title, amount, type, category }));
      const res = await statementImportApi.save({ userId: user?.userId, items });
      toast(`${res.saved}건을 저장했어요!`, { type: 'success' });
      navigate('/mypage/calendarView');
    } catch {
      toast('저장 중 오류가 발생했어요.', { type: 'error' });
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="si-wrap">
      <h2 className="si-title">거래내역 스크린샷으로 가져오기</h2>
      <p className="si-desc">은행 앱의 거래내역 목록 화면을 캡처해 올리면 일자별·건별로 정리해 드려요. 저장 전에 확인하고 고칠 수 있어요.</p>

      <div className="si-drop" role="button" tabIndex={0}
        onClick={() => inputRef.current.click()}
        onKeyDown={(e) => (e.key === 'Enter' || e.key === ' ') && inputRef.current.click()}
        onDragOver={(e) => e.preventDefault()}
        onDrop={(e) => { e.preventDefault(); addFiles(e.dataTransfer.files); }}>
        스크린샷 선택 또는 드래그 (최대 {MAX_IMAGES}장)
        <input ref={inputRef} type="file" accept="image/*" multiple hidden
          onChange={(e) => { addFiles(e.target.files); e.target.value = ''; }} />
      </div>

      {files.length > 0 && (
        <div className="si-thumbs">
          {files.map((f, i) => (
            <div key={i} className="si-thumb">
              <img src={URL.createObjectURL(f)} alt={`스크린샷 ${i + 1}`} />
              <button type="button" aria-label="삭제" onClick={() => { setFiles(files.filter((_, j) => j !== i)); setRows(null); }}>×</button>
            </div>
          ))}
        </div>
      )}

      <button type="button" className="si-primary" disabled={!files.length || loading} onClick={analyze}>
        {loading ? '분석 중이에요…' : '거래내역 읽기'}
      </button>

      {rows && rows.length > 0 && (
        <>
          <div className="si-summary">
            선택 {selected.length}/{rows.length}건 · 지출 {won(outSum)}{inSum > 0 && ` · 수입 ${won(inSum)}`}
          </div>
          {grouped.map(([date, list]) => (
            <section key={date} className="si-day">
              <h3>{date}</h3>
              {list.map((r) => (
                <div key={r.id} className={`si-row ${r.checked ? '' : 'is-off'}`}>
                  <input type="checkbox" checked={r.checked} onChange={(e) => patch(r.id, { checked: e.target.checked })} aria-label="저장 대상" />
                  <input className="si-title-input" value={r.title} onChange={(e) => patch(r.id, { title: e.target.value })} />
                  <select value={r.type} onChange={(e) => patch(r.id, { type: e.target.value, category: '기타' })}>
                    <option>지출</option><option>수입</option>
                  </select>
                  <select value={r.category} onChange={(e) => patch(r.id, { category: e.target.value })}>
                    {(r.type === '수입' ? INCOME_CATEGORIES : EXPENSE_CATEGORIES).map((c) => <option key={c}>{c}</option>)}
                  </select>
                  <input className="si-amount" type="number" min="1" value={r.amount}
                    onChange={(e) => patch(r.id, { amount: Math.max(0, Number(e.target.value) || 0) })} />
                  {r.duplicate && <span className="si-dup">중복 의심</span>}
                </div>
              ))}
            </section>
          ))}
          <button type="button" className="si-primary" disabled={!selected.length || saving} onClick={save}>
            {saving ? '저장 중…' : `${selected.length}건 거래내역에 저장`}
          </button>
        </>
      )}
    </div>
  );
}
