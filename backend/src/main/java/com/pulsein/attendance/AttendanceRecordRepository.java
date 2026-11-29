package com.pulsein.attendance;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, Long> {

    interface StatusCount {

        AttendanceStatus getStatus();

        long getTotal();
    }

    interface SessionStatusCount extends StatusCount {

        Long getSessionId();
    }

    List<AttendanceRecord> findBySessionId(Long sessionId);

    List<AttendanceRecord> findBySessionIdIn(Collection<Long> sessionIds);

    List<AttendanceRecord> findByUserIdAndSessionIdIn(Long userId, Collection<Long> sessionIds);

    Optional<AttendanceRecord> findBySessionIdAndUserId(Long sessionId, Long userId);

    long countBySessionId(Long sessionId);

    @Query("select r.status as status, count(r) as total from AttendanceRecord r "
            + "where r.sessionId = :sessionId group by r.status")
    List<StatusCount> countByStatus(@Param("sessionId") Long sessionId);

    @Query("select s.courseId, count(r) from AttendanceRecord r, AttendanceSession s "
            + "where r.sessionId = s.id and r.status in :statuses group by s.courseId")
    List<Object[]> countByCourseAndStatusIn(@Param("statuses") Collection<AttendanceStatus> statuses);

    @Query("select r.sessionId as sessionId, r.status as status, count(r) as total from AttendanceRecord r "
            + "where r.sessionId in :sessionIds group by r.sessionId, r.status")
    List<SessionStatusCount> countBySessionAndStatus(@Param("sessionIds") Collection<Long> sessionIds);
}
