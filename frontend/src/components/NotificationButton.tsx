import { useEffect, useRef, useState } from 'react';
import { api } from '../api';
import { disablePush, enablePush, pushState, type PushState } from '../push';
import { IconBell } from './icons';

const HINT: Record<PushState, string> = {
  unsupported: '이 브라우저는 알림을 지원하지 않아요',
  'needs-install': '아이폰은 Safari 공유 버튼에서 "홈 화면에 추가"한 뒤 앱에서 알림을 켤 수 있어요',
  denied: '알림이 차단돼 있어요. 브라우저 사이트 설정에서 알림을 허용해주세요',
  off: '출석이 시작되거나 정정 요청이 처리되면 알려드려요',
  on: '알림을 받고 있어요',
};

export function NotificationButton() {
  const [state, setState] = useState<PushState | null>(null);
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    pushState()
      .then(setState)
      .catch(() => setState('unsupported'));
  }, []);

  useEffect(() => {
    if (!open) return;
    const close = (e: MouseEvent) => !ref.current?.contains(e.target as Node) && setOpen(false);
    document.addEventListener('mousedown', close);
    return () => document.removeEventListener('mousedown', close);
  }, [open]);

  const run = async (action: () => Promise<PushState | void>, done?: string) => {
    setBusy(true);
    setMessage('');
    try {
      const next = await action();
      if (next) setState(next);
      if (done) setMessage(done);
    } catch {
      setMessage('알림 설정을 바꾸지 못했어요. 잠시 뒤 다시 시도해주세요');
    } finally {
      setBusy(false);
    }
  };

  const sendTest = () =>
    run(async () => {
      const { sent } = await api.sendTestPush();
      setMessage(sent > 0 ? '테스트 알림을 보냈어요' : '보낼 기기가 없어요. 알림을 다시 켜주세요');
    });

  if (!state) return null;

  return (
    <div className="notify" ref={ref}>
      <button
        className={`notify-btn ${state === 'on' ? 'on' : ''}`}
        onClick={() => setOpen((v) => !v)}
        aria-label="알림 설정"
        aria-expanded={open}
      >
        <IconBell size={20} />
        <span className="notify-label">{state === 'on' ? '알림 켜짐' : '알림'}</span>
      </button>
      {open && (
        <div className="notify-pop" role="dialog">
          <b>출석 알림</b>
          <p>{HINT[state]}</p>
          {state === 'off' && (
            <button className="btn btn-primary btn-sm btn-block" disabled={busy} onClick={() => run(enablePush)}>
              알림 켜기
            </button>
          )}
          {state === 'on' && (
            <div className="notify-actions">
              <button className="btn btn-secondary btn-sm" disabled={busy} onClick={sendTest}>
                테스트 알림
              </button>
              <button className="btn btn-grey btn-sm" disabled={busy} onClick={() => run(disablePush, '알림을 껐어요')}>
                끄기
              </button>
            </div>
          )}
          {message && <p className="notify-msg">{message}</p>}
        </div>
      )}
    </div>
  );
}
