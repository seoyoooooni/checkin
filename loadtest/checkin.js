import http from 'k6/http';
import { check, sleep } from 'k6';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:8081';
const STUDENTS = Number(__ENV.STUDENTS || 100);
const WINDOW_SEC = Number(__ENV.WINDOW_SEC || 10);

const firstOk = new Counter('first_checkin_ok');
const duplicateOk = new Counter('duplicate_detected');

export const options = {
  setupTimeout: '120s',
  scenarios: {
    rush: {
      executor: 'per-vu-iterations',
      vus: STUDENTS,
      iterations: 1,
      maxDuration: `${WINDOW_SEC + 20}s`,
    },
  },
  thresholds: {
    'http_req_duration{name:check-in}': ['p(95)<500'],
    'http_req_failed{name:check-in}': ['rate<0.01'],
    checks: ['rate>0.99'],
  },
};

export function setup() {
  const res = http.post(`${BASE}/api/loadtest/setup`, JSON.stringify({ students: STUDENTS }), {
    headers: { 'Content-Type': 'application/json' },
    timeout: '120s',
  });
  if (res.status !== 200) throw new Error(`setup 실패 ${res.status}: ${res.body}`);
  const data = res.json();
  console.log(`세션 ${data.sessionId}, 저장 방식 ${data.writeMode}, 학생 ${data.students.length}명`);
  return data;
}

function slotBytes(slot) {
  const buf = new ArrayBuffer(8);
  const view = new DataView(buf);
  view.setUint32(0, Math.floor(slot / 2 ** 32));
  view.setUint32(4, slot % 2 ** 32);
  return buf;
}

function currentCode(secret, slotSeconds) {
  const slot = Math.floor(Date.now() / (slotSeconds * 1000));
  const h = new Uint8Array(crypto.hmac('sha256', secret, slotBytes(slot), 'binary'));
  const offset = h[h.length - 1] & 0x0f;
  const binary = ((h[offset] & 0x7f) << 24) | (h[offset + 1] << 16) | (h[offset + 2] << 8) | h[offset + 3];
  return String(binary % 1_000_000).padStart(6, '0');
}

export default function (data) {
  const me = data.students[(__VU - 1) % data.students.length];
  sleep(Math.random() * WINDOW_SEC);

  const secret = encoding.b64decode(data.secret, 'std');
  const params = {
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${me.token}` },
    tags: { name: 'check-in' },
  };
  const body = () => JSON.stringify({ token: currentCode(secret, data.slotSeconds), deviceId: me.deviceId });

  const first = http.post(`${BASE}/api/check-in`, body(), params);
  const ok = check(first, {
    '첫 제출은 출석 처리': (r) => r.status === 200 && ['PRESENT', 'LATE'].includes(r.json('code')),
  });
  if (ok) firstOk.add(1);

  const again = http.post(`${BASE}/api/check-in`, body(), params);
  const dup = check(again, {
    '두 번째 제출은 중복으로 거부': (r) => r.status === 200 && r.json('code') === 'DUPLICATE',
  });
  if (dup) duplicateOk.add(1);
}

export function teardown(data) {
  sleep(3);
  const res = http.get(`${BASE}/api/loadtest/sessions/${data.sessionId}/summary`);
  const summary = res.json();
  console.log(`DB 기록 ${summary.records}건 (학생 ${data.students.length}명), 상태별 ${JSON.stringify(summary.byStatus)}`);
  check(summary, { 'DB 기록 수 = 학생 수 (중복 0건)': (s) => s.records === data.students.length });
}
