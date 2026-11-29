package com.pulsein.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pulsein.auth.AuthUser;
import com.pulsein.auth.JwtProvider;
import com.pulsein.course.Course;
import com.pulsein.course.CourseRepository;
import com.pulsein.course.Enrollment;
import com.pulsein.course.EnrollmentRepository;
import com.pulsein.session.AttendanceSession;
import com.pulsein.session.OpenSessionCache;
import com.pulsein.session.SessionService;
import com.pulsein.token.TokenService;
import com.pulsein.user.Role;
import com.pulsein.user.User;
import com.pulsein.user.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.seed.enabled=false", "app.suspicion.same-ip-limit=0"})
abstract class CheckInScenarios {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16"));
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7"))
            .withExposedPorts(6379);
    private static final AtomicInteger SEQ = new AtomicInteger();

    static {
        POSTGRES.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    UserRepository users;
    @Autowired
    CourseRepository courses;
    @Autowired
    EnrollmentRepository enrollments;
    @Autowired
    SessionService sessionService;
    @Autowired
    OpenSessionCache openSessions;
    @Autowired
    TokenService tokens;
    @Autowired
    JwtProvider jwt;
    @Autowired
    AttendanceRecordRepository records;
    @Autowired
    CheckInService checkInService;
    @Autowired
    ManualRequestService manualRequests;
    @Autowired
    RecordService recordService;

    record Fixture(AuthUser professor, Course course, AttendanceSession session) {
    }

    Fixture openSession(int lateAfterMin) {
        int n = SEQ.incrementAndGet();
        User professor = users.save(new User("P" + (8_000_000 + n), "교수" + n, Role.PROFESSOR, "x"));
        Course course = courses.save(new Course("과목" + n, "A", "2026-2", professor.getId(), "", ""));
        AuthUser auth = new AuthUser(professor.getId(), Role.PROFESSOR);
        AttendanceSession session = sessionService.start(course.getId(), lateAfterMin, auth);
        openSessions.refresh();
        return new Fixture(auth, course, session);
    }

    User student(Course course) {
        int n = SEQ.incrementAndGet();
        User u = users.save(new User(String.valueOf(700_000_000 + n), "학생" + n, Role.STUDENT, "x"));
        enrollments.save(new Enrollment(course.getId(), u.getId()));
        return u;
    }

    String token(AttendanceSession session) {
        return tokens.tick(session, System.currentTimeMillis()).token();
    }

    ResultActions checkIn(User student, String token, String deviceId) throws Exception {
        return mvc.perform(post("/api/check-in")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.issue(student))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"deviceId\":\"" + deviceId + "-" + student.getId()
                        + "\"}"));
    }

    static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 10_000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("10초 안에 조건이 맞지 않았어요");
            }
            Thread.sleep(50);
        }
    }

    AttendanceStatus storedStatus(AttendanceSession session, User student) throws InterruptedException {
        await(() -> records.findBySessionIdAndUserId(session.getId(), student.getId()).isPresent());
        return records.findBySessionIdAndUserId(session.getId(), student.getId()).orElseThrow().getStatus();
    }

    @Test
    void presentThenDuplicate() throws Exception {
        Fixture f = openSession(10);
        User s = student(f.course());
        checkIn(s, token(f.session()), "phone-a").andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PRESENT"))
                .andExpect(jsonPath("$.courseName").value(f.course().getName()));
        checkIn(s, token(f.session()), "phone-a").andExpect(jsonPath("$.code").value("DUPLICATE"));
        assertThat(storedStatus(f.session(), s)).isEqualTo(AttendanceStatus.PRESENT);
    }

    @Test
    void lateAfterThreshold() throws Exception {
        Fixture f = openSession(0);
        User s = student(f.course());
        Thread.sleep(20);
        checkIn(s, token(f.session()), "phone-a").andExpect(jsonPath("$.code").value("LATE"));
        assertThat(storedStatus(f.session(), s)).isEqualTo(AttendanceStatus.LATE);
    }

    @Test
    void expiredToken() throws Exception {
        Fixture f = openSession(10);
        User s = student(f.course());
        long old = System.currentTimeMillis() - 3L * f.session().getSlotSeconds() * 1000;
        checkIn(s, tokens.tick(f.session(), old).token(), "phone-a")
                .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
    }

    @Test
    void tokenFromAnotherCourse() throws Exception {
        Fixture mine = openSession(10);
        Fixture other = openSession(10);
        User s = student(mine.course());
        checkIn(s, token(other.session()), "phone-a").andExpect(jsonPath("$.code").value("NOT_ENROLLED"));
    }

    @Test
    void malformedToken() throws Exception {
        Fixture f = openSession(10);
        User s = student(f.course());
        checkIn(s, "12345", "phone-a").andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void secondDeviceIsRejected() throws Exception {
        Fixture f = openSession(10);
        User s = student(f.course());
        checkIn(s, "12345", "phone-a").andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        checkIn(s, token(f.session()), "phone-b").andExpect(jsonPath("$.code").value("UNREGISTERED_DEVICE"));
    }

    @Test
    void closedSession() throws Exception {
        Fixture f = openSession(10);
        User s = student(f.course());
        AttendanceSession closed = sessionService.close(f.session().getId(), f.professor());
        openSessions.refresh();
        String last = tokens.tick(closed, closed.getEndedAt().toEpochMilli()).token();
        checkIn(s, last, "phone-a").andExpect(jsonPath("$.code").value("SESSION_CLOSED"));
    }

    @Test
    void rateLimited() throws Exception {
        Fixture f = openSession(10);
        User s = student(f.course());
        for (int i = 0; i < 10; i++) {
            checkIn(s, "12345", "phone-a").andExpect(status().isOk());
        }
        checkIn(s, "12345", "phone-a").andExpect(status().isTooManyRequests());
    }

    @Test
    void manualApprovalBlocksLaterCheckIn() throws Exception {
        Fixture f = openSession(10);
        User s = student(f.course());
        ManualRequestService.RequestDto request = manualRequests.request(s.getId(), f.session().getId(), "마이크 고장");
        assertThat(manualRequests.pendingForSession(f.session().getId(), f.professor())).hasSize(1);
        manualRequests.decide(Long.valueOf(request.id()), "PRESENT", f.professor());
        assertThat(manualRequests.pendingForSession(f.session().getId(), f.professor())).isEmpty();
        RecordDto row = recordService.roster(f.session().getId(), f.professor()).get(0);
        assertThat(row.status()).isEqualTo("PRESENT");
        assertThat(row.manual()).isTrue();
        checkIn(s, token(f.session()), "phone-a").andExpect(jsonPath("$.code").value("DUPLICATE"));
    }

    @Test
    void rushOfStudentsIsRecordedOnce() throws Exception {
        Fixture f = openSession(10);
        List<User> students = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            students.add(student(f.course()));
        }
        Map<CheckInCode, AtomicInteger> codes = new ConcurrentHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(32);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < students.size(); i++) {
                User u = students.get(i);
                String ip = "10.0.0." + (i % 250);
                for (int attempt = 0; attempt < 2; attempt++) {
                    futures.add(pool.submit(() -> {
                        CheckInService.Result r = checkInService.checkIn(u.getId(), token(f.session()),
                                "phone-" + u.getId(), ip);
                        codes.computeIfAbsent(r.code(), k -> new AtomicInteger()).incrementAndGet();
                    }));
                }
            }
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(codes.get(CheckInCode.PRESENT)).hasValue(100);
        assertThat(codes.get(CheckInCode.DUPLICATE)).hasValue(100);
        await(() -> records.countBySessionId(f.session().getId()) == 100);
        Thread.sleep(500);
        assertThat(records.countBySessionId(f.session().getId())).isEqualTo(100);
    }
}
