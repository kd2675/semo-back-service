-- Additive club bylaws schema. Run in the intended SEMO schema; existing data is preserved.
CREATE TABLE IF NOT EXISTS club_rule (
    rule_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    draft_title VARCHAR(200) NOT NULL,
    draft_content LONGTEXT NOT NULL,
    draft_reason VARCHAR(1000) NOT NULL,
    draft_effective_date DATE NOT NULL,
    draft_acknowledgement_required BOOLEAN NOT NULL,
    draft_pending BOOLEAN NOT NULL,
    last_version INT NOT NULL DEFAULT 0,
    archived_at DATETIME(6) NULL,
    archive_reason VARCHAR(1000) NULL,
    updated_by_club_profile_id BIGINT NOT NULL,
    action_at DATETIME(6) NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_club_rule_request UNIQUE (club_id, request_key),
    CONSTRAINT uk_club_rule_scope UNIQUE (rule_id, club_id),

    CONSTRAINT fk_club_rule_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_club_rule_actor FOREIGN KEY (updated_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_club_rule_list (club_id, archived_at, rule_id),

    CONSTRAINT ck_club_rule_version CHECK (
        last_version >= 0
        AND revision >= 0
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS club_rule_version (
    rule_version_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    rule_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    version_number INT NOT NULL,
    title VARCHAR(200) NOT NULL,
    content LONGTEXT NOT NULL,
    change_reason VARCHAR(1000) NOT NULL,
    effective_date DATE NOT NULL,
    acknowledgement_required BOOLEAN NOT NULL,
    published_by_club_profile_id BIGINT NOT NULL,
    publisher_name VARCHAR(100) NOT NULL,
    cancelled_at DATETIME(6) NULL,
    cancel_reason VARCHAR(1000) NULL,
    cancelled_by_club_profile_id BIGINT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_club_rule_version UNIQUE (rule_id, version_number),
    CONSTRAINT uk_club_rule_version_scope UNIQUE (rule_version_id, club_id),

    CONSTRAINT fk_club_rule_version_rule FOREIGN KEY (rule_id, club_id) REFERENCES club_rule (rule_id, club_id),
    CONSTRAINT fk_club_rule_version_actor FOREIGN KEY (published_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_club_rule_cancel_actor FOREIGN KEY (cancelled_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_club_rule_version_date (club_id, effective_date, rule_id),

    CONSTRAINT ck_club_rule_version_number CHECK (version_number > 0),
    CONSTRAINT ck_club_rule_cancel CHECK (
        (
            cancelled_at IS NULL
            AND cancel_reason IS NULL
            AND cancelled_by_club_profile_id IS NULL
        )
        OR (
            cancelled_at IS NOT NULL
            AND cancel_reason IS NOT NULL
            AND cancelled_by_club_profile_id IS NOT NULL
        )
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS club_rule_acknowledgement (
    acknowledgement_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    rule_version_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    acknowledged_at DATETIME(6) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_club_rule_ack UNIQUE (rule_version_id, club_profile_id),
    CONSTRAINT fk_club_rule_ack_version FOREIGN KEY (rule_version_id, club_id) REFERENCES club_rule_version (rule_version_id, club_id),

    CONSTRAINT fk_club_rule_ack_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_club_rule_ack_member (club_id, club_profile_id, rule_version_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
