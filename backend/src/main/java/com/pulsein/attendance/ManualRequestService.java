package com.pulsein.attendance;

import com.pulsein.auth.AuthUser;
import com.pulsein.common.ApiException;
import com.pulsein.course.CourseService;
import com.pulsein.course.EnrollmentRepository;
import com.pulsein.session.AttendanceSession;
import com.pulsein.session.OpenSessionCache;
import com.pulsein.session.SessionRepository;
import com.pulsein.session.SessionService;
import com.pulsein.user.User;
import com.pulsein.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ManualRequestService {

    private static final Duration CORRECTION_WINDOW = Duration.ofDays(14);

    private final ManualRequestRepository requests;
    private final SessionRepository sessions;
    private final SessionService sessionService;
    private final CourseService courseService;
    private final OpenSessionCache openSessions;
    private final EnrollmentRepository enrollments;
    private final AttendanceRecordRepository records;
    private final UserRepository users;
    private final RecordService recordService;
    private final AttendanceCache cache;
    private final ApplicationEventPublisher events;

    public ManualRequestService(ManualRequestRepository requests, SessionRepository sessions,
                                SessionService sessionService, CourseService courseService,
                                OpenSessionCache openSessions, EnrollmentRepository enrollments,
                                AttendanceRecordRepository records, UserRepository users,
                                RecordService recordService, AttendanceCache cache,
                                ApplicationEventPublisher events) {
        this.requests = requests;
        this.sessions = sessions;
        this.sessionService = sessionService;
        this.courseService = courseService;
        this.openSessions = openSessions;
        this.enrollments = enrollments;
        this.records = records;
        this.users = users;
        this.recordService = recordService;
        this.cache = cache;
        this.events = events;
    }

    public record OpenSessionDto(String sessionId, String courseId, String courseName, Instant startedAt) {
    }

    public record RequestDto(String id, String sessionId, Instant sessionStartedAt, String userId,
                             String studentNumber, String name, String reason, String status, Instant createdAt) {
    }

    public List<OpenSessionDto> openSessionsFor(Long userId) {
        Set<Long> mine = Set.copyOf(enrollments.findCourseIdsByUserId(userId));
        return openSessions.all().stream()
                .filter(s -> mine.contains(s.getCourseId()))
                .map(s -> new OpenSessionDto(String.valueOf(s.getId()), String.valueOf(s.getCourseId()),
                        openSessions.courseName(s.getCourseId()), s.getStartedAt()))
                .toList();
    }

    @Transactional
    public RequestDto request(Long userId, Long sessionId, String reason) {
        AttendanceSession session = sessions.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("출석 세션을 찾을 수 없어요"));
        if (!enrollments.existsByCourseIdAndUserId(session.getCourseId(), userId)) {
            throw ApiException.forbidden();
        }
        if (!session.isOpen() && session.getEndedAt() != null
                && session.getEndedAt().isBefore(Instant.now().minus(CORRECTION_WINDOW))) {
            throw ApiException.badRequest("2주가 지난 출석은 교수님께 직접 말씀드려 주세요");
        }
        boolean checkedIn = records.findBySessionIdAndUserId(sessionId, userId)
                .map(r -> r.getStatus().isAttended())
                .orElse(false);
        if (checkedIn) {
            throw ApiException.conflict("이미 출석으로 기록돼 있어요");
        }
        ManualRequest existing = requests.findBySessionIdAndUserId(sessionId, userId).orElse(null);
        if (existing != null) {
            if (existing.getStatus() != ManualRequest.Status.PENDING) {
                throw ApiException.conflict("이미 처리된 요청이에요. 교수님께 직접 말씀드려 주세요");
            }
            return toDto(existing, session, users.findById(userId).orElse(null));
        }
        ManualRequest saved;
        try {
            saved = requests.saveAndFlush(new ManualRequest(sessionId, userId, reason));
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("이미 요청했어요");
        }
        cache.bump(sessionId);
        events.publishEvent(new ManualRequestEvent(sessionId, userId, ManualRequestEvent.Kind.REQUESTED));
        return toDto(saved, session, users.findById(userId).orElse(null));
    }

    @Transactional(readOnly = true)
    public List<RequestDto> pendingForSession(Long sessionId, AuthUser user) {
        AttendanceSession session = sessionService.getOwnedSession(sessionId, user);
        return toDtos(requests.findBySessionIdAndStatusOrderByCreatedAtAsc(sessionId, ManualRequest.Status.PENDING),
                Map.of(session.getId(), session));
    }

    @Transactional(readOnly = true)
    public List<RequestDto> pendingForCourse(Long courseId, AuthUser user) {
        courseService.getOwnedCourse(courseId, user);
        Map<Long, AttendanceSession> byId = sessions.findByCourseIdOrderByStartedAtDesc(courseId).stream()
                .collect(Collectors.toMap(AttendanceSession::getId, Function.identity()));
        if (byId.isEmpty()) {
            return List.of();
        }
        return toDtos(requests.findBySessionIdInAndStatusOrderByCreatedAtAsc(byId.keySet(),
                ManualRequest.Status.PENDING), byId);
    }

    public long pendingCount(Long sessionId) {
        return requests.countBySessionIdAndStatus(sessionId, ManualRequest.Status.PENDING);
    }

    @Transactional
    public void decide(Long requestId, String decision, AuthUser user) {
        ManualRequest request = requests.findById(requestId)
                .orElseThrow(() -> ApiException.notFound("요청을 찾을 수 없어요"));
        sessionService.getOwnedSession(request.getSessionId(), user);
        if (request.getStatus() != ManualRequest.Status.PENDING) {
            throw ApiException.conflict("이미 처리한 요청이에요");
        }
        ManualRequestEvent.Kind kind;
        if ("REJECTED".equals(decision)) {
            request.decide(false, user.id());
            kind = ManualRequestEvent.Kind.REJECTED;
        } else {
            AttendanceStatus status = RecordController.parseStatus(decision);
            if (!status.isAttended()) {
                throw ApiException.badRequest("출석이나 지각으로 승인해주세요");
            }
            recordService.mark(request.getSessionId(), request.getUserId(), status, user, "수동 출석 요청 승인");
            request.decide(true, user.id());
            kind = status == AttendanceStatus.LATE
                    ? ManualRequestEvent.Kind.APPROVED_LATE
                    : ManualRequestEvent.Kind.APPROVED_PRESENT;
        }
        cache.bump(request.getSessionId());
        events.publishEvent(new ManualRequestEvent(request.getSessionId(), request.getUserId(), kind));
    }

    private List<RequestDto> toDtos(List<ManualRequest> list, Map<Long, AttendanceSession> sessionsById) {
        Map<Long, User> byUser = users.findAllById(list.stream().map(ManualRequest::getUserId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return list.stream()
                .map(r -> toDto(r, sessionsById.get(r.getSessionId()), byUser.get(r.getUserId())))
                .toList();
    }

    private static RequestDto toDto(ManualRequest r, AttendanceSession session, User student) {
        return new RequestDto(String.valueOf(r.getId()), String.valueOf(r.getSessionId()),
                session == null ? null : session.getStartedAt(), String.valueOf(r.getUserId()),
                student == null ? "" : student.getNumber(), student == null ? "" : student.getName(),
                r.getReason(), r.getStatus().name(), r.getCreatedAt());
    }
}
