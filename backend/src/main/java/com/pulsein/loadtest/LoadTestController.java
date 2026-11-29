package com.pulsein.loadtest;

import com.pulsein.attendance.AttendanceRecordRepository;
import com.pulsein.attendance.Device;
import com.pulsein.attendance.DeviceRepository;
import com.pulsein.auth.AuthUser;
import com.pulsein.auth.JwtProvider;
import com.pulsein.common.ApiException;
import com.pulsein.common.Hashing;
import com.pulsein.course.Course;
import com.pulsein.course.CourseRepository;
import com.pulsein.course.Enrollment;
import com.pulsein.course.EnrollmentRepository;
import com.pulsein.session.AttendanceSession;
import com.pulsein.session.OpenSessionCache;
import com.pulsein.session.SessionRepository;
import com.pulsein.session.SessionService;
import com.pulsein.user.Role;
import com.pulsein.user.User;
import com.pulsein.user.UserRepository;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "app.loadtest.enabled", havingValue = "true")
public class LoadTestController {

    private static final int MAX_STUDENTS = 2000;

    private final UserRepository users;
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;
    private final DeviceRepository devices;
    private final SessionService sessionService;
    private final SessionRepository sessions;
    private final OpenSessionCache openSessions;
    private final AttendanceRecordRepository records;
    private final JwtProvider jwtProvider;
    private final PasswordEncoder passwordEncoder;
    private final String writeMode;

    public LoadTestController(UserRepository users, CourseRepository courses, EnrollmentRepository enrollments,
                              DeviceRepository devices, SessionService sessionService, SessionRepository sessions,
                              OpenSessionCache openSessions, AttendanceRecordRepository records,
                              JwtProvider jwtProvider, PasswordEncoder passwordEncoder,
                              @Value("${app.attendance.write-mode}") String writeMode) {
        this.users = users;
        this.courses = courses;
        this.enrollments = enrollments;
        this.devices = devices;
        this.sessionService = sessionService;
        this.sessions = sessions;
        this.openSessions = openSessions;
        this.records = records;
        this.jwtProvider = jwtProvider;
        this.passwordEncoder = passwordEncoder;
        this.writeMode = writeMode;
    }

    public record SetupRequest(Integer students, Integer lateAfterMin) {
    }

    public record Student(String token, String deviceId) {
    }

    public record SetupResponse(String sessionId, int slotSeconds, String secret, String writeMode,
                                List<Student> students) {
    }

    public record Summary(String sessionId, long records, Map<String, Long> byStatus) {
    }

    @PostMapping("/api/loadtest/setup")
    public SetupResponse setup(@RequestBody SetupRequest request) {
        int n = request.students() == null ? 100 : request.students();
        if (n < 1 || n > MAX_STUDENTS) {
            throw ApiException.badRequest("학생 수는 1~" + MAX_STUDENTS + "명이에요");
        }
        String run = String.valueOf(System.currentTimeMillis() % 100_000_000L);
        String hash = passwordEncoder.encode("loadtest-" + run);
        User professor = users.save(new User("LTP" + run, "부하테스트 교수", Role.PROFESSOR, hash));
        Course course = courses.save(new Course("부하테스트 " + run, "LT", "loadtest", professor.getId(), "", ""));

        List<User> created = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            created.add(new User("LT" + run + String.format("%04d", i), "학생" + i, Role.STUDENT, hash));
        }
        created = users.saveAll(created);
        List<Enrollment> enrolls = new ArrayList<>(n);
        List<Device> devs = new ArrayList<>(n);
        List<Student> out = new ArrayList<>(n);
        for (int i = 0; i < created.size(); i++) {
            User u = created.get(i);
            String deviceId = "lt-" + run + "-" + i;
            enrolls.add(new Enrollment(course.getId(), u.getId()));
            devs.add(new Device(u.getId(), Hashing.sha256(deviceId)));
            out.add(new Student(jwtProvider.issue(u), deviceId));
        }
        enrollments.saveAll(enrolls);
        devices.saveAll(devs);

        int late = request.lateAfterMin() == null ? 10 : request.lateAfterMin();
        AttendanceSession session = sessionService.start(course.getId(), late,
                new AuthUser(professor.getId(), Role.PROFESSOR));
        openSessions.refresh();
        return new SetupResponse(String.valueOf(session.getId()), session.getSlotSeconds(),
                Base64.getEncoder().encodeToString(session.getSecret()), writeMode, out);
    }

    @GetMapping("/api/loadtest/sessions/{sessionId}/summary")
    public Summary summary(@PathVariable Long sessionId) {
        if (!sessions.existsById(sessionId)) {
            throw ApiException.notFound("세션이 없어요");
        }
        Map<String, Long> byStatus = records.countByStatus(sessionId).stream()
                .collect(Collectors.toMap(c -> c.getStatus().name(), AttendanceRecordRepository.StatusCount::getTotal));
        return new Summary(String.valueOf(sessionId), records.countBySessionId(sessionId), byStatus);
    }
}
