-- Existing attendance and poll extensions; no catalog or activation changes.
CREATE TABLE IF NOT EXISTS schedule_attendance_qr (
    event_id BIGINT PRIMARY KEY,
    token_hash VARCHAR(64) NOT NULL,
    issuer_profile_id BIGINT NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_attendance_qr_event FOREIGN KEY (event_id) REFERENCES club_schedule_event (event_id) ON DELETE CASCADE,
    CONSTRAINT fk_attendance_qr_issuer FOREIGN KEY (issuer_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS schedule_vote_reminder (
    vote_id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL,
    minutes_before INT NOT NULL,
    revision BIGINT NOT NULL,
    dispatch_deadline DATETIME(6) NULL,
    after_profile_id BIGINT NOT NULL,
    completed_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_vote_reminder_vote FOREIGN KEY (vote_id) REFERENCES club_schedule_vote (vote_id) ON DELETE CASCADE,
    CONSTRAINT ck_vote_reminder_lead CHECK (minutes_before IN (10, 60, 1440)),

    INDEX idx_vote_reminder_enabled (enabled, vote_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
