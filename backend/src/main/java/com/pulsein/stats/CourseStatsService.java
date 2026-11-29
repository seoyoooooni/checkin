package com.pulsein.stats;

import com.pulsein.attendance.AttendanceRecord;
import com.pulsein.attendance.AttendanceRecordRepository;
import com.pulsein.attendance.AttendanceStatus;
import com.pulsein.auth.AuthUser;
import com.pulsein.course.Course;
import com.pulsein.course.CourseRepository;
import com.pulsein.course.CourseService;
import com.pulsein.course.EnrollmentRepository;
import com.pulsein.session.AttendanceSession;
import com.pulsein.session.SessionRepository;
import com.pulsein.user.User;
import com.pulsein.user.UserRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CourseStatsService {

    private final CourseService courseService;
    private final CourseRepository courses;
    private final SessionRepository sessions;
    private final EnrollmentRepository enrollments;
    private final UserRepository users;
    private final AttendanceRecordRepository records;

    public CourseStatsService(CourseService courseService, CourseRepository courses, SessionRepository sessions,
                              EnrollmentRepository enrollments, UserRepository users,
                              AttendanceRecordRepository records) {
        this.courseService = courseService;
        this.courses = courses;
        this.sessions = sessions;
        this.enrollments = enrollments;
        this.users = users;
        this.records = records;
    }

    public record SessionRate(String sessionId, Instant startedAt, long attended, long total, int rate) {
    }

    public record StudentStanding(String userId, String number, String name, Standing standing) {
    }

    public record CourseStats(AttendancePolicy policy, int averageRate, long warningCount, long failCount,
                              List<SessionRate> sessions, List<StudentStanding> students) {
    }

    public record MyStanding(String courseId, String courseName, AttendancePolicy policy, Standing standing) {
    }

    public CourseStats courseStats(Long courseId, AuthUser user) {
        Course course = courseService.getOwnedCourse(courseId, user);
        AttendancePolicy policy = AttendancePolicy.of(course);
        List<AttendanceSession> closed = closedSessions(List.of(courseId));
        List<User> students = users.findAllById(enrollments.findUserIdsByCourseId(courseId));
        Map<Long, Map<Long, AttendanceStatus>> bySession = statusesBySession(closed);

        List<SessionRate> rates = closed.stream()
                .map(s -> sessionRate(s, bySession.getOrDefault(s.getId(), Map.of()), students.size()))
                .toList();
        List<StudentStanding> standings = students.stream()
                .map(u -> new StudentStanding(String.valueOf(u.getId()), u.getNumber(), u.getName(),
                        Standing.of(closed.stream()
                                .map(s -> bySession.getOrDefault(s.getId(), Map.of())
                                        .getOrDefault(u.getId(), AttendanceStatus.ABSENT))
                                .toList(), policy)))
                .sorted(Comparator.comparing((StudentStanding s) -> s.standing().risk()).reversed()
                        .thenComparingInt(s -> -s.standing().effectiveAbsences())
                        .thenComparing(StudentStanding::number))
                .toList();

        int average = rates.isEmpty() ? 0
                : (int) Math.round(rates.stream().mapToInt(SessionRate::rate).average().orElse(0));
        return new CourseStats(policy, average, countRisk(standings, AttendancePolicy.Risk.WARNING),
                countRisk(standings, AttendancePolicy.Risk.FAIL), rates, standings);
    }

    @Transactional
    public AttendancePolicy updatePolicy(Long courseId, Integer failAbsences, Integer latesPerAbsence,
                                         AuthUser user) {
        Course course = courseService.getOwnedCourse(courseId, user);
        AttendancePolicy policy = AttendancePolicy.validated(failAbsences, latesPerAbsence);
        course.updatePolicy(policy.failAbsences(), policy.latesPerAbsence());
        courses.save(course);
        return policy;
    }

    public List<MyStanding> myStandings(Long userId) {
        List<Long> courseIds = enrollments.findCourseIdsByUserId(userId);
        if (courseIds.isEmpty()) {
            return List.of();
        }
        List<AttendanceSession> closed = closedSessions(courseIds);
        Map<Long, AttendanceStatus> mine = closed.isEmpty() ? Map.of()
                : records.findByUserIdAndSessionIdIn(userId, closed.stream().map(AttendanceSession::getId).toList())
                        .stream()
                        .collect(Collectors.toMap(AttendanceRecord::getSessionId, AttendanceRecord::getStatus));
        Map<Long, List<AttendanceSession>> byCourse = closed.stream()
                .collect(Collectors.groupingBy(AttendanceSession::getCourseId));
        return courses.findAllById(courseIds).stream()
                .sorted(Comparator.comparing(Course::getName))
                .map(c -> {
                    AttendancePolicy policy = AttendancePolicy.of(c);
                    List<AttendanceStatus> statuses = byCourse.getOrDefault(c.getId(), List.of()).stream()
                            .map(s -> mine.getOrDefault(s.getId(), AttendanceStatus.ABSENT))
                            .toList();
                    return new MyStanding(String.valueOf(c.getId()), c.getName(), policy,
                            Standing.of(statuses, policy));
                })
                .toList();
    }

    private List<AttendanceSession> closedSessions(List<Long> courseIds) {
        return sessions.findByCourseIdInOrderByStartedAtDesc(courseIds).stream()
                .filter(s -> !s.isOpen())
                .sorted(Comparator.comparing(AttendanceSession::getStartedAt))
                .toList();
    }

    private Map<Long, Map<Long, AttendanceStatus>> statusesBySession(List<AttendanceSession> list) {
        Map<Long, Map<Long, AttendanceStatus>> result = new HashMap<>();
        if (list.isEmpty()) {
            return result;
        }
        for (AttendanceRecord r : records.findBySessionIdIn(list.stream().map(AttendanceSession::getId).toList())) {
            result.computeIfAbsent(r.getSessionId(), k -> new HashMap<>()).put(r.getUserId(), r.getStatus());
        }
        return result;
    }

    private static SessionRate sessionRate(AttendanceSession session, Map<Long, AttendanceStatus> statuses,
                                           long enrolled) {
        long attended = statuses.values().stream().filter(AttendanceStatus::isAttended).count();
        int rate = enrolled == 0 ? 0 : Math.round(attended * 100f / enrolled);
        return new SessionRate(String.valueOf(session.getId()), session.getStartedAt(), attended, enrolled, rate);
    }

    private static long countRisk(List<StudentStanding> list, AttendancePolicy.Risk risk) {
        return list.stream().filter(s -> s.standing().risk() == risk).count();
    }
}
