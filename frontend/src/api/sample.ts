import type { Api, AttendancePolicy, AttendanceRecord, AttendanceSession, Course, Student, TokenTick, User } from './types';

export const SAMPLE_USERS: Record<'PROFESSOR' | 'STUDENT', User> = {
  PROFESSOR: { id: 'prof-1', number: 'P2026001', name: '닉네임', role: 'PROFESSOR' },
  STUDENT: { id: 'stu-1', number: '202600001', name: '홍길동', role: 'STUDENT' },
};

const COURSE: Course = {
  id: 'course-1',
  name: '웹프로그래밍',
  section: 'A',
  semester: '2026-2',
  professorName: '닉네임',
  room: '공학관 405호',
  schedule: '월 10:00–12:50',
  studentCount: 3,
};

const RECORDS: AttendanceRecord[] = [
  { userId: 'stu-2', studentNumber: '202600002', name: '김민수', status: 'PRESENT', submittedAt: null, manual: false },
  { userId: 'stu-3', studentNumber: '202600003', name: '이서연', status: 'LATE', submittedAt: null, manual: false },
  { userId: 'stu-4', studentNumber: '202600004', name: '박지훈', status: 'ABSENT', submittedAt: null, manual: false },
];

const TOKEN = '123456';

let session: AttendanceSession | null = null;
let records = RECORDS.map((r) => ({ ...r }));
let joinOpen = false;
let policy: AttendancePolicy = { failAbsences: 4, latesPerAbsence: 3 };
let students: Student[] = RECORDS.map((r) => ({ userId: r.userId, number: r.studentNumber, name: r.name }));

function fakeTicks(onTick: (tick: TokenTick) => void) {
  const slotMs = 5000;
  let last = -1;
  const tick = () => {
    const slot = Math.floor(Date.now() / slotMs);
    if (slot !== last) {
      last = slot;
      onTick({ token: TOKEN, slot, expiresAt: (slot + 1) * slotMs });
    }
  };
  tick();
  const id = window.setInterval(tick, 200);
  return () => clearInterval(id);
}

const courseNow = (): Course => ({ ...COURSE, studentCount: students.length, joinOpen });

const wait = (ms = 200) => new Promise((r) => setTimeout(r, ms));
const minutesAgo = (m: number) => new Date(Date.now() - m * 60_000).toISOString();

