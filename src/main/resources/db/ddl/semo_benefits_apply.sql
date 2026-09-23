-- Additive MEMBERSHIP_BENEFIT schema. Keep all four tables when rolling back application code.
-- Apply only to the intended SEMO schema; existing activation, grants, quotas and immutable use/correction records are preserved.
CREATE TABLE IF NOT EXISTS membership_benefit (
    membership_benefit_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    redemption_instructions VARCHAR(2000) NOT NULL,
    starts_on DATE NOT NULL,
    ends_on DATE NOT NULL,
    total_quantity INT NOT NULL,
    per_member_limit INT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_membership_benefit_club UNIQUE (membership_benefit_id, club_id),
    CONSTRAINT fk_membership_benefit_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT ck_membership_benefit_limits CHECK (
        total_quantity BETWEEN 1 AND 1000000
        AND per_member_limit BETWEEN 1 AND 100
        AND per_member_limit <= total_quantity
    ),
    CONSTRAINT ck_membership_benefit_version CHECK (row_version >= 0),

    CONSTRAINT ck_membership_benefit_dates CHECK (ends_on >= starts_on),
    CONSTRAINT ck_membership_benefit_status CHECK (status_code IN ('ACTIVE', 'PAUSED', 'CLOSED')),

    INDEX idx_membership_benefit_feed (club_id, status_code, ends_on, membership_benefit_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS benefit_issuance (
    benefit_issuance_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    membership_benefit_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL DEFAULT '',
    note VARCHAR(1000) NOT NULL DEFAULT '',
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_benefit_issuance_scope UNIQUE (benefit_issuance_id, membership_benefit_id, club_id),
    CONSTRAINT fk_benefit_issuance_benefit FOREIGN KEY (membership_benefit_id, club_id) REFERENCES membership_benefit (membership_benefit_id, club_id),

    CONSTRAINT fk_benefit_issuance_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_benefit_issuance_status CHECK (status_code IN ('ISSUED', 'REDEEMED', 'CANCELLED', 'EXPIRED')),

    INDEX idx_benefit_issuance_person (club_id, club_profile_id, status_code, membership_benefit_id),
    INDEX idx_benefit_issuance_quota (membership_benefit_id, status_code, club_profile_id),
    INDEX idx_benefit_issuance_history (membership_benefit_id, club_profile_id, benefit_issuance_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS benefit_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    benefit_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    membership_benefit_id BIGINT NOT NULL,
    benefit_issuance_id BIGINT NULL,
    source_event_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(20) NOT NULL,
    to_status_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL DEFAULT '',
    actor_club_profile_id BIGINT NOT NULL,
    beneficiary_club_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    member_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_benefit_event_club UNIQUE (benefit_event_id, club_id),
    CONSTRAINT uk_benefit_event_source UNIQUE (benefit_event_id, benefit_issuance_id, membership_benefit_id, club_id),

    CONSTRAINT fk_benefit_event_benefit FOREIGN KEY (membership_benefit_id, club_id) REFERENCES membership_benefit (membership_benefit_id, club_id),
    CONSTRAINT fk_benefit_event_issuance FOREIGN KEY (benefit_issuance_id, membership_benefit_id, club_id) REFERENCES benefit_issuance (benefit_issuance_id, membership_benefit_id, club_id),

    CONSTRAINT fk_benefit_event_source FOREIGN KEY (source_event_id, benefit_issuance_id, membership_benefit_id, club_id)
        REFERENCES benefit_event (benefit_event_id, benefit_issuance_id, membership_benefit_id, club_id),
    CONSTRAINT fk_benefit_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_benefit_event_beneficiary FOREIGN KEY (beneficiary_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_benefit_event_version CHECK (row_version >= 0),

    CONSTRAINT ck_benefit_event_action CHECK (
        action_code IN (
            'CREATE',
            'UPDATE',
            'ISSUE',
            'REDEEM',
            'CANCEL_ISSUANCE',
            'REVERSE_REDEMPTION',
            'PAUSE_ISSUANCE',
            'RESUME_ISSUANCE',
            'EXPIRE_ISSUANCE',
            'EXPIRE_ISSUANCES',
            'CLOSE_BENEFIT'
        )
    ),
    CONSTRAINT ck_benefit_event_source CHECK (
        (
            action_code = 'REVERSE_REDEMPTION'
            AND source_event_id IS NOT NULL
            AND benefit_issuance_id IS NOT NULL
        )
        OR (
            action_code <> 'REVERSE_REDEMPTION'
            AND source_event_id IS NULL
        )
    ),
    INDEX idx_benefit_event_history (membership_benefit_id, benefit_event_id),
    INDEX idx_benefit_event_beneficiary (membership_benefit_id, beneficiary_club_profile_id, benefit_event_id),
    INDEX idx_benefit_event_redemption (benefit_issuance_id, action_code, benefit_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS benefit_operation (
    benefit_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    benefit_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_benefit_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_benefit_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_benefit_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_benefit_operation_event FOREIGN KEY (benefit_event_id, club_id) REFERENCES benefit_event (benefit_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
