package com.pulsein.config;

import com.pulsein.course.Course;
import com.pulsein.course.CourseRepository;
import com.pulsein.course.Enrollment;
import com.pulsein.course.EnrollmentRepository;
import com.pulsein.user.Role;
import com.pulsein.user.User;
import com.pulsein.user.UserRepository;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(2)
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
public class DemoHistorySeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoHistorySeeder.class);
    private static final String PROFESSOR = "P2026001";
    private static final String COURSE_NAME = "자료구조 (데모)";
    private static final String PASSWORD = "1234";
    private static final int LATE_AFTER_MIN = 10;
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final LocalTime CLASS_TIME = LocalTime.of(13, 0);

    private record DemoStudent(String number, String name, String pattern) {
    }

    private static final List<DemoStudent> STUDENTS = List.of(
            new DemoStudent("202699001", "강하늘", "PPPPPPPPPP"),
            new DemoStudent("202699002", "김도윤", "PPPLPPPPPP"),
            new DemoStudent("202699003", "남지우", "PPAPPAPPAP"),
            new DemoStudent("202699004", "류서진", "PLPLPPLPPP"),
            new DemoStudent("202699005", "문예린", "PPPPPPPAPP"),
            new DemoStudent("202699006", "박시우", "APAPLAPLLA"),
            new DemoStudent("202699007", "서하준", "PPPPSPPPPP"),
            new DemoStudent("202699008", "오민지", "PPPPPPPPPL"),
            new DemoStudent("202699009", "윤태오", "LPPAPLPLPA"),
            new DemoStudent("202699010", "장유나", "PPPPPPPPPP"),
            new DemoStudent("202699011", "정은호", "PAPPPPPPPP"),
            new DemoStudent("202699012", "한소율", "PPPPPPLPPP"));

    private final UserRepository users;
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbc;
    private final SecureRandom random = new SecureRandom();

    public DemoHistorySeeder(UserRepository users, CourseRepository courses, EnrollmentRepository enrollments,
                             PasswordEncoder passwordEncoder, JdbcTemplate jdbc) {
        this.users = users;
        this.courses = courses;
        this.enrollments = enrollments;
        this.passwordEncoder = passwordEncoder;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void run(String... args) {
        User professor = users.findByNumber(PROFESSOR).orElse(null);
        if (professor == null || courses.findByProfessorIdOrderByNameAsc(professor.getId()).stream()
                .anyMatch(c -> c.getName().equals(COURSE_NAME))) {
            return;
        }
        String day = LocalDate.now(ZONE).getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN);
        Course course = courses.save(new Course(COURSE_NAME, "B", "2026-2", professor.getId(), "공학관 302호",
                day + " 13:00–14:50"));
        String hash = passwordEncoder.encode(PASSWORD);
        List<User> students = STUDENTS.stream()
                .map(s -> users.findByNumber(s.number())
                        .orElseGet(() -> users.save(new User(s.number(), s.name(), Role.STUDENT, hash))))
                .toList();
        students.forEach(s -> enrollments.save(new Enrollment(course.getId(), s.getId())));

        int weeks = STUDENTS.getFirst().pattern().length();
        Instant firstClass = LocalDate.now(ZONE).minusWeeks(weeks).atTime(CLASS_TIME).atZone(ZONE).toInstant();
        for (int week = 0; week < weeks; week++) {
            Instant startedAt = firstClass.plus(Duration.ofDays(7L * week));
            long sessionId = insertSession(course.getId(), startedAt);
            for (int i = 0; i < students.size(); i++) {
                insertRecord(sessionId, students.get(i).getId(), startedAt, STUDENTS.get(i).pattern().charAt(week));
            }
        }
        log.info("통계 데모 강의 '{}'를 넣었어요. 학생 {}~{}, 비밀번호 {}", COURSE_NAME,
                STUDENTS.getFirst().number(), STUDENTS.getLast().number(), PASSWORD);
    }

    private long insertSession(Long courseId, Instant startedAt) {
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        Long id = jdbc.queryForObject("""
                INSERT INTO attendance_sessions (course_id, started_at, ended_at, late_after_min, slot_seconds,
                                                 status, secret)
                VALUES (?, ?, ?, ?, 5, 'CLOSED', ?) RETURNING id
                """, Long.class, courseId, Timestamp.from(startedAt),
                Timestamp.from(startedAt.plus(Duration.ofMinutes(20))), LATE_AFTER_MIN, secret);
        return id == null ? 0 : id;
    }

    private void insertRecord(long sessionId, Long userId, Instant startedAt, char mark) {
        String status = switch (mark) {
            case 'P' -> "PRESENT";
            case 'L' -> "LATE";
            case 'S' -> "SUSPICIOUS";
            default -> null;
        };
        if (status == null) {
            return;
        }
        long minutes = mark == 'L' ? LATE_AFTER_MIN + 3 : 2;
        jdbc.update("""
                INSERT INTO attendance_records (session_id, user_id, submitted_at, status, manual, suspicion_score,
                                                suspicion_reasons)
                VALUES (?, ?, ?, ?, FALSE, ?, ?)
                """, sessionId, userId, Timestamp.from(startedAt.plus(Duration.ofMinutes(minutes))), status,
                mark == 'S' ? 60 : 0, mark == 'S' ? "SHARED_DEVICE" : null);
    }
}
