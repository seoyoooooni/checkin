package com.pulsein.admin;

import com.pulsein.attendance.AttendanceRecordRepository;
import com.pulsein.attendance.AttendanceStatus;
import com.pulsein.course.Course;
import com.pulsein.course.CourseRepository;
import com.pulsein.course.Enrollment;
import com.pulsein.course.EnrollmentRepository;
import com.pulsein.session.SessionRepository;
import com.pulsein.user.Role;
import com.pulsein.user.User;
import com.pulsein.user.UserNumbers;
import com.pulsein.user.UserRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {

    private static final int MAX_ERRORS = 50;
    private static final int MIN_PASSWORD = 8;
    private static final String LOADTEST_SEMESTER = "loadtest";

    private final UserRepository users;
    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;
    private final SessionRepository sessions;
    private final AttendanceRecordRepository records;
    private final PasswordEncoder passwordEncoder;

    public AdminService(UserRepository users, CourseRepository courses, EnrollmentRepository enrollments,
                        SessionRepository sessions, AttendanceRecordRepository records,
                        PasswordEncoder passwordEncoder) {
        this.users = users;
        this.courses = courses;
        this.enrollments = enrollments;
        this.sessions = sessions;
        this.records = records;
        this.passwordEncoder = passwordEncoder;
    }

    public record ImportResult(int created, int skipped, List<String> errors) {
    }

    public record CourseStat(String courseId, String name, String section, String semester, String professorName,
                             long students, long sessions, long attended, double rate) {
    }

    private static final class Tally {

        int created;
        int skipped;
        final List<String> errors = new ArrayList<>();

        void error(int line, String message) {
            if (errors.size() < MAX_ERRORS) {
                errors.add(line + "번째 줄: " + message);
            }
        }

        ImportResult result() {
            return new ImportResult(created, skipped, List.copyOf(errors));
        }
    }

    @Transactional
    public ImportResult importUsers(String csv) {
        Tally tally = new Tally();
        Map<String, String> hashes = new HashMap<>();
        forEachRow(csv, "학번", (line, cells) -> {
            if (cells.size() < 3) {
                tally.error(line, "학번,이름,비밀번호 세 칸이 필요해요");
                return;
            }
            String number = UserNumbers.normalize(cells.get(0));
            Optional<Role> role = UserNumbers.roleOf(number);
            String name = cells.get(1);
            String password = cells.get(2);
            if (role.isEmpty()) {
                tally.error(line, "학번은 숫자, 교번은 P로 시작해야 해요");
            } else if (name.isEmpty() || name.length() > 50) {
                tally.error(line, "이름을 확인해주세요");
            } else if (password.length() < MIN_PASSWORD || password.length() > 72) {
                tally.error(line, "비밀번호는 8자 이상이어야 해요");
            } else if (users.findByNumber(number).isPresent()) {
                tally.skipped++;
            } else {
                String hash = hashes.computeIfAbsent(password, passwordEncoder::encode);
                users.save(new User(number, name, role.get(), hash));
                tally.created++;
            }
        });
        return tally.result();
    }

    @Transactional
    public ImportResult importCourses(String csv) {
        Tally tally = new Tally();
        forEachRow(csv, "과목", (line, cells) -> {
            if (cells.size() < 4) {
                tally.error(line, "과목명,분반,학기,교번 네 칸이 필요해요 (강의실,시간은 선택)");
                return;
            }
            String name = cells.get(0);
            String section = cells.get(1);
            String semester = cells.get(2);
            String room = cells.size() > 4 ? cells.get(4) : "";
            String schedule = cells.size() > 5 ? cells.get(5) : "";
            Optional<User> professor = users.findByNumber(UserNumbers.normalize(cells.get(3)))
                    .filter(u -> u.getRole() == Role.PROFESSOR);
            if (name.isEmpty() || name.length() > 100 || section.isEmpty() || section.length() > 10
                    || semester.isEmpty() || semester.length() > 10 || room.length() > 50 || schedule.length() > 50) {
                tally.error(line, "과목명, 분반, 학기 값을 확인해주세요");
            } else if (professor.isEmpty()) {
                tally.error(line, "가입한 교수의 교번이 아니에요");
            } else if (courses.existsByNameAndSectionAndSemesterAndProfessorId(name, section, semester,
                    professor.get().getId())) {
                tally.skipped++;
            } else {
                courses.save(new Course(name, section, semester, professor.get().getId(), room, schedule));
                tally.created++;
            }
        });
        return tally.result();
    }

    @Transactional
    public ImportResult importEnrollments(String csv) {
        Tally tally = new Tally();
        forEachRow(csv, "강의", (line, cells) -> {
            if (cells.size() < 2) {
                tally.error(line, "강의번호,학번 두 칸이 필요해요");
                return;
            }
            Long courseId;
            try {
                courseId = Long.valueOf(cells.get(0));
            } catch (NumberFormatException e) {
                tally.error(line, "강의번호는 숫자예요");
                return;
            }
            Optional<User> student = users.findByNumber(UserNumbers.normalize(cells.get(1)))
                    .filter(u -> u.getRole() == Role.STUDENT);
            if (!courses.existsById(courseId)) {
                tally.error(line, "없는 강의번호예요");
            } else if (student.isEmpty()) {
                tally.error(line, "가입한 학생의 학번이 아니에요");
            } else if (enrollments.existsByCourseIdAndUserId(courseId, student.get().getId())) {
                tally.skipped++;
            } else {
                enrollments.save(new Enrollment(courseId, student.get().getId()));
                tally.created++;
            }
        });
        return tally.result();
    }

    @Transactional(readOnly = true)
    public List<CourseStat> stats() {
        List<Course> all = courses.findAll().stream()
                .filter(c -> !LOADTEST_SEMESTER.equals(c.getSemester()))
                .toList();
        Map<Long, Long> students = toMap(enrollments.countGroupByCourse());
        Map<Long, Long> sessionCounts = toMap(sessions.countGroupByCourse());
        Map<Long, Long> attended = toMap(records.countByCourseAndStatusIn(
                List.of(AttendanceStatus.PRESENT, AttendanceStatus.LATE)));
        Map<Long, String> professors = users
                .findAllById(all.stream().map(Course::getProfessorId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(User::getId, User::getName));
        return all.stream()
                .sorted(Comparator.comparing(Course::getSemester).reversed().thenComparing(Course::getName))
                .map(c -> {
                    long s = students.getOrDefault(c.getId(), 0L);
                    long n = sessionCounts.getOrDefault(c.getId(), 0L);
                    long a = attended.getOrDefault(c.getId(), 0L);
                    double rate = s * n == 0 ? 0 : Math.round(a * 1000.0 / (s * n)) / 10.0;
                    return new CourseStat(String.valueOf(c.getId()), c.getName(), c.getSection(), c.getSemester(),
                            professors.getOrDefault(c.getProfessorId(), ""), s, n, a, rate);
                })
                .toList();
    }

    private static Map<Long, Long> toMap(List<Object[]> rows) {
        return rows.stream().collect(Collectors.toMap(r -> ((Number) r[0]).longValue(),
                r -> ((Number) r[1]).longValue(), Long::sum));
    }

    private interface RowHandler {

        void handle(int line, List<String> cells);
    }

    private static void forEachRow(String csv, String headerHint, RowHandler handler) {
        if (csv == null) {
            return;
        }
        String[] lines = csv.replace("﻿", "").split("\\r?\\n");
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i].trim();
            if (raw.isEmpty() || (i == 0 && raw.contains(headerHint))) {
                continue;
            }
            List<String> cells = new ArrayList<>();
            for (String cell : raw.split(",", -1)) {
                String c = cell.trim();
                if (c.length() >= 2 && c.startsWith("\"") && c.endsWith("\"")) {
                    c = c.substring(1, c.length() - 1).trim();
                }
                cells.add(c);
            }
            handler.handle(i + 1, cells);
        }
    }
}
