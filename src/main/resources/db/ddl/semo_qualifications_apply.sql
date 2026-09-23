-- Additive ACTIVITY_QUALIFICATION schema. Reapplication never rewrites criteria, evidence or recognition history.
-- Rollback preserves these five tables and UUID outcomes; feature activation is controlled separately.
CREATE TABLE IF NOT EXISTS qualification_type (
    qualification_type_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    accepting_applications BOOLEAN NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    current_revision_number INT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_qualification_type_club UNIQUE (qualification_type_id, club_id),
    CONSTRAINT uk_qualification_type_title UNIQUE (club_id, title),

    CONSTRAINT fk_qualification_type_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT ck_qualification_type_version CHECK (
        row_version >= 0
        AND current_revision_number >= 1
    ),
    INDEX idx_qualification_type_feed (club_id, accepting_applications, qualification_type_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qualification_criterion (
    qualification_criterion_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    qualification_type_id BIGINT NOT NULL,
    revision_number INT NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    criteria_text VARCHAR(4000) NOT NULL,
    validity_days INT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_qualification_criterion_scope UNIQUE (qualification_criterion_id, qualification_type_id, club_id),
    CONSTRAINT uk_qualification_criterion_revision UNIQUE (qualification_type_id, revision_number),

    CONSTRAINT fk_qualification_criterion_type FOREIGN KEY (qualification_type_id, club_id) REFERENCES qualification_type (qualification_type_id, club_id),
    CONSTRAINT fk_qualification_criterion_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_qualification_criterion_revision CHECK (revision_number >= 1),
    CONSTRAINT ck_qualification_criterion_days CHECK (
        validity_days IS NULL
        OR validity_days BETWEEN 1 AND 3660
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qualification_claim (
    qualification_claim_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    qualification_type_id BIGINT NOT NULL,
    qualification_criterion_id BIGINT NOT NULL,
    claimant_club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    previous_claim_id BIGINT NULL,
    application_kind VARCHAR(30) NOT NULL,
    completed_on DATE NOT NULL,
    evidence_text VARCHAR(2000) NOT NULL,
    evidence_url VARCHAR(2000) NULL,
    status_code VARCHAR(30) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    submitted_at DATETIME(6) NULL,
    recognized_at DATETIME(6) NULL,
    valid_from DATE NULL,
    valid_until DATE NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_qualification_claim_scope UNIQUE (qualification_claim_id, qualification_type_id, club_id),
    CONSTRAINT uk_qualification_claim_owner UNIQUE (
        qualification_claim_id,
        qualification_type_id,
        club_id,
        claimant_club_profile_id
    ),
    CONSTRAINT fk_qualification_claim_type FOREIGN KEY (qualification_type_id, club_id) REFERENCES qualification_type (qualification_type_id, club_id),

    CONSTRAINT fk_qualification_claim_criterion FOREIGN KEY (qualification_criterion_id, qualification_type_id, club_id)
        REFERENCES qualification_criterion (qualification_criterion_id, qualification_type_id, club_id),
    CONSTRAINT fk_qualification_claim_profile FOREIGN KEY (claimant_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_qualification_claim_previous FOREIGN KEY (previous_claim_id, qualification_type_id, club_id, claimant_club_profile_id)
        REFERENCES qualification_claim (
        qualification_claim_id,
        qualification_type_id,
        club_id,
        claimant_club_profile_id
    ),
    CONSTRAINT ck_qualification_claim_version CHECK (row_version >= 0),

    CONSTRAINT ck_qualification_claim_status CHECK (
        status_code IN (
            'DRAFT',
            'SUBMITTED',
            'RETURNED',
            'APPROVED',
            'WITHDRAWN',
            'REVOKED',
            'SUPERSEDED'
        )
    ),
    CONSTRAINT ck_qualification_claim_kind CHECK (
        (
            application_kind = 'NEW'
            AND previous_claim_id IS NULL
        )
        OR (
            application_kind IN ('RENEWAL', 'REAPPLICATION')
            AND previous_claim_id IS NOT NULL
        )
    ),
    CONSTRAINT ck_qualification_claim_term CHECK (
        (
            status_code IN ('APPROVED', 'REVOKED', 'SUPERSEDED')
            AND recognized_at IS NOT NULL
            AND valid_from IS NOT NULL
            AND (
                valid_until IS NULL
                OR valid_until >= valid_from
            )
        )
        OR (
            status_code NOT IN ('APPROVED', 'REVOKED', 'SUPERSEDED')
            AND recognized_at IS NULL
            AND valid_from IS NULL
            AND valid_until IS NULL
        )
    ),
    CONSTRAINT ck_qualification_claim_submitted CHECK (
        status_code NOT IN ('SUBMITTED', 'RETURNED', 'APPROVED', 'REVOKED', 'SUPERSEDED')
        OR submitted_at IS NOT NULL
    ),
    INDEX idx_qualification_claim_owner (club_id, qualification_type_id, claimant_club_profile_id, status_code),
    INDEX idx_qualification_claim_queue (club_id, status_code, submitted_at, qualification_claim_id),
    INDEX idx_qualification_claim_expiry (club_id, claimant_club_profile_id, status_code, valid_until)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qualification_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    qualification_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    qualification_type_id BIGINT NOT NULL,
    qualification_claim_id BIGINT NULL,
    qualification_criterion_id BIGINT NOT NULL,
    criterion_revision_number INT NOT NULL,
    source_event_id BIGINT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    claimant_club_profile_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(30) NOT NULL,
    to_status_code VARCHAR(30) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    criteria_text VARCHAR(4000) NOT NULL,
    validity_days INT NULL,
    previous_claim_id BIGINT NULL,
    application_kind VARCHAR(30) NULL,
    completed_on DATE NULL,
    evidence_text VARCHAR(2000) NOT NULL,
    evidence_url VARCHAR(2000) NULL,
    recognized_at DATETIME(6) NULL,
    valid_from DATE NULL,
    valid_until DATE NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_qualification_event_club UNIQUE (qualification_event_id, club_id),
    CONSTRAINT uk_qualification_event_source UNIQUE (qualification_event_id, qualification_claim_id, qualification_type_id, club_id),

    CONSTRAINT fk_qualification_event_type FOREIGN KEY (qualification_type_id, club_id) REFERENCES qualification_type (qualification_type_id, club_id),
    CONSTRAINT fk_qualification_event_criterion FOREIGN KEY (qualification_criterion_id, qualification_type_id, club_id)
        REFERENCES qualification_criterion (qualification_criterion_id, qualification_type_id, club_id),

    CONSTRAINT fk_qualification_event_claim FOREIGN KEY (qualification_claim_id, qualification_type_id, club_id) REFERENCES qualification_claim (qualification_claim_id, qualification_type_id, club_id),
    CONSTRAINT fk_qualification_event_source FOREIGN KEY (source_event_id, qualification_claim_id, qualification_type_id, club_id)
        REFERENCES qualification_event (qualification_event_id, qualification_claim_id, qualification_type_id, club_id),

    CONSTRAINT fk_qualification_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_qualification_event_claimant FOREIGN KEY (claimant_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_qualification_event_previous FOREIGN KEY (previous_claim_id, qualification_type_id, club_id, claimant_club_profile_id)
        REFERENCES qualification_claim (
        qualification_claim_id,
        qualification_type_id,
        club_id,
        claimant_club_profile_id
    ),
    CONSTRAINT ck_qualification_event_version CHECK (
        row_version >= 0
        AND criterion_revision_number >= 1
    ),
    CONSTRAINT ck_qualification_event_days CHECK (
        validity_days IS NULL
        OR validity_days BETWEEN 1 AND 3660
    ),
    CONSTRAINT ck_qualification_event_action CHECK (
        action_code IN (
            'CREATE_TYPE',
            'UPDATE_TYPE',
            'CREATE_CLAIM',
            'UPDATE_CLAIM',
            'SUBMIT',
            'WITHDRAW',
            'APPROVE',
            'RETURN',
            'REVOKE',
            'SUPERSEDE'
        )
    ),
    CONSTRAINT ck_qualification_event_scope CHECK (
        (
            action_code IN ('CREATE_TYPE', 'UPDATE_TYPE')
            AND qualification_claim_id IS NULL
            AND claimant_club_profile_id IS NULL
            AND source_event_id IS NULL
        )
        OR (
            action_code NOT IN ('CREATE_TYPE', 'UPDATE_TYPE')
            AND qualification_claim_id IS NOT NULL
            AND claimant_club_profile_id IS NOT NULL
        )
    ),
    CONSTRAINT ck_qualification_event_source CHECK (
        (
            action_code IN ('APPROVE', 'RETURN', 'REVOKE', 'SUPERSEDE')
            AND source_event_id IS NOT NULL
        )
        OR (
            action_code NOT IN ('APPROVE', 'RETURN', 'REVOKE', 'SUPERSEDE')
            AND source_event_id IS NULL
        )
    ),
    INDEX idx_qualification_event_history (qualification_claim_id, action_code, qualification_event_id),
    INDEX idx_qualification_event_head (
        club_id,
        qualification_type_id,
        claimant_club_profile_id,
        action_code,
        qualification_event_id
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qualification_operation (
    qualification_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    qualification_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_qualification_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_qualification_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_qualification_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_qualification_operation_event FOREIGN KEY (qualification_event_id, club_id) REFERENCES qualification_event (qualification_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
