-- Additive VOLUNTEER_HOURS schema; apply only to the intended SEMO schema.
-- Reapplying preserves claims, immutable proof/credit/reversal events and UUID results.
-- Keep all three tables on application rollback. Do not delete recognized or revoked history.
CREATE TABLE IF NOT EXISTS volunteer_time_claim (
    volunteer_time_claim_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    activity_title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    break_minutes INT NOT NULL,
    recorded_minutes INT NOT NULL,
    evidence_text VARCHAR(2000) NOT NULL,
    evidence_url VARCHAR(2000) NULL,
    status_code VARCHAR(20) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    previous_claim_id BIGINT NULL,
    submitted_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_volunteer_claim_club UNIQUE (volunteer_time_claim_id, club_id),
    CONSTRAINT fk_volunteer_claim_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_volunteer_claim_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_volunteer_claim_previous FOREIGN KEY (previous_claim_id, club_id) REFERENCES volunteer_time_claim (volunteer_time_claim_id, club_id),

    CONSTRAINT ck_volunteer_claim_status CHECK (
        status_code IN ('DRAFT', 'SUBMITTED', 'RETURNED', 'APPROVED', 'WITHDRAWN', 'REVOKED')
    ),
    CONSTRAINT ck_volunteer_claim_version CHECK (row_version >= 0),

    CONSTRAINT ck_volunteer_claim_time CHECK (
        starts_at < ends_at
        AND recorded_minutes BETWEEN 1 AND 1440
        AND break_minutes BETWEEN 0 AND 1439
        AND recorded_minutes + break_minutes <= 1440
    ),
    CONSTRAINT ck_volunteer_claim_submission CHECK (
        status_code NOT IN ('SUBMITTED', 'RETURNED', 'APPROVED', 'REVOKED')
        OR submitted_at IS NOT NULL
    ),
    INDEX idx_volunteer_claim_feed (club_id, status_code, volunteer_time_claim_id),
    INDEX idx_volunteer_claim_owner (club_id, club_profile_id, status_code, volunteer_time_claim_id),
    INDEX idx_volunteer_claim_overlap (club_id, club_profile_id, status_code, starts_at, ends_at),
    INDEX idx_volunteer_claim_review (club_id, status_code, submitted_at, club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS volunteer_time_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    volunteer_time_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    volunteer_time_claim_id BIGINT NOT NULL,
    source_event_id BIGINT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    activity_title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    break_minutes INT NOT NULL,
    recorded_minutes INT NOT NULL,
    evidence_text VARCHAR(2000) NOT NULL,
    evidence_url VARCHAR(2000) NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(20) NOT NULL,
    to_status_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    credit_delta_minutes INT NOT NULL DEFAULT 0,
    credited_minutes_after INT NOT NULL DEFAULT 0,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_volunteer_event_club UNIQUE (volunteer_time_event_id, club_id),
    CONSTRAINT uk_volunteer_event_source UNIQUE (volunteer_time_event_id, volunteer_time_claim_id, club_id),

    CONSTRAINT fk_volunteer_event_claim FOREIGN KEY (volunteer_time_claim_id, club_id) REFERENCES volunteer_time_claim (volunteer_time_claim_id, club_id),
    CONSTRAINT fk_volunteer_event_source FOREIGN KEY (source_event_id, volunteer_time_claim_id, club_id) REFERENCES volunteer_time_event (volunteer_time_event_id, volunteer_time_claim_id, club_id),

    CONSTRAINT fk_volunteer_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_volunteer_event_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_volunteer_event_version CHECK (row_version >= 0),
    CONSTRAINT ck_volunteer_event_time CHECK (
        starts_at < ends_at
        AND recorded_minutes BETWEEN 1 AND 1440
        AND break_minutes BETWEEN 0 AND 1439
        AND recorded_minutes + break_minutes <= 1440
    ),
    CONSTRAINT ck_volunteer_event_action CHECK (
        action_code IN ('CREATE', 'UPDATE', 'SUBMIT', 'WITHDRAW', 'APPROVE', 'RETURN', 'REVOKE')
    ),
    CONSTRAINT ck_volunteer_event_source CHECK (
        (
            action_code IN ('APPROVE', 'RETURN', 'REVOKE')
            AND source_event_id IS NOT NULL
        )
        OR (
            action_code IN ('CREATE', 'UPDATE', 'SUBMIT', 'WITHDRAW')
            AND source_event_id IS NULL
        )
    ),
    CONSTRAINT ck_volunteer_event_status CHECK (
        to_status_code IN ('DRAFT', 'SUBMITTED', 'RETURNED', 'APPROVED', 'WITHDRAWN', 'REVOKED')
        AND from_status_code IN ('', 'DRAFT', 'SUBMITTED', 'RETURNED', 'APPROVED')
    ),
    CONSTRAINT ck_volunteer_event_credit CHECK (
        (
            action_code = 'APPROVE'
            AND credit_delta_minutes = recorded_minutes
            AND credited_minutes_after = recorded_minutes
            AND from_status_code = 'SUBMITTED'
            AND to_status_code = 'APPROVED'
        )
        OR (
            action_code = 'REVOKE'
            AND credit_delta_minutes = - recorded_minutes
            AND credited_minutes_after = 0
            AND from_status_code = 'APPROVED'
            AND to_status_code = 'REVOKED'
        )
        OR (
            action_code NOT IN ('APPROVE', 'REVOKE')
            AND credit_delta_minutes = 0
            AND credited_minutes_after = 0
        )
    ),
    INDEX idx_volunteer_event_history (volunteer_time_claim_id, volunteer_time_event_id),
    INDEX idx_volunteer_event_latest (volunteer_time_claim_id, action_code, volunteer_time_event_id),
    INDEX idx_volunteer_event_credit (club_id, club_profile_id, volunteer_time_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS volunteer_time_operation (
    volunteer_time_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    volunteer_time_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_volunteer_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_volunteer_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_volunteer_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_volunteer_operation_event FOREIGN KEY (volunteer_time_event_id, club_id) REFERENCES volunteer_time_event (volunteer_time_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
