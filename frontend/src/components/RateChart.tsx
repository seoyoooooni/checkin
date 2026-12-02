import { useEffect, useRef, useState } from 'react';
import type { SessionRate } from '../api';

const HEIGHT = 220;
const PAD = { top: 16, right: 8, bottom: 28, left: 36 };
const GRID = [0, 50, 100];

interface Props {
  sessions: SessionRate[];
  average: number;
}

export function RateChart({ sessions, average }: Props) {
  const [ref, width] = useWidth<HTMLDivElement>();
  return (
    <div ref={ref} className="rate-chart-wrap">
      {width > 0 && sessions.length > 0 && <Bars sessions={sessions} average={average} width={width} />}
    </div>
  );
}

function Bars({ sessions, average, width: WIDTH }: Props & { width: number }) {
  const innerW = WIDTH - PAD.left - PAD.right;
  const innerH = HEIGHT - PAD.top - PAD.bottom;
  const step = innerW / sessions.length;
  const barW = Math.min(28, step * 0.5);
  const y = (rate: number) => PAD.top + innerH * (1 - rate / 100);
  const labelEvery = Math.ceil((sessions.length * 44) / innerW);

  return (
    <svg className="rate-chart" width={WIDTH} height={HEIGHT} role="img" aria-label="수업별 출석률">
      {GRID.map((g) => (
        <g key={g}>
          <line x1={PAD.left} x2={WIDTH - PAD.right} y1={y(g)} y2={y(g)} className="rate-grid" />
          <text x={PAD.left - 8} y={y(g)} className="rate-axis" textAnchor="end" dominantBaseline="middle">
            {g}%
          </text>
        </g>
      ))}
      {sessions.map((s, i) => {
        const x = PAD.left + step * i + (step - barW) / 2;
        return (
          <g key={s.sessionId}>
            <rect
              x={x}
              y={y(s.rate)}
              width={barW}
              height={Math.max(0, innerH * (s.rate / 100))}
              rx={2}
              className={s.rate < average - 10 ? 'rate-bar low' : 'rate-bar'}
            >
              <title>
                {shortDate(s.startedAt)} · {s.attended}/{s.total}명 · {s.rate}%
              </title>
            </rect>
            {i % labelEvery === 0 && (
              <text x={x + barW / 2} y={HEIGHT - 8} className="rate-axis" textAnchor="middle">
                {shortDate(s.startedAt)}
              </text>
            )}
          </g>
        );
      })}
      <line x1={PAD.left} x2={WIDTH - PAD.right} y1={y(average)} y2={y(average)} className="rate-average" />
    </svg>
  );
}

function shortDate(iso: string) {
  const d = new Date(iso);
  return `${d.getMonth() + 1}/${d.getDate()}`;
}

function useWidth<T extends HTMLElement>() {
  const ref = useRef<T>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    const observer = new ResizeObserver(([entry]) => setWidth(Math.floor(entry.contentRect.width)));
    observer.observe(el);
    return () => observer.disconnect();
  }, []);
  return [ref, width] as const;
}
