import { useEffect, useMemo, useRef, useState } from 'react';
import type { BandId } from '../../audio/protocol';
import { CODE_LENGTH } from '../../audio/protocol';
import { ReceiverError, UltrasonicReceiver } from '../../audio/receiver';
import { UltrasonicTransmitter } from '../../audio/transmitter';
import { DEFAULT_VOLUME, SignalControls, loadBand, saveBand } from '../professor/SignalControls';
import '../professor/professor.css';
import './lab.css';

type Mode = 'send' | 'receive';

interface Trial {
  no: number;
  position: string;
  device: string;
  success: boolean;
  correct: boolean;
  ms: number;
  heard: string;
}

const TRIAL_TIMEOUT_MS = 15_000;
const GAP_MS = 1000;

const randomCode = () => String(Math.floor(Math.random() * 10 ** CODE_LENGTH)).padStart(CODE_LENGTH, '0');
const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

function guessDevice() {
  const ua = navigator.userAgent;
  const os = /iPhone|iPad/.test(ua) ? 'iOS' : /Android/.test(ua) ? 'Android' : /Mac/.test(ua) ? 'macOS' : /Windows/.test(ua) ? 'Windows' : '기타';
  const browser = /CriOS|Chrome/.test(ua) && !/Edg/.test(ua) ? 'Chrome' : /Edg/.test(ua) ? 'Edge' : /Safari/.test(ua) ? 'Safari' : /Firefox/.test(ua) ? 'Firefox' : '기타';
  return `${os} ${browser}`;
}

export function LabPage() {
  const [mode, setMode] = useState<Mode>('send');
  return (
    <div className="lab">
      <header className="lab-head">
        <h1>초음파 수신 실험</h1>
        <p>노트북은 송신, 휴대폰은 수신으로 열고 같은 숫자를 맞춰요. 결과는 CSV로 내려받아 보고서 표에 붙이면 돼요.</p>
      </header>
      <div className="segmented lab-mode">
        <button className={mode === 'send' ? 'active' : ''} onClick={() => setMode('send')}>
          송신 (노트북)
        </button>
        <button className={mode === 'receive' ? 'active' : ''} onClick={() => setMode('receive')}>
          수신 (휴대폰)
        </button>
      </div>
      {mode === 'send' ? <Sender /> : <Receiver />}
    </div>
  );
}

function Sender() {
  const [code, setCode] = useState(() => localStorage.getItem('lab-code') ?? randomCode());
  const [running, setRunning] = useState(false);
  const [volume, setVolume] = useState(DEFAULT_VOLUME);
  const [band, setBand] = useState<BandId>(loadBand);
  const [error, setError] = useState('');
  const codeRef = useRef(code);
  const txRef = useRef<UltrasonicTransmitter | null>(null);

  useEffect(() => {
    codeRef.current = code;
    try {
      localStorage.setItem('lab-code', code);
    } catch {}
  }, [code]);

  useEffect(() => {
    txRef.current = new UltrasonicTransmitter(() => (codeRef.current.length === CODE_LENGTH ? codeRef.current : null));
    return () => txRef.current?.dispose();
  }, []);

  const toggle = async () => {
    const tx = txRef.current;
    if (!tx) return;
    if (tx.running) {
      tx.stop();
      setRunning(false);
      return;
    }
    try {
      setError('');
      tx.setVolume(volume / 100);
      tx.setBand(band);
      await tx.start();
      setRunning(true);
    } catch {
      setError('소리를 낼 수 없어요. 브라우저 소리 권한을 확인해주세요.');
    }
  };

  return (
    <section className="card lab-card">
      <label className="field">
        <span className="field-label">보낼 숫자 {CODE_LENGTH}자리</span>
        <div className="lab-code-row">
          <input
            className="input num lab-code"
            inputMode="numeric"
            maxLength={CODE_LENGTH}
            value={code}
            onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, CODE_LENGTH))}
          />
          <button className="btn btn-grey" onClick={() => setCode(randomCode())}>
            새 숫자
          </button>
        </div>
      </label>
      <button className={`btn btn-lg btn-block ${running ? 'btn-grey' : 'btn-primary'}`} onClick={toggle} disabled={code.length !== CODE_LENGTH}>
        {running ? '송신 멈추기' : '계속 송신하기'}
      </button>
      {error && <p className="error-text">{error}</p>}
      <SignalControls
        volume={volume}
        onVolume={(v) => {
          setVolume(v);
          txRef.current?.setVolume(v / 100);
        }}
        band={band}
        onBand={(b) => {
          setBand(b);
          saveBand(b);
          txRef.current?.setBand(b);
        }}
      />
      <p className="lab-note">실험 조건을 같게 하려고 볼륨과 음높이는 측정 중에 바꾸지 않는 게 좋아요.</p>
    </section>
  );
}

