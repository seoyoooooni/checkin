package com.pulsein.attendance;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ManualRequestRepository extends JpaRepository<ManualRequest, Long> {

    Optional<ManualRequest> findBySessionIdAndUserId(Long sessionId, Long userId);

    List<ManualRequest> findBySessionIdAndStatusOrderByCreatedAtAsc(Long sessionId, ManualRequest.Status status);

    List<ManualRequest> findBySessionIdInAndStatusOrderByCreatedAtAsc(Collection<Long> sessionIds,
                                                                     ManualRequest.Status status);

    List<ManualRequest> findByUserIdAndSessionIdIn(Long userId, Collection<Long> sessionIds);

    long countBySessionIdAndStatus(Long sessionId, ManualRequest.Status status);
}
