import type { AttendanceStatus, SuspicionReason } from '../api';

const LABEL: Record<AttendanceStatus, string> = {
  PRESENT: '출석',
  LATE: '지각',
  ABSENT: '미출석',
  SUSPICIOUS: '의심',
};

export function StatusBadge({ status }: { status: AttendanceStatus }) {
  return <span className={`badge badge-${status.toLowerCase()}`}>{LABEL[status]}</span>;
}

export const statusLabel = (s: AttendanceStatus) => LABEL[s];

const REASON: Record<SuspicionReason, string> = {
  OFF_CAMPUS: '학교 밖 네트워크',
  SHARED_DEVICE: '다른 계정과 같은 기기',
  IP_BURST: '같은 IP에서 대량 제출',
  BAD_TOKENS: '틀린 신호 반복',
};

export const reasonLabel = (r: SuspicionReason) => REASON[r] ?? r;
