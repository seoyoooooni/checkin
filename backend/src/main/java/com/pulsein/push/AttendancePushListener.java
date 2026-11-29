package com.pulsein.push;

import com.pulsein.attendance.ManualRequestEvent;
import com.pulsein.course.Course;
import com.pulsein.course.CourseRepository;
import com.pulsein.course.EnrollmentRepository;
import com.pulsein.session.AttendanceSession;
import com.pulsein.session.SessionRepository;
import com.pulsein.session.SessionStartedEvent;
import com.pulsein.user.User;
import com.pulsein.user.UserRepository;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class AttendancePushListener {

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("M/d").withZone(ZoneId.of("Asia/Seoul"));

    private final PushService pushService;
    private final CourseRepository courses;
    private final SessionRepository sessions;
    private final EnrollmentRepository enrollments;
    private final UserRepository users;

    public AttendancePushListener(PushService pushService, CourseRepository courses, SessionRepository sessions,
                                  EnrollmentRepository enrollments, UserRepository users) {
        this.pushService = pushService;
        this.courses = courses;
        this.sessions = sessions;
        this.enrollments = enrollments;
        this.users = users;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onSessionStarted(SessionStartedEvent event) {
        courses.findById(event.courseId()).ifPresent(course -> pushService.notify(
                enrollments.findUserIdsByCourseId(course.getId()),
                new PushMessage(course.getName() + " 출석이 시작됐어요", "강의실에서 PulseIn을 열고 출석해주세요",
                        "/student/check-in", "session-" + event.sessionId())));
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onManualRequest(ManualRequestEvent event) {
        AttendanceSession session = sessions.findById(event.sessionId()).orElse(null);
        Course course = session == null ? null : courses.findById(session.getCourseId()).orElse(null);
        if (course == null) {
            return;
        }
        String classLabel = course.getName() + " " + DATE.format(session.getStartedAt()) + " 수업";
        switch (event.kind()) {
            case REQUESTED -> {
                String student = users.findById(event.studentId()).map(User::getName).orElse("학생");
                pushService.notify(List.of(course.getProfessorId()),
                        new PushMessage("출석 정정 요청이 왔어요", student + " · " + classLabel,
                                "/professor/courses/" + course.getId(), "requests-" + course.getId()));
            }
            case APPROVED_PRESENT, APPROVED_LATE -> pushService.notify(List.of(event.studentId()),
                    new PushMessage("출석 정정이 승인됐어요",
                            classLabel + "이 " + (event.kind() == ManualRequestEvent.Kind.APPROVED_LATE ? "지각" : "출석")
                                    + "으로 바뀌었어요",
                            "/student/attendance", "request-" + event.sessionId()));
            case REJECTED -> pushService.notify(List.of(event.studentId()),
                    new PushMessage("출석 정정 요청이 거절됐어요", classLabel + " · 궁금한 점은 교수님께 문의해주세요",
                            "/student/attendance", "request-" + event.sessionId()));
        }
    }
}
