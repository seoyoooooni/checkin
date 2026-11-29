package com.pulsein.attendance;

import com.pulsein.auth.AuthUser;
import com.pulsein.common.ApiException;
import com.pulsein.course.Course;
import com.pulsein.course.CourseRepository;
import com.pulsein.course.CourseService;
import com.pulsein.course.EnrollmentRepository;
import com.pulsein.session.AttendanceSession;
import com.pulsein.session.SessionRepository;
import com.pulsein.session.SessionService;
import com.pulsein.user.User;
import com.pulsein.user.UserRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecordService {

    private final SessionService sessionService;
    private final CourseService courseService;
    private final SessionRepository sessions;
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;
    private final UserRepository users;
    private final AttendanceRecordRepository records;
    private final RecordAuditRepository audits;
    private final AttendanceCache cache;
    private final ManualRequestRepository manualRequests;

    public RecordService(SessionService sessionService, CourseService courseService, SessionRepository sessions,
                         CourseRepository courses, EnrollmentRepository enrollments, UserRepository users,
                         AttendanceRecordRepository records, RecordAuditRepository audits, AttendanceCache cache,
                         ManualRequestRepository manualRequests) {
        this.sessionService = sessionService;
        this.courseService = courseService;
        this.sessions = sessions;
        this.courses = courses;
        this.enrollments = enrollments;
        this.users = users;
        this.records = records;
        this.audits = audits;
        this.cache = cache;
        this.manualRequests = manualRequests;
    }

    public record SessionSummary(String id, Instant startedAt, Instant endedAt, String status, int lateAfterMin,
                                 AttendanceCounts counts) {
    }

    public record MyAttendanceDto(String sessionId, String courseId, String courseName, Instant startedAt,
                                  boolean sessionOpen, String status, Instant submittedAt, boolean manual,
                                  String requestStatus) {
    }

    @Transactional(readOnly = true)
    public List<RecordDto> roster(Long sessionId, AuthUser user) {
        AttendanceSession session = sessionService.getOwnedSession(sessionId, user);
        List<User> students = users.findAllById(enrollments.findUserIdsByCourseId(session.getCourseId()));
        Map<Long, AttendanceRecord> byUser = records.findBySessionId(sessionId).stream()
                .collect(Collectors.toMap(AttendanceRecord::getUserId, Function.identity()));
        return students.stream()
                .sorted(Comparator.comparing(User::getNumber))
                .map(s -> {
                    AttendanceRecord r = byUser.get(s.getId());
                    return new RecordDto(
                            String.valueOf(s.getId()),
                            s.getNumber(),
                            s.getName(),
                            r == null ? AttendanceStatus.ABSENT.name() : r.getStatus().name(),
                            r == null ? null : r.getSubmittedAt(),
                            r != null && r.isManual(),
                            r == null ? 0 : r.getSuspicionScore(),
                            r == null || r.getStatus() != AttendanceStatus.SUSPICIOUS
                                    ? List.of()
                                    : RecordDto.reasonsOf(r.getSuspicionReasons()));
                })
                .toList();
    }

    @Transactional
    public void mark(Long sessionId, Long studentId, AttendanceStatus status, AuthUser user, String reason) {
        AttendanceSession session = sessionService.getOwnedSession(sessionId, user);
        if (status == AttendanceStatus.SUSPICIOUS) {
            throw ApiException.badRequest("출석, 지각, 미출석 중에서 골라주세요");
        }
        if (!enrollments.existsByCourseIdAndUserId(session.getCourseId(), studentId)) {
            throw ApiException.notFound("이 강의의 수강생이 아니에요");
        }
        AttendanceRecord record = records.findBySessionIdAndUserId(sessionId, studentId).orElse(null);
        AttendanceStatus before = record == null ? null : record.getStatus();
        if (record == null) {
            record = AttendanceRecord.manual(sessionId, studentId, status);
        } else {
            record.applyManual(status);
        }
        record = records.save(record);
        audits.save(new RecordAudit(record.getId(), before, status, user.id(), reason));
        if (status.isCheckedIn()) {
            Instant at = record.getSubmittedAt() == null ? Instant.now() : record.getSubmittedAt();
            cache.put(sessionId, studentId, at.toEpochMilli());
        } else {
            cache.remove(sessionId, studentId);
        }
        cache.bump(sessionId);
    }

    @Transactional(readOnly = true)
    public AttendanceCounts counts(AttendanceSession session) {
        return AttendanceCounts.of(records.countByStatus(session.getId()),
                enrollments.countByCourseId(session.getCourseId()));
    }

    @Transactional(readOnly = true)
    public List<SessionSummary> history(Long courseId, AuthUser user) {
        courseService.getOwnedCourse(courseId, user);
        List<AttendanceSession> list = sessions.findByCourseIdOrderByStartedAtDesc(courseId);
        if (list.isEmpty()) {
            return List.of();
        }
        long enrolled = enrollments.countByCourseId(courseId);
        Map<Long, List<AttendanceRecordRepository.SessionStatusCount>> bySession = records
                .countBySessionAndStatus(list.stream().map(AttendanceSession::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(AttendanceRecordRepository.SessionStatusCount::getSessionId));
        return list.stream()
                .map(s -> new SessionSummary(String.valueOf(s.getId()), s.getStartedAt(), s.getEndedAt(),
                        s.getStatus().name(), s.getLateAfterMin(),
                        AttendanceCounts.of(bySession.getOrDefault(s.getId(), List.of()), enrolled)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MyAttendanceDto> myAttendance(Long userId) {
        List<Long> courseIds = enrollments.findCourseIdsByUserId(userId);
        if (courseIds.isEmpty()) {
            return List.of();
        }
        List<AttendanceSession> list = sessions.findByCourseIdInOrderByStartedAtDesc(courseIds);
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = courses.findAllById(courseIds).stream()
                .collect(Collectors.toMap(Course::getId, Course::getName));
        List<Long> sessionIds = list.stream().map(AttendanceSession::getId).toList();
        Map<Long, AttendanceRecord> mine = records.findByUserIdAndSessionIdIn(userId, sessionIds).stream()
                .collect(Collectors.toMap(AttendanceRecord::getSessionId, Function.identity()));
        Map<Long, String> requested = manualRequests.findByUserIdAndSessionIdIn(userId, sessionIds).stream()
                .collect(Collectors.toMap(ManualRequest::getSessionId, r -> r.getStatus().name()));
        return list.stream()
                .map(s -> {
                    AttendanceRecord r = mine.get(s.getId());
                    return new MyAttendanceDto(String.valueOf(s.getId()), String.valueOf(s.getCourseId()),
                            names.getOrDefault(s.getCourseId(), ""), s.getStartedAt(), s.isOpen(),
                            r == null ? AttendanceStatus.ABSENT.name() : r.getStatus().name(),
                            r == null ? null : r.getSubmittedAt(), r != null && r.isManual(),
                            requested.get(s.getId()));
                })
                .toList();
    }
}
