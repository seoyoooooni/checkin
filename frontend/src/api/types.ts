export type Role = 'PROFESSOR' | 'STUDENT' | 'ADMIN';

export interface User {
  id: string;
  number: string;
  name: string;
  role: Role;
}

export interface Course {
  id: string;
  name: string;
  section: string;
  semester: string;
  professorName: string;
  room: string;
  schedule: string;
  studentCount: number;
  joinOpen?: boolean;
}

export interface CourseInput {
  name: string;
  section: string;
  semester: string;
  room: string;
  schedule: string;
}

export interface Student {
  userId: string;
  number: string;
  name: string;
}

export type JoinPreviewCode = 'OK' | 'ALREADY_ENROLLED' | 'INVALID_TOKEN';

export interface JoinPreview {
  code: JoinPreviewCode;
  ticket?: string;
  course?: Course;
}

export type SessionStatus = 'OPEN' | 'CLOSED';

export interface AttendanceSession {
  id: string;
  courseId: string;
  startedAt: string;
  endedAt: string | null;
  lateAfterMin: number;
  slotSeconds: number;
  status: SessionStatus;
}

export type AttendanceStatus = 'PRESENT' | 'LATE' | 'ABSENT' | 'SUSPICIOUS';
export type ManualStatus = Exclude<AttendanceStatus, 'SUSPICIOUS'>;

export type SuspicionReason = 'OFF_CAMPUS' | 'SHARED_DEVICE' | 'IP_BURST' | 'BAD_TOKENS';

export interface AttendanceRecord {
  userId: string;
  studentNumber: string;
  name: string;
  status: AttendanceStatus;
  submittedAt: string | null;
  manual: boolean;
  suspicionScore?: number;
  suspicionReasons?: SuspicionReason[];
}

export interface AttendanceCounts {
  present: number;
  late: number;
  suspicious: number;
  absent: number;
  total: number;
}

export interface SessionStatusPush extends AttendanceCounts {
  version: number;
  pendingRequests: number;
}

export interface SessionSummary {
  id: string;
  startedAt: string;
  endedAt: string | null;
  status: SessionStatus;
  lateAfterMin: number;
  counts: AttendanceCounts;
}

export interface OpenSession {
  sessionId: string;
  courseId: string;
  courseName: string;
  startedAt: string;
}

export type ManualRequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED';
export type ManualDecision = 'PRESENT' | 'LATE' | 'REJECTED';

export interface ManualRequest {
  id: string;
  sessionId: string;
  sessionStartedAt: string | null;
  userId: string;
  studentNumber: string;
  name: string;
  reason: string | null;
  status: ManualRequestStatus;
  createdAt: string;
}

export interface MyAttendance {
  sessionId: string;
  courseId: string;
  courseName: string;
  startedAt: string;
  sessionOpen: boolean;
  status: AttendanceStatus;
  submittedAt: string | null;
  manual: boolean;
  requestStatus?: ManualRequestStatus | null;
}

export interface DeviceRequest {
  id: string;
  userId: string;
  number: string;
  name: string;
  createdAt: string;
}

export type ImportKind = 'users' | 'courses' | 'enrollments';

export interface ImportResult {
  created: number;
  skipped: number;
  errors: string[];
}

export interface CourseStat {
  courseId: string;
  name: string;
  section: string;
  semester: string;
  professorName: string;
  students: number;
  sessions: number;
  attended: number;
  rate: number;
}

export type Risk = 'SAFE' | 'WARNING' | 'FAIL';

export interface AttendancePolicy {
  failAbsences: number;
  latesPerAbsence: number;
}

export interface Standing {
  present: number;
  late: number;
  absent: number;
  suspicious: number;
  sessions: number;
  rate: number;
  effectiveAbsences: number;
  remaining: number;
  risk: Risk;
}

export interface SessionRate {
  sessionId: string;
  startedAt: string;
  attended: number;
  total: number;
  rate: number;
}

export interface StudentStanding {
  userId: string;
  number: string;
  name: string;
  standing: Standing;
}

