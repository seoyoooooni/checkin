package com.pulsein.session;

import com.pulsein.course.Course;
import com.pulsein.course.CourseRepository;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OpenSessionCache {

    private final SessionRepository sessions;
    private final CourseRepository courses;
    private volatile Snapshot snapshot = new Snapshot(List.of(), Map.of());

    public OpenSessionCache(SessionRepository sessions, CourseRepository courses) {
        this.sessions = sessions;
        this.courses = courses;
    }

    private record Snapshot(List<AttendanceSession> open, Map<Long, Course> courses) {
    }

    @Scheduled(fixedRate = 500)
    public void refresh() {
        List<AttendanceSession> open = sessions.findByStatus(SessionStatus.OPEN);
        List<Long> courseIds = open.stream().map(AttendanceSession::getCourseId).distinct().toList();
        Map<Long, Course> byId = courseIds.isEmpty()
                ? Map.of()
                : courses.findAllById(courseIds).stream().collect(Collectors.toMap(Course::getId, Function.identity()));
        snapshot = new Snapshot(List.copyOf(open), byId);
    }

    public List<AttendanceSession> all() {
        return snapshot.open();
    }

    public String courseName(Long courseId) {
        Course c = snapshot.courses().get(courseId);
        return c == null ? null : c.getName();
    }
}
