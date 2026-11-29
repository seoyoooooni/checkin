import { useState } from 'react';
import { api, type OpenSession } from '../../api';
import { getDeviceId } from '../../api/storage';
import { IconAlert } from '../../components/icons';

type State =
  | { kind: 'idle' }
  | { kind: 'busy' }
  | { kind: 'choose'; sessions: OpenSession[] }
  | { kind: 'done'; message: string }
  | { kind: 'error'; message: string };

const errorOf = (e: unknown, fallback: string) => (e instanceof Error ? e.message : fallback);

export function ManualRequestBox({ reason }: { reason: string }) {
  const [state, setState] = useState<State>({ kind: 'idle' });

  const send = async (session: OpenSession) => {
    setState({ kind: 'busy' });
    try {
      await api.requestManual(session.sessionId, reason);
      setState({ kind: 'done', message: `${session.courseName} 교수님께 요청을 보냈어요. 교수님 화면에서 승인되면 출석으로 기록돼요.` });
    } catch (e) {
      setState({ kind: 'error', message: errorOf(e, '요청을 보내지 못했어요') });
    }
  };

  const start = async () => {
    setState({ kind: 'busy' });
    try {
      const sessions = await api.getOpenSessions();
      if (sessions.length === 0) {
        setState({ kind: 'error', message: '지금 진행 중인 출석이 없어요. 끝난 수업은 내 출석 기록에서 정정 요청할 수 있어요.' });
      } else if (sessions.length === 1) {
        await send(sessions[0]);
      } else {
        setState({ kind: 'choose', sessions });
      }
    } catch (e) {
      setState({ kind: 'error', message: errorOf(e, '진행 중인 출석을 불러오지 못했어요') });
    }
  };

  return (
    <div className="info-box manual-box">
      <IconAlert size={20} />
      <div>
        {state.kind === 'done' ? (
          state.message
        ) : (
          <>
            계속 안 되면 <b>교수님께 수동 출석</b>을 요청해주세요.
            {state.kind === 'choose' ? (
              <div className="manual-choices">
                {state.sessions.map((s) => (
                  <button key={s.sessionId} className="btn btn-secondary btn-sm" onClick={() => send(s)}>
                    {s.courseName}
                  </button>
                ))}
              </div>
            ) : (
              <div className="manual-choices">
                <button className="btn btn-secondary btn-sm" onClick={start} disabled={state.kind === 'busy'}>
                  {state.kind === 'busy' ? '보내는 중' : '수동 출석 요청'}
                </button>
              </div>
            )}
            {state.kind === 'error' && <p className="manual-error">{state.message}</p>}
          </>
        )}
      </div>
    </div>
  );
}

export function DeviceChangeBox() {
  const [state, setState] = useState<State>({ kind: 'idle' });

  const request = async () => {
    setState({ kind: 'busy' });
    try {
      const res = await api.requestDeviceChange(getDeviceId());
      setState({
        kind: 'done',
        message:
          res.status === 'REGISTERED'
            ? '이 기기를 등록했어요. 다시 출석해보세요.'
            : '기기 변경을 요청했어요. 관리자가 승인하면 이 기기로 출석할 수 있어요.',
      });
    } catch (e) {
      setState({ kind: 'error', message: errorOf(e, '요청을 보내지 못했어요') });
    }
  };

  return (
    <div className="info-box manual-box">
      <IconAlert size={20} />
      <div>
        {state.kind === 'done' ? (
          state.message
        ) : (
          <>
            휴대폰을 바꿨다면 <b>기기 변경</b>을 요청해주세요.
            <div className="manual-choices">
              <button className="btn btn-secondary btn-sm" onClick={request} disabled={state.kind === 'busy'}>
                {state.kind === 'busy' ? '보내는 중' : '기기 변경 요청'}
              </button>
            </div>
            {state.kind === 'error' && <p className="manual-error">{state.message}</p>}
          </>
        )}
      </div>
    </div>
  );
}
