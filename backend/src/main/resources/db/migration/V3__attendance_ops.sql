ALTER TABLE attendance_records ADD COLUMN suspicion_reasons VARCHAR(200);
CREATE INDEX idx_records_user ON attendance_records (user_id);
CREATE INDEX idx_sessions_course ON attendance_sessions (course_id);

CREATE TABLE manual_requests (
    id         BIGSERIAL PRIMARY KEY,
    session_id BIGINT      NOT NULL REFERENCES attendance_sessions (id),
    user_id    BIGINT      NOT NULL REFERENCES users (id),
    status     VARCHAR(20) NOT NULL,
    reason     VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_at TIMESTAMPTZ,
    decided_by BIGINT REFERENCES users (id),
    UNIQUE (session_id, user_id)
);
CREATE INDEX idx_manual_requests_status ON manual_requests (status);

CREATE TABLE device_change_requests (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id),
    device_hash VARCHAR(64) NOT NULL,
    status      VARCHAR(20) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_at  TIMESTAMPTZ,
    decided_by  BIGINT REFERENCES users (id)
);
CREATE INDEX idx_device_requests_status ON device_change_requests (status);
