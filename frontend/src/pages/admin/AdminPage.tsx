import { useCallback, useEffect, useState } from 'react';
import { api, type CourseStat, type DeviceRequest, type ImportKind, type ImportResult } from '../../api';
import { PortalLayout } from '../../components/PortalLayout';
import './admin.css';

type Tab = 'devices' | 'import' | 'stats';

const TABS: { key: Tab; label: string }[] = [
  { key: 'devices', label: '기기 변경 요청' },
  { key: 'import', label: '일괄 등록' },
  { key: 'stats', label: '강의 통계' },
];

const IMPORTS: Record<ImportKind, { label: string; columns: string; example: string }> = {
  users: {
    label: '사용자',
    columns: '학번(또는 P로 시작하는 교번),이름,초기 비밀번호',
    example: '학번,이름,비밀번호\n202600011,김학생,changeme123\nP2026010,이교수,changeme123',
  },
  courses: {
    label: '강의',
    columns: '과목명,분반,학기,담당 교번,강의실(선택),시간(선택)',
    example: '과목명,분반,학기,교번,강의실,시간\n자료구조,A,2026-2,P2026010,공학관 301호,화 13:00–15:50',
  },
  enrollments: {
    label: '수강생',
    columns: '강의번호(강의 통계 탭의 번호),학번',
    example: '강의번호,학번\n3,202600011',
  },
};

const errorOf = (e: unknown, fallback: string) => (e instanceof Error ? e.message : fallback);
const dateTime = (iso: string) =>
  new Date(iso).toLocaleString('ko-KR', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false });

export function AdminPage() {
  const [tab, setTab] = useState<Tab>('devices');
  return (
    <PortalLayout>
      <div className="page-head">
        <h1 className="page-title">관리자</h1>
      </div>
      <div className="segmented admin-tabs">
        {TABS.map((t) => (
          <button key={t.key} className={tab === t.key ? 'active' : ''} onClick={() => setTab(t.key)}>
            {t.label}
          </button>
        ))}
      </div>
      {tab === 'devices' && <DevicesTab />}
      {tab === 'import' && <ImportTab />}
      {tab === 'stats' && <StatsTab />}
    </PortalLayout>
  );
}

function DevicesTab() {
  const [items, setItems] = useState<DeviceRequest[] | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setItems(await api.getDeviceRequests());
    } catch (e) {
      setError(errorOf(e, '요청을 불러오지 못했어요'));
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const decide = async (r: DeviceRequest, approve: boolean) => {
    setBusy(r.id);
    setError('');
    try {
      await api.decideDeviceRequest(r.id, approve);
      setItems((prev) => prev?.filter((x) => x.id !== r.id) ?? null);
    } catch (e) {
      setError(errorOf(e, '처리하지 못했어요'));
    } finally {
      setBusy(null);
    }
  };

  return (
    <section className="card admin-card">
      {error && <p className="error-text">{error}</p>}
      {items?.length === 0 && <p className="empty">대기 중인 기기 변경 요청이 없어요</p>}
      {items?.map((r) => (
        <div key={r.id} className="admin-row">
          <div className="admin-who">
            <b>{r.name}</b>
            <span className="num">{r.number}</span>
            <span className="num">{dateTime(r.createdAt)} 요청</span>
          </div>
          <button className="btn btn-primary btn-sm" disabled={busy === r.id} onClick={() => decide(r, true)}>
            승인
          </button>
          <button className="btn btn-grey btn-sm" disabled={busy === r.id} onClick={() => decide(r, false)}>
            거절
          </button>
        </div>
      ))}
    </section>
  );
}

function ImportTab() {
  const [kind, setKind] = useState<ImportKind>('users');
  const [csv, setCsv] = useState('');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<ImportResult | null>(null);
  const [error, setError] = useState('');

  const loadFile = async (file: File | undefined) => {
    if (!file) return;
    setCsv(await file.text());
  };

  const submit = async () => {
    setBusy(true);
    setError('');
    setResult(null);
    try {
      setResult(await api.importCsv(kind, csv));
    } catch (e) {
      setError(errorOf(e, '등록하지 못했어요'));
    } finally {
      setBusy(false);
    }
  };

  const info = IMPORTS[kind];
  return (
    <section className="card admin-card admin-import">
      <div className="segmented admin-kinds">
        {(Object.keys(IMPORTS) as ImportKind[]).map((k) => (
          <button
            key={k}
            className={kind === k ? 'active' : ''}
            onClick={() => {
              setKind(k);
              setResult(null);
            }}
          >
            {IMPORTS[k].label}
          </button>
        ))}
      </div>
      <p className="admin-hint">
        열 순서: <b>{info.columns}</b>. 첫 줄이 제목이면 건너뛰고, 이미 있는 항목은 건너뛰어요.
      </p>
      <textarea
        className="input admin-csv num"
        rows={10}
        placeholder={info.example}
        value={csv}
        onChange={(e) => setCsv(e.target.value)}
      />
      <div className="admin-import-actions">
        <label className="btn btn-grey btn-sm">
          CSV 파일 열기
          <input type="file" accept=".csv,text/csv" hidden onChange={(e) => void loadFile(e.target.files?.[0])} />
        </label>
        <button className="btn btn-primary btn-sm" disabled={busy || !csv.trim()} onClick={submit}>
          {busy ? '등록하는 중' : '등록하기'}
        </button>
      </div>
      {error && <p className="error-text">{error}</p>}
      {result && (
        <div className="admin-result">
          <p className="num">
            새로 등록 {result.created}건 · 건너뜀 {result.skipped}건 · 오류 {result.errors.length}건
          </p>
          {result.errors.length > 0 && (
            <ul>
              {result.errors.map((e) => (
                <li key={e}>{e}</li>
              ))}
            </ul>
          )}
        </div>
      )}
    </section>
  );
}

function StatsTab() {
  const [items, setItems] = useState<CourseStat[] | null>(null);
  const [error, setError] = useState('');

  useEffect(() => {
    api
      .getCourseStats()
      .then(setItems)
      .catch((e) => setError(errorOf(e, '통계를 불러오지 못했어요')));
  }, []);

  return (
    <section className="card admin-card">
      {error && <p className="error-text">{error}</p>}
      {items?.length === 0 && <p className="empty">등록된 강의가 없어요</p>}
      {items && items.length > 0 && (
        <div className="admin-scroll">
          <table className="admin-table num">
            <thead>
              <tr>
                <th>번호</th>
                <th>과목</th>
                <th>학기</th>
                <th>교수</th>
                <th>수강생</th>
                <th>출석 횟수</th>
                <th>출석률</th>
              </tr>
            </thead>
            <tbody>
              {items.map((c) => (
                <tr key={c.courseId}>
                  <td>{c.courseId}</td>
                  <td>
                    {c.name} {c.section}반
                  </td>
                  <td>{c.semester}</td>
                  <td>{c.professorName}</td>
                  <td>{c.students}</td>
                  <td>{c.sessions}</td>
                  <td>
                    <span className="admin-bar">
                      <span style={{ width: `${Math.min(100, c.rate)}%` }} />
                    </span>
                    {c.rate}%
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
