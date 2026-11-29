package com.pulsein.attendance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "device_change_requests")
public class DeviceChangeRequest {

    public enum Status {
        PENDING,
        APPROVED,
        REJECTED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "device_hash", nullable = false)
    private String deviceHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by")
    private Long decidedBy;

    protected DeviceChangeRequest() {
    }

    public DeviceChangeRequest(Long userId, String deviceHash) {
        this.userId = userId;
        this.deviceHash = deviceHash;
        this.status = Status.PENDING;
        this.createdAt = Instant.now();
    }

    public void replaceDevice(String deviceHash) {
        this.deviceHash = deviceHash;
        this.createdAt = Instant.now();
    }

    public void decide(boolean approved, Long by) {
        this.status = approved ? Status.APPROVED : Status.REJECTED;
        this.decidedAt = Instant.now();
        this.decidedBy = by;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getDeviceHash() {
        return deviceHash;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
