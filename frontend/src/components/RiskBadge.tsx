import type { Risk, Standing } from '../api';

const LABEL: Record<Risk, string> = {
  SAFE: '정상',
  WARNING: '경고',
  FAIL: 'F 위험',
};

export function RiskBadge({ risk }: { risk: Risk }) {
  return <span className={`badge badge-risk-${risk.toLowerCase()}`}>{LABEL[risk]}</span>;
}

export function riskMessage(s: Standing) {
  if (s.risk === 'FAIL') return '결석 기준을 넘었어요';
  if (s.risk === 'WARNING') return '결석 1회만 더 하면 F예요';
  return `결석 ${s.remaining}회 더 하면 F예요`;
}
