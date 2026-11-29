package com.pulsein.session;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SessionRepository extends JpaRepository<AttendanceSession, Long> {

    Optional<AttendanceSession> findFirstByCourseIdAndStatus(Long courseId, SessionStatus status);

    List<AttendanceSession> findByStatus(SessionStatus status);

    List<AttendanceSession> findByCourseIdOrderByStartedAtDesc(Long courseId);

    List<AttendanceSession> findByCourseIdInOrderByStartedAtDesc(Collection<Long> courseIds);

    long countByCourseId(Long courseId);

    @Query("select s.courseId, count(s) from AttendanceSession s group by s.courseId")
    List<Object[]> countGroupByCourse();

    List<AttendanceSession> findByStatusAndCourseIdIn(SessionStatus status, Collection<Long> courseIds);

    List<AttendanceSession> findByStatusAndCourseIdInAndEndedAtAfter(
            SessionStatus status, Collection<Long> courseIds, Instant endedAfter);
}
