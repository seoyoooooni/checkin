package com.pulsein.attendance;

public record ManualRequestEvent(Long sessionId, Long studentId, Kind kind) {

    public enum Kind {
        REQUESTED,
        APPROVED_PRESENT,
        APPROVED_LATE,
        REJECTED
    }
}
