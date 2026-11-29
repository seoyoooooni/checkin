package com.pulsein.attendance;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceChangeRequestRepository extends JpaRepository<DeviceChangeRequest, Long> {

    Optional<DeviceChangeRequest> findFirstByUserIdAndStatus(Long userId, DeviceChangeRequest.Status status);

    List<DeviceChangeRequest> findByStatusOrderByCreatedAtAsc(DeviceChangeRequest.Status status);
}