export interface CourseReport {
  policy: AttendancePolicy;
  averageRate: number;
  warningCount: number;
  failCount: number;
  sessions: SessionRate[];
  students: StudentStanding[];
}

export interface MyStanding {
  courseId: string;
  courseName: string;
  policy: AttendancePolicy;
  standing: Standing;
}

export type CheckInCode =
  | 'PRESENT'
  | 'LATE'
  | 'TOKEN_EXPIRED'
  | 'INVALID_TOKEN'
  | 'DUPLICATE'
  | 'NOT_ENROLLED'
  | 'UNREGISTERED_DEVICE'
  | 'SESSION_CLOSED';

export interface CheckInResult {
  code: CheckInCode;
  courseName?: string;
  submittedAt?: string;
}

export interface TokenTick {
  token: string;
  slot: number;
  expiresAt: number;
}

export interface PushStatus {
  publicKey: string;
  subscribed: boolean;
}

export interface LoginResult {
  accessToken: string;
  user: User;
}

export interface Api {
  login(number: string, password: string): Promise<LoginResult>;
  signup(number: string, name: string, password: string): Promise<LoginResult>;
  getMyCourses(): Promise<Course[]>;
  getActiveSession(courseId: string): Promise<AttendanceSession | null>;
  startSession(courseId: string, lateAfterMin: number): Promise<AttendanceSession>;
  endSession(sessionId: string): Promise<AttendanceSession>;
  getSession(sessionId: string): Promise<{ session: AttendanceSession; course: Course }>;
  getRecords(sessionId: string): Promise<AttendanceRecord[]>;
  markAttendance(sessionId: string, userId: string, status: ManualStatus): Promise<void>;
  subscribeToken(sessionId: string, onTick: (tick: TokenTick) => void, onError?: (message: string) => void): () => void;
  subscribeStatus(sessionId: string, onStatus: (status: SessionStatusPush) => void): () => void;
  getSessionRequests(sessionId: string): Promise<ManualRequest[]>;
  getCourseRequests(courseId: string): Promise<ManualRequest[]>;
  decideRequest(requestId: string, decision: ManualDecision): Promise<void>;
  getCourseSessions(courseId: string): Promise<SessionSummary[]>;
  exportCourse(courseId: string): Promise<{ blob: Blob; filename: string }>;
  getOpenSessions(): Promise<OpenSession[]>;
  requestManual(sessionId: string, reason: string): Promise<ManualRequest>;
  getMyAttendance(): Promise<MyAttendance[]>;
  requestDeviceChange(deviceId: string): Promise<{ status: 'PENDING' | 'REGISTERED' }>;
  getDeviceRequests(): Promise<DeviceRequest[]>;
  decideDeviceRequest(requestId: string, approve: boolean): Promise<void>;
  importCsv(kind: ImportKind, csv: string): Promise<ImportResult>;
  getCourseStats(): Promise<CourseStat[]>;
  getCourseReport(courseId: string): Promise<CourseReport>;
  updatePolicy(courseId: string, policy: AttendancePolicy): Promise<AttendancePolicy>;
  getMyStandings(): Promise<MyStanding[]>;
  getPushStatus(): Promise<PushStatus>;
  savePushSubscription(subscription: PushSubscriptionJSON): Promise<void>;
  deletePushSubscription(endpoint: string): Promise<void>;
  sendTestPush(): Promise<{ sent: number; total: number }>;
  checkIn(token: string, deviceId: string): Promise<CheckInResult>;
  createCourse(input: CourseInput): Promise<Course>;
  getCourse(courseId: string): Promise<Course>;
  openJoin(courseId: string): Promise<Course>;
  closeJoin(courseId: string): Promise<Course>;
  subscribeJoinToken(courseId: string, onTick: (tick: TokenTick) => void, onError?: (message: string) => void): () => void;
  getStudents(courseId: string): Promise<Student[]>;
  addStudent(courseId: string, number: string): Promise<Student>;
  removeStudent(courseId: string, userId: string): Promise<void>;
  previewJoin(token: string): Promise<JoinPreview>;
  joinCourse(ticket: string): Promise<Course>;
}

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    message: string,
  ) {
    super(message);
  }
}
