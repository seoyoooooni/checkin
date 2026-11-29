package com.pulsein.attendance;

import com.pulsein.auth.AuthUser;
import com.pulsein.course.Course;
import com.pulsein.course.CourseService;
import com.pulsein.course.EnrollmentRepository;
import com.pulsein.session.AttendanceSession;
import com.pulsein.session.SessionRepository;
import com.pulsein.user.User;
import com.pulsein.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AttendanceExportService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter HEADER = DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(ZONE);
    private static final Map<AttendanceStatus, String> LABEL = new EnumMap<>(Map.of(
            AttendanceStatus.PRESENT, "출석",
            AttendanceStatus.LATE, "지각",
            AttendanceStatus.ABSENT, "결석",
            AttendanceStatus.SUSPICIOUS, "의심"));

    private final CourseService courseService;
    private final SessionRepository sessions;
    private final EnrollmentRepository enrollments;
    private final UserRepository users;
    private final AttendanceRecordRepository records;

    public AttendanceExportService(CourseService courseService, SessionRepository sessions,
                                   EnrollmentRepository enrollments, UserRepository users,
                                   AttendanceRecordRepository records) {
        this.courseService = courseService;
        this.sessions = sessions;
        this.enrollments = enrollments;
        this.users = users;
        this.records = records;
    }

    public record CsvFile(String filename, byte[] content) {
    }

    @Transactional(readOnly = true)
    public CsvFile export(Long courseId, AuthUser user) {
        Course course = courseService.getOwnedCourse(courseId, user);
        List<AttendanceSession> list = new ArrayList<>(sessions.findByCourseIdOrderByStartedAtDesc(courseId));
        list.sort(Comparator.comparing(AttendanceSession::getStartedAt));
        List<User> students = users.findAllById(enrollments.findUserIdsByCourseId(courseId)).stream()
                .sorted(Comparator.comparing(User::getNumber))
                .toList();

        Map<Long, Map<Long, AttendanceStatus>> statusBySession = new HashMap<>();
        if (!list.isEmpty()) {
            for (AttendanceRecord r : records.findBySessionIdIn(list.stream().map(AttendanceSession::getId).toList())) {
                statusBySession.computeIfAbsent(r.getSessionId(), k -> new HashMap<>())
                        .put(r.getUserId(), r.getStatus());
            }
        }

        StringBuilder csv = new StringBuilder("﻿");
        List<String> header = new ArrayList<>(List.of("학번", "이름"));
        list.forEach(s -> header.add(HEADER.format(s.getStartedAt())));
        header.addAll(List.of("출석", "지각", "결석", "의심", "출석률(%)"));
        line(csv, header);

        for (User student : students) {
            List<String> row = new ArrayList<>(List.of(student.getNumber(), student.getName()));
            Map<AttendanceStatus, Integer> tally = new EnumMap<>(AttendanceStatus.class);
            for (AttendanceSession s : list) {
                AttendanceStatus status = statusBySession.getOrDefault(s.getId(), Map.of())
                        .getOrDefault(student.getId(), AttendanceStatus.ABSENT);
                tally.merge(status, 1, Integer::sum);
                row.add(LABEL.get(status));
            }
            int present = tally.getOrDefault(AttendanceStatus.PRESENT, 0);
            int late = tally.getOrDefault(AttendanceStatus.LATE, 0);
            row.add(String.valueOf(present));
            row.add(String.valueOf(late));
            row.add(String.valueOf(tally.getOrDefault(AttendanceStatus.ABSENT, 0)));
            row.add(String.valueOf(tally.getOrDefault(AttendanceStatus.SUSPICIOUS, 0)));
            row.add(list.isEmpty() ? "0" : String.valueOf(Math.round((present + late) * 100.0 / list.size())));
            line(csv, row);
        }

        String filename = course.getName() + "_" + course.getSection() + "반_출석부.csv";
        return new CsvFile(filename, csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void line(StringBuilder out, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(escape(cells.get(i)));
        }
        out.append("\r\n");
    }

    private static String escape(String value) {
        String v = value == null ? "" : value;
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            return "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }
}
