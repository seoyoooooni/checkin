import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, type MyAttendance, type MyStanding } from '../../api';
import { IconChevron } from '../../components/icons';
import { Modal } from '../../components/Modal';
import { PortalLayout } from '../../components/PortalLayout';
import { RiskBadge, riskMessage } from '../../components/RiskBadge';
import { StatusBadge } from '../../components/StatusBadge';
import './student.css';

const CORRECTION_DAYS = 14;

const dateTime = (iso: string) =>
  new Date(iso).toLocaleString('ko-KR', {
    month: 'numeric',
    day: 'numeric',
    weekday: 'short',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });

export function MyAttendancePage() {
  const [items, setItems] = useState<MyAttendance[] | null>(null);
  const [standings, setStandings] = useState<MyStanding[]>([]);
  const [error, setError] = useState('');
  const [target, setTarget] = useState<MyAttendance | null>(null);
  const [reason, setReason] = useState('');
  const [sending, setSending] = useState(false);
  const [sendError, setSendError] = useState('');
  const [requested, setRequested] = useState<Set<string>>(new Set());

  useEffect(() => {
    api
      .getMyAttendance()
      .then(setItems)
      .catch((e) => setError(e instanceof Error ? e.message : '출석 기록을 불러오지 못했어요'));
    api
      .getMyStandings()
      .then(setStandings)
      .catch(() => {});
  }, []);

  const requestOf = (it: MyAttendance) => (requested.has(it.sessionId) ? 'PENDING' : it.requestStatus ?? null);

  const canRequest = (it: MyAttendance) =>
    (it.status === 'ABSENT' || it.status === 'LATE') &&
    !requestOf(it) &&
    Date.now() - Date.parse(it.startedAt) < CORRECTION_DAYS * 86_400_000;

  const send = async () => {
    if (!target) return;
    setSending(true);
    setSendError('');
    try {
      await api.requestManual(target.sessionId, reason.trim());
      setRequested((prev) => new Set(prev).add(target.sessionId));
      setTarget(null);
      setReason('');
    } catch (e) {
      setSendError(e instanceof Error ? e.message : '요청을 보내지 못했어요');
    } finally {
      setSending(false);
    }
  };

  return (
    <PortalLayout>
      <nav className="breadcrumb">
        <Link to="/student">내 수강 과목</Link>
        <IconChevron size={14} />
        <span>내 출석 기록</span>
      </nav>
      <div className="page-head">
        <h1 className="page-title">내 출석 기록</h1>
      </div>

      {error && <div className="card empty">{error}</div>}
      {!items && !error && <div className="card skeleton" style={{ height: 240 }} />}
      {items?.length === 0 && <div className="card empty">아직 출석 기록이 없어요</div>}

      {standings.some((t) => t.standing.sessions > 0) && (
        <div className="course-grid my-tally">
          {standings
            .filter((t) => t.standing.sessions > 0)
            .map(({ courseId, courseName, policy, standing: s }) => (
              <article key={courseId} className={`card course-card my-standing risk-${s.risk.toLowerCase()}`}>
                <div className="my-standing-head">
                  <h3 className="course-name">{courseName}</h3>
                  <RiskBadge risk={s.risk} />
                </div>
                <p className="course-sub num">
                  출석 {s.present} · 지각 {s.late} · 결석 {s.absent} / {s.sessions}회
                </p>
                <p className="my-rate num">{s.rate}%</p>
                <p className="my-warning num">
                  {riskMessage(s)}
                  <span>
                    환산 결석 {s.effectiveAbsences}/{policy.failAbsences}
                    {policy.latesPerAbsence > 0 && ` · 지각 ${policy.latesPerAbsence}회 = 결석 1회`}
                  </span>
                </p>
              </article>
            ))}
        </div>
      )}

      {items && items.length > 0 && (
        <section className="card my-list">
          {items.map((it) => (
            <div key={it.sessionId} className="my-row">
              <div className="my-when">
                <b>{it.courseName}</b>
                <span className="num">{dateTime(it.startedAt)}</span>
              </div>
              {it.sessionOpen && it.status === 'ABSENT' ? (
                <span className="badge badge-live">진행 중</span>
              ) : it.status === 'SUSPICIOUS' ? (
                <span className="badge badge-suspicious">확인 중</span>
              ) : (
                <StatusBadge status={it.status} />
              )}
              <span className="my-extra">
                {it.manual ? (
                  <span className="my-manual">정정됨</span>
                ) : requestOf(it) === 'PENDING' ? (
                  <span className="my-manual">요청함</span>
                ) : requestOf(it) === 'REJECTED' ? (
                  <span className="my-manual my-rejected">요청 거절됨</span>
                ) : canRequest(it) && !it.sessionOpen ? (
                  <button className="btn btn-text btn-sm" onClick={() => setTarget(it)}>
                    정정 요청
                  </button>
                ) : null}
              </span>
            </div>
          ))}
        </section>
      )}

      <Modal
        open={!!target}
        onClose={() => !sending && setTarget(null)}
        title="출석 정정을 요청할까요?"
        actions={
          <>
            <button className="btn btn-grey" onClick={() => setTarget(null)} disabled={sending}>
              취소
            </button>
            <button className="btn btn-primary" onClick={send} disabled={sending}>
              {sending ? '보내는 중' : '요청 보내기'}
            </button>
          </>
        }
      >
        <p className="modal-desc">
          {target && `${target.courseName} ${dateTime(target.startedAt)} 수업`}
        </p>
        <textarea
          className="input my-reason"
          rows={3}
          maxLength={200}
          placeholder="사유 (예: 출석 신호를 받지 못했어요)"
          value={reason}
          onChange={(e) => setReason(e.target.value)}
        />
        {sendError && <p className="error-text">{sendError}</p>}
      </Modal>
    </PortalLayout>
  );
}
