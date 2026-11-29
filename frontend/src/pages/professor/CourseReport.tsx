import { useCallback, useEffect, useState } from 'react';
import { api, type AttendancePolicy, type CourseReport as Report } from '../../api';
import { Modal } from '../../components/Modal';
import { RateChart } from '../../components/RateChart';
import { RiskBadge } from '../../components/RiskBadge';
import './report.css';

interface Props {
  courseId: string;
  refreshKey?: unknown;
}

export function CourseReport({ courseId, refreshKey }: Props) {
  const [report, setReport] = useState<Report | null>(null);
  const [error, setError] = useState('');
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState<AttendancePolicy>({ failAbsences: 4, latesPerAbsence: 3 });
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState('');
  const [onlyRisky, setOnlyRisky] = useState(false);

  const load = useCallback(async () => {
    try {
      setReport(await api.getCourseReport(courseId));
      setError('');
    } catch (e) {
      setError(e instanceof Error ? e.message : '통계를 불러오지 못했어요');
    }
  }, [courseId]);

  useEffect(() => {
    void load();
  }, [load, refreshKey]);

  const openEditor = () => {
    if (report) setDraft(report.policy);
    setSaveError('');
    setEditing(true);
  };

  const save = async () => {
    setSaving(true);
    setSaveError('');
    try {
      await api.updatePolicy(courseId, draft);
      await load();
      setEditing(false);
    } catch (e) {
      setSaveError(e instanceof Error ? e.message : '기준을 저장하지 못했어요');
    } finally {
      setSaving(false);
    }
  };

  if (error) return <section className="card report empty">{error}</section>;
  if (!report) return <section className="card report skeleton" style={{ height: 240 }} />;

  const { policy } = report;
  const students = onlyRisky ? report.students.filter((s) => s.standing.risk !== 'SAFE') : report.students;

  return (
    <section className="card report">
      <div className="report-head">
        <div>
          <h2 className="card-title">출석 통계</h2>
          <p className="report-policy">
            결석 {policy.failAbsences}회부터 F
            {policy.latesPerAbsence > 0 ? ` · 지각 ${policy.latesPerAbsence}회 = 결석 1회` : ' · 지각은 결석으로 안 쳐요'}
          </p>
        </div>
        <button className="btn btn-grey btn-sm" onClick={openEditor}>
          기준 설정
        </button>
      </div>

      <div className="report-tiles num">
        <div className="report-tile">
          <span>평균 출석률</span>
          <b>{report.sessions.length ? `${report.averageRate}%` : '-'}</b>
        </div>
        <div className="report-tile">
          <span>끝난 수업</span>
          <b>{report.sessions.length}회</b>
        </div>
        <div className="report-tile warn">
          <span>경고</span>
          <b>{report.warningCount}명</b>
        </div>
        <div className="report-tile fail">
          <span>F 위험</span>
          <b>{report.failCount}명</b>
        </div>
      </div>

      {report.sessions.length === 0 ? (
        <p className="empty">출석을 한 번 끝내면 통계가 보여요</p>
      ) : (
        <>
          <div className="report-chart">
            <RateChart sessions={report.sessions} average={report.averageRate} />
          </div>

          <div className="report-list-head">
            <h3 className="card-title">학생별 현황</h3>
            <label className="report-filter">
              <input type="checkbox" checked={onlyRisky} onChange={(e) => setOnlyRisky(e.target.checked)} />
              경고·F 위험만 보기
            </label>
          </div>
          <div className="history-scroll">
            <table className="history-table num">
              <thead>
                <tr>
                  <th>학생</th>
                  <th>출석</th>
                  <th>지각</th>
                  <th>결석</th>
                  <th>의심</th>
                  <th>출석률</th>
                  <th>환산 결석</th>
                  <th>상태</th>
                </tr>
              </thead>
              <tbody>
                {students.map(({ userId, number, name, standing: s }) => (
                  <tr key={userId} className={`risk-row-${s.risk.toLowerCase()}`}>
                    <td>
                      <b>{name}</b> <span className="report-number">{number}</span>
                    </td>
                    <td>{s.present}</td>
                    <td>{s.late}</td>
                    <td>{s.absent}</td>
                    <td>{s.suspicious}</td>
                    <td>
                      <span className="rate-cell">
                        <span className="rate-track">
                          <span style={{ width: `${s.rate}%` }} />
                        </span>
                        {s.rate}%
                      </span>
                    </td>
                    <td>
                      {s.effectiveAbsences} / {policy.failAbsences}
                    </td>
                    <td>
                      <RiskBadge risk={s.risk} />
                    </td>
                  </tr>
                ))}
                {students.length === 0 && (
                  <tr>
                    <td colSpan={8} className="empty">
                      경고나 F 위험 학생이 없어요
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </>
      )}

      <Modal
        open={editing}
        onClose={() => !saving && setEditing(false)}
        title="출석 기준 설정"
        actions={
          <>
            <button className="btn btn-grey" onClick={() => setEditing(false)} disabled={saving}>
              취소
            </button>
            <button className="btn btn-primary" onClick={save} disabled={saving}>
              {saving ? '저장 중' : '저장'}
            </button>
          </>
        }
      >
        <p className="modal-desc">학생 화면의 결석 경고도 이 기준으로 바뀌어요.</p>
        <div className="policy-fields">
          <label className="field">
            <span className="field-label">결석 몇 회부터 F인가요?</span>
            <input
              className="input input-md"
              type="number"
              min={1}
              max={30}
              value={draft.failAbsences}
              onChange={(e) => setDraft({ ...draft, failAbsences: Number(e.target.value) })}
            />
          </label>
          <label className="field">
            <span className="field-label">지각 몇 회를 결석 1회로 칠까요? (0은 안 침)</span>
            <input
              className="input input-md"
              type="number"
              min={0}
              max={10}
              value={draft.latesPerAbsence}
              onChange={(e) => setDraft({ ...draft, latesPerAbsence: Number(e.target.value) })}
            />
          </label>
        </div>
        {saveError && <p className="error-text">{saveError}</p>}
      </Modal>
    </section>
  );
}
