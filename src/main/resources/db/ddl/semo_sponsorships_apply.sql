-- Additive SPONSORSHIP schema. Keep all four tables when rolling back application code.
-- Apply only to the intended SEMO schema; activation, grants, renewal links and immutable proof/resolution records are preserved.
CREATE TABLE IF NOT EXISTS sponsorship_agreement (
    sponsorship_agreement_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    partner_name VARCHAR(100) NOT NULL,
    title VARCHAR(120) NOT NULL,
    public_summary VARCHAR(2000) NOT NULL,
    terms VARCHAR(2000) NOT NULL,
    starts_on DATE NOT NULL,
    ends_on DATE NOT NULL,
    scope_code VARCHAR(30) NOT NULL,
    exclusive_flag BOOLEAN NOT NULL DEFAULT FALSE,
    status_code VARCHAR(20) NOT NULL,
    previous_agreement_id BIGINT NULL,
    terminated_on DATE NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_sponsorship_agreement_club UNIQUE (sponsorship_agreement_id, club_id),
    CONSTRAINT fk_sponsorship_agreement_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_sponsorship_agreement_previous FOREIGN KEY (previous_agreement_id, club_id) REFERENCES sponsorship_agreement (sponsorship_agreement_id, club_id),
    CONSTRAINT ck_sponsorship_agreement_version CHECK (row_version >= 0),

    CONSTRAINT ck_sponsorship_agreement_dates CHECK (ends_on >= starts_on),
    CONSTRAINT ck_sponsorship_agreement_scope CHECK (
        scope_code IN (
            'EQUIPMENT',
            'APPAREL',
            'FOOD_BEVERAGE',
            'VENUE',
            'TRAINING',
            'MEDIA',
            'TRANSPORT',
            'OTHER'
        )
    ),
    CONSTRAINT ck_sponsorship_agreement_status CHECK (status_code IN ('DRAFT', 'ACTIVE', 'CLOSED', 'CANCELLED', 'TERMINATED')),

    CONSTRAINT ck_sponsorship_agreement_termination CHECK (
        (
            status_code = 'TERMINATED'
            AND terminated_on IS NOT NULL
        )
        OR (
            status_code <> 'TERMINATED'
            AND terminated_on IS NULL
        )
    ),
    INDEX idx_sponsorship_agreement_feed (club_id, status_code, sponsorship_agreement_id),
    INDEX idx_sponsorship_agreement_exclusive (club_id, status_code, scope_code, starts_on, ends_on)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sponsorship_obligation (
    sponsorship_obligation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    sponsorship_agreement_id BIGINT NOT NULL,
    party_code VARCHAR(20) NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    due_on DATE NOT NULL,
    assignee_profile_id BIGINT NOT NULL,
    assignee_name VARCHAR(100) NOT NULL DEFAULT '',
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_sponsorship_obligation_scope UNIQUE (sponsorship_obligation_id, sponsorship_agreement_id, club_id),
    CONSTRAINT fk_sponsorship_obligation_agreement FOREIGN KEY (sponsorship_agreement_id, club_id) REFERENCES sponsorship_agreement (sponsorship_agreement_id, club_id),

    CONSTRAINT fk_sponsorship_obligation_assignee FOREIGN KEY (assignee_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_sponsorship_obligation_party CHECK (party_code IN ('CLUB', 'PARTNER')),

    CONSTRAINT ck_sponsorship_obligation_status CHECK (
        status_code IN ('OPEN', 'SUBMITTED', 'RETURNED', 'VERIFIED', 'UNFULFILLED', 'CANCELLED')
    ),
    INDEX idx_sponsorship_obligation_queue (club_id, status_code, due_on, sponsorship_agreement_id),
    INDEX idx_sponsorship_obligation_assignee (club_id, assignee_profile_id, status_code, due_on),
    INDEX idx_sponsorship_obligation_history (sponsorship_agreement_id, assignee_profile_id, sponsorship_obligation_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sponsorship_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    sponsorship_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    sponsorship_agreement_id BIGINT NOT NULL,
    sponsorship_obligation_id BIGINT NULL,
    source_event_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(20) NOT NULL,
    to_status_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL DEFAULT '',
    evidence_text VARCHAR(2000) NULL,
    evidence_url VARCHAR(2000) NULL,
    actor_club_profile_id BIGINT NOT NULL,
    assignee_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    assignee_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_sponsorship_event_club UNIQUE (sponsorship_event_id, club_id),
    CONSTRAINT uk_sponsorship_event_source UNIQUE (
        sponsorship_event_id,
        sponsorship_obligation_id,
        sponsorship_agreement_id,
        club_id
    ),
    CONSTRAINT fk_sponsorship_event_agreement FOREIGN KEY (sponsorship_agreement_id, club_id) REFERENCES sponsorship_agreement (sponsorship_agreement_id, club_id),

    CONSTRAINT fk_sponsorship_event_obligation FOREIGN KEY (sponsorship_obligation_id, sponsorship_agreement_id, club_id)
        REFERENCES sponsorship_obligation (sponsorship_obligation_id, sponsorship_agreement_id, club_id),
    CONSTRAINT fk_sponsorship_event_source FOREIGN KEY (source_event_id, sponsorship_obligation_id, sponsorship_agreement_id, club_id)
        REFERENCES sponsorship_event (
        sponsorship_event_id,
        sponsorship_obligation_id,
        sponsorship_agreement_id,
        club_id
    ),
    CONSTRAINT fk_sponsorship_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_sponsorship_event_assignee FOREIGN KEY (assignee_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_sponsorship_event_version CHECK (row_version >= 0),

    CONSTRAINT ck_sponsorship_event_action CHECK (
        action_code IN (
            'CREATE',
            'UPDATE',
            'ADD_OBLIGATION',
            'UPDATE_OBLIGATION',
            'ACTIVATE',
            'CANCEL_AGREEMENT',
            'TERMINATE_AGREEMENT',
            'CLOSE_AGREEMENT',
            'REMOVE_OBLIGATION',
            'CANCEL_OBLIGATION',
            'SUBMIT_PROOF',
            'VERIFY_PROOF',
            'RETURN_PROOF',
            'MARK_UNFULFILLED',
            'REOPEN_OBLIGATION',
            'REASSIGN'
        )
    ),
    CONSTRAINT ck_sponsorship_event_source CHECK (
        (
            action_code IN ('VERIFY_PROOF', 'RETURN_PROOF', 'REOPEN_OBLIGATION')
            AND source_event_id IS NOT NULL
            AND sponsorship_obligation_id IS NOT NULL
        )
        OR (
            action_code NOT IN ('VERIFY_PROOF', 'RETURN_PROOF', 'REOPEN_OBLIGATION')
            AND source_event_id IS NULL
        )
    ),
    CONSTRAINT ck_sponsorship_event_proof CHECK (
        (
            action_code = 'SUBMIT_PROOF'
            AND evidence_text IS NOT NULL
            AND sponsorship_obligation_id IS NOT NULL
        )
        OR (
            action_code <> 'SUBMIT_PROOF'
            AND evidence_text IS NULL
            AND evidence_url IS NULL
        )
    ),
    INDEX idx_sponsorship_event_history (sponsorship_agreement_id, sponsorship_event_id),
    INDEX idx_sponsorship_event_obligation (sponsorship_obligation_id, action_code, sponsorship_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sponsorship_operation (
    sponsorship_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    sponsorship_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_sponsorship_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_sponsorship_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_sponsorship_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_sponsorship_operation_event FOREIGN KEY (sponsorship_event_id, club_id) REFERENCES sponsorship_event (sponsorship_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
