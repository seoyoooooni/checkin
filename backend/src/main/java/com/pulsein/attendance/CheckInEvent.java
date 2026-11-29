package com.pulsein.attendance;

import java.util.HashMap;
import java.util.Map;

public record CheckInEvent(
        Long sessionId,
        Long userId,
        Long deviceId,
        long slot,
        String ipHash,
        AttendanceStatus status,
        long submittedAtMillis,
        int suspicionScore,
        String suspicionReasons) {

    public Map<String, String> toMap() {
        Map<String, String> m = new HashMap<>();
        m.put("sessionId", String.valueOf(sessionId));
        m.put("userId", String.valueOf(userId));
        if (deviceId != null) {
            m.put("deviceId", String.valueOf(deviceId));
        }
        m.put("slot", String.valueOf(slot));
        if (ipHash != null) {
            m.put("ipHash", ipHash);
        }
        m.put("status", status.name());
        m.put("submittedAt", String.valueOf(submittedAtMillis));
        m.put("score", String.valueOf(suspicionScore));
        if (suspicionReasons != null) {
            m.put("reasons", suspicionReasons);
        }
        return m;
    }

    public static CheckInEvent fromMap(Map<String, String> m) {
        String deviceId = m.get("deviceId");
        return new CheckInEvent(
                Long.valueOf(m.get("sessionId")),
                Long.valueOf(m.get("userId")),
                deviceId == null ? null : Long.valueOf(deviceId),
                Long.parseLong(m.get("slot")),
                m.get("ipHash"),
                AttendanceStatus.valueOf(m.get("status")),
                Long.parseLong(m.get("submittedAt")),
                Integer.parseInt(m.getOrDefault("score", "0")),
                m.get("reasons"));
    }
}