function Receiver() {
  const [expected, setExpected] = useState(() => localStorage.getItem('lab-code') ?? '');
  const [position, setPosition] = useState('앞 1m');
  const [device, setDevice] = useState(guessDevice);
  const [repeat, setRepeat] = useState(10);
  const [trials, setTrials] = useState<Trial[]>([]);
  const [running, setRunning] = useState(false);
  const [status, setStatus] = useState('');
  const [error, setError] = useState('');
  const stopRef = useRef(false);

  const runOne = async (no: number): Promise<Trial> => {
    let heard = '';
    let resolveHeard: () => void = () => {};
    const got = new Promise<void>((r) => {
      resolveHeard = () => r();
    });
    const rx = new UltrasonicReceiver({
      onCode: (c) => {
        if (!heard) {
          heard = c;
          resolveHeard();
        }
      },
    });
    await rx.start();
    const started = performance.now();
    await Promise.race([got, sleep(TRIAL_TIMEOUT_MS)]);
    const ms = Math.round(performance.now() - started);
    rx.stop();
    return { no, position, device, success: !!heard, correct: heard === expected, ms: heard ? ms : TRIAL_TIMEOUT_MS, heard };
  };

  const start = async () => {
    setError('');
    setRunning(true);
    stopRef.current = false;
    try {
      for (let i = 0; i < repeat && !stopRef.current; i++) {
        setStatus(`${i + 1}/${repeat}회 듣는 중`);
        const t = await runOne(trials.length + i + 1);
        setTrials((prev) => [...prev, t]);
        await sleep(GAP_MS);
      }
      setStatus('');
    } catch (e) {
      const code = e instanceof ReceiverError ? e.code : '';
      setError(
        code === 'denied'
          ? '마이크 권한을 허용해주세요.'
          : code === 'insecure'
            ? 'https 주소에서만 마이크를 쓸 수 있어요.'
            : '마이크를 시작하지 못했어요.',
      );
      setStatus('');
    } finally {
      setRunning(false);
    }
  };

  const summary = useMemo(() => {
    const map = new Map<string, { position: string; device: string; n: number; ok: number; total: number }>();
    for (const t of trials) {
      const key = `${t.position}|${t.device}`;
      const s = map.get(key) ?? { position: t.position, device: t.device, n: 0, ok: 0, total: 0 };
      s.n++;
      if (t.correct) {
        s.ok++;
        s.total += t.ms;
      }
      map.set(key, s);
    }
    return [...map.values()];
  }, [trials]);

  const download = () => {
    const rows = [
      ['회차', '위치', '기기', '수신', '정답', '걸린 시간(ms)', '받은 숫자'],
      ...trials.map((t) => [t.no, t.position, t.device, t.success ? 'O' : 'X', t.correct ? 'O' : 'X', t.ms, t.heard]),
    ];
    const csv = '﻿' + rows.map((r) => r.map((c) => `"${String(c).replace(/"/g, '""')}"`).join(',')).join('\r\n');
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `수신실험_${new Date().toISOString().slice(0, 10)}.csv`;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <>
      <section className="card lab-card">
        <div className="lab-fields">
          <label className="field">
            <span className="field-label">송신 중인 숫자</span>
            <input
              className="input num"
              inputMode="numeric"
              maxLength={CODE_LENGTH}
              value={expected}
              onChange={(e) => setExpected(e.target.value.replace(/\D/g, '').slice(0, CODE_LENGTH))}
            />
          </label>
          <label className="field">
            <span className="field-label">위치 · 조건</span>
            <input className="input" value={position} onChange={(e) => setPosition(e.target.value)} />
          </label>
          <label className="field">
            <span className="field-label">기기</span>
            <input className="input" value={device} onChange={(e) => setDevice(e.target.value)} />
          </label>
          <label className="field">
            <span className="field-label">반복 횟수</span>
            <input
              className="input num"
              type="number"
              min={1}
              max={100}
              value={repeat}
              onChange={(e) => setRepeat(Math.max(1, Math.min(100, Number(e.target.value) || 1)))}
            />
          </label>
        </div>
        {running ? (
          <button className="btn btn-grey btn-lg btn-block" onClick={() => (stopRef.current = true)}>
            이번 회차 끝나면 멈추기
          </button>
        ) : (
          <button className="btn btn-primary btn-lg btn-block" onClick={start} disabled={expected.length !== CODE_LENGTH || !position.trim()}>
            측정 시작
          </button>
        )}
        {status && <p className="lab-status num">{status}</p>}
        {error && <p className="error-text">{error}</p>}
        <p className="lab-note">한 회차는 마이크를 켠 순간부터 숫자를 받을 때까지 걸린 시간이에요. 15초 안에 못 받으면 실패로 기록해요.</p>
      </section>

      {summary.length > 0 && (
        <section className="card lab-card">
          <div className="lab-summary-head">
            <h2 className="card-title">결과 요약</h2>
            <div className="lab-summary-actions">
              <button className="btn btn-grey btn-sm" onClick={() => setTrials([])} disabled={running}>
                지우기
              </button>
              <button className="btn btn-secondary btn-sm" onClick={download}>
                CSV 내려받기
              </button>
            </div>
          </div>
          <table className="history-table num">
            <thead>
              <tr>
                <th>위치 · 조건</th>
                <th>기기</th>
                <th>성공률</th>
                <th>평균 수신 시간</th>
              </tr>
            </thead>
            <tbody>
              {summary.map((s) => (
                <tr key={`${s.position}|${s.device}`}>
                  <td>{s.position}</td>
                  <td>{s.device}</td>
                  <td>
                    {Math.round((s.ok / s.n) * 100)}% ({s.ok}/{s.n})
                  </td>
                  <td>{s.ok ? `${(s.total / s.ok / 1000).toFixed(1)}초` : '-'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}
    </>
  );
}
