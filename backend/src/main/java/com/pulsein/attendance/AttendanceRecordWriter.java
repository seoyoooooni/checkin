package com.pulsein.attendance;

import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AttendanceRecordWriter {

    private static final String UPSERT = """
            INSERT INTO attendance_records (session_id, user_id, device_id, submitted_at, token_slot, ip_hash, status,
                                            manual, suspicion_score, suspicion_reasons)
            VALUES (?, ?, ?, ?, ?, ?, ?, FALSE, ?, ?)
            ON CONFLICT (session_id, user_id) DO UPDATE SET
                device_id = EXCLUDED.device_id,
                submitted_at = EXCLUDED.submitted_at,
                token_slot = EXCLUDED.token_slot,
                ip_hash = EXCLUDED.ip_hash,
                status = EXCLUDED.status,
                manual = FALSE,
                suspicion_score = EXCLUDED.suspicion_score,
                suspicion_reasons = EXCLUDED.suspicion_reasons
            WHERE attendance_records.status = 'ABSENT'
            """;

    private final JdbcTemplate jdbc;

    public AttendanceRecordWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean save(CheckInEvent e) {
        return jdbc.update(UPSERT, e.sessionId(), e.userId(), e.deviceId(),
                OffsetDateTime.ofInstant(Instant.ofEpochMilli(e.submittedAtMillis()), ZoneOffset.UTC), e.slot(),
                e.ipHash(), e.status().name(), e.suspicionScore(), e.suspicionReasons()) > 0;
    }

    @Transactional
    public void saveAll(List<CheckInEvent> events) {
        jdbc.batchUpdate(UPSERT, events, events.size(), (ps, e) -> {
            ps.setLong(1, e.sessionId());
            ps.setLong(2, e.userId());
            if (e.deviceId() == null) {
                ps.setNull(3, Types.BIGINT);
            } else {
                ps.setLong(3, e.deviceId());
            }
            ps.setObject(4, OffsetDateTime.ofInstant(Instant.ofEpochMilli(e.submittedAtMillis()), ZoneOffset.UTC));
            ps.setLong(5, e.slot());
            ps.setString(6, e.ipHash());
            ps.setString(7, e.status().name());
            ps.setInt(8, e.suspicionScore());
            ps.setString(9, e.suspicionReasons());
        });
    }
}