export const sampleApi: Api = {
  async login(number) {
    await wait();
    const user = number.trim().toUpperCase().startsWith('P') ? SAMPLE_USERS.PROFESSOR : SAMPLE_USERS.STUDENT;
    return { accessToken: '', user };
  },

  async signup(number, name) {
    await wait();
    const base = number.trim().toUpperCase().startsWith('P') ? SAMPLE_USERS.PROFESSOR : SAMPLE_USERS.STUDENT;
    return { accessToken: '', user: { ...base, number: number.trim().toUpperCase(), name } };
  },

  async getMyCourses() {
    await wait();
    return [COURSE];
  },

  async getActiveSession() {
    await wait(100);
    return session?.status === 'OPEN' ? session : null;
  },

  async startSession(courseId, lateAfterMin) {
    await wait();
    session = {
      id: 'session-1',
      courseId,
      startedAt: minutesAgo(lateAfterMin + 2),
      endedAt: null,
      lateAfterMin,
      slotSeconds: 5,
      status: 'OPEN',
    };
    records = RECORDS.map((r) => ({
      ...r,
      submittedAt: r.status === 'PRESENT' ? minutesAgo(lateAfterMin + 1) : r.status === 'LATE' ? minutesAgo(0) : null,
    }));
    return session;
  },

  async endSession() {
    await wait();
    if (!session) throw new Error('출석 세션이 없어요');
    session = { ...session, status: 'CLOSED', endedAt: new Date().toISOString() };
    return session;
  },

  async getSession() {
    await wait(100);
    if (!session) throw new Error('출석 세션이 없어요');
    return { session, course: COURSE };
  },

  async getRecords() {
    await wait(100);
    return records.map((r) => ({ ...r }));
  },

  async markAttendance(_sessionId, userId, status) {
    await wait();
    records = records.map((r) =>
      r.userId === userId
        ? { ...r, status, manual: true, submittedAt: status === 'ABSENT' ? null : new Date().toISOString() }
        : r,
    );
  },

  subscribeToken(_sessionId, onTick) {
    return fakeTicks(onTick);
  },

  async checkIn() {
    await wait(300);
    return { code: 'PRESENT', courseName: COURSE.name, submittedAt: new Date().toISOString() };
  },

  async createCourse(input) {
    await wait();
    return { ...COURSE, ...input, id: `course-${Date.now()}`, studentCount: 0, joinOpen: false };
  },

  async getCourse() {
    await wait(100);
    return courseNow();
  },

  async openJoin() {
    await wait();
    joinOpen = true;
    return courseNow();
  },

  async closeJoin() {
    await wait();
    joinOpen = false;
    return courseNow();
  },

  subscribeJoinToken(_courseId, onTick) {
    return fakeTicks(onTick);
  },

  async getStudents() {
    await wait(100);
    return students.map((s) => ({ ...s }));
  },

  async addStudent(_courseId, number) {
    await wait();
    if (students.some((s) => s.number === number)) throw new Error('이미 수강 중인 학생이에요');
    const added = { userId: `stu-${Date.now()}`, number, name: '새 학생' };
    students = [...students, added];
    return added;
  },

  async removeStudent(_courseId, userId) {
    await wait();
    students = students.filter((s) => s.userId !== userId);
  },

  async previewJoin() {
    await wait(300);
    return { code: 'OK', ticket: 'sample-ticket', course: courseNow() };
  },

  async joinCourse() {
    await wait();
    return courseNow();
  },

  subscribeStatus() {
    return () => {};
  },

  async getSessionRequests() {
    await wait(100);
    return [];
  },

  async getCourseRequests() {
    await wait(100);
    return [];
  },

  async decideRequest() {
    await wait();
  },

  async getCourseSessions() {
    await wait(100);
    if (!session) return [];
    const counts = { present: 1, late: 1, suspicious: 0, absent: 1, total: 3 };
    return [{ id: session.id, startedAt: session.startedAt, endedAt: session.endedAt, status: session.status, lateAfterMin: session.lateAfterMin, counts }];
  },

  async exportCourse() {
    await wait();
    const csv = '\uFEFF학번,이름,출석\r\n' + records.map((r) => `${r.studentNumber},${r.name},${r.status}`).join('\r\n');
    return { blob: new Blob([csv], { type: 'text/csv' }), filename: `${COURSE.name}_출석부.csv` };
  },

  async getOpenSessions() {
    await wait(100);
    return session?.status === 'OPEN'
      ? [{ sessionId: session.id, courseId: COURSE.id, courseName: COURSE.name, startedAt: session.startedAt }]
      : [];
  },

  async requestManual(sessionId, reason) {
    await wait();
    return {
      id: `req-${Date.now()}`,
      sessionId,
      sessionStartedAt: session?.startedAt ?? null,
      userId: SAMPLE_USERS.STUDENT.id,
      studentNumber: SAMPLE_USERS.STUDENT.number,
      name: SAMPLE_USERS.STUDENT.name,
      reason,
      status: 'PENDING',
      createdAt: new Date().toISOString(),
    };
  },

  async getMyAttendance() {
    await wait(100);
    return [
      {
        sessionId: 'session-0',
        courseId: COURSE.id,
        courseName: COURSE.name,
        startedAt: minutesAgo(60 * 24 * 7),
        sessionOpen: false,
        status: 'PRESENT',
        submittedAt: minutesAgo(60 * 24 * 7 - 1),
        manual: false,
      },
    ];
  },

  async requestDeviceChange() {
    await wait();
    return { status: 'PENDING' };
  },

  async getDeviceRequests() {
    await wait(100);
    return [];
  },

  async decideDeviceRequest() {
    await wait();
  },

  async importCsv() {
    await wait();
    return { created: 0, skipped: 0, errors: [] };
  },

  async getCourseStats() {
    await wait(100);
    return [];
  },

  async getCourseReport() {
    await wait(100);
    return { policy: { ...policy }, averageRate: 0, warningCount: 0, failCount: 0, sessions: [], students: [] };
  },

  async updatePolicy(_courseId, next) {
    await wait();
    policy = { ...next };
    return { ...policy };
  },

  async getMyStandings() {
    await wait(100);
    return [];
  },

  async getPushStatus() {
    await wait(100);
    return { publicKey: '', subscribed: false };
  },

  async savePushSubscription() {
    await wait();
  },

  async deletePushSubscription() {
    await wait();
  },

  async sendTestPush() {
    await wait();
    return { sent: 0, total: 0 };
  },
};
