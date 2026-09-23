-- Additive guest participation records. Existing membership is unchanged.
CREATE TABLE IF NOT EXISTS guest_setting (
    club_id BIGINT PRIMARY KEY,
    max_visits INT NOT NULL,
    member_invites BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS guest_session (
    session_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    deadline_at DATETIME(6) NOT NULL,
    capacity INT NOT NULL,
    location_summary VARCHAR(200) NOT NULL,
    meeting_guide VARCHAR(2000) NOT NULL,
    preparation VARCHAR(2000) NOT NULL,
    fee_guide VARCHAR(1000) NOT NULL,
    public_recruitment BOOLEAN NOT NULL,
    status_code VARCHAR(24) NOT NULL,
    revision BIGINT NOT NULL,
    next_waitlist_order BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_guest_session_request (club_id, request_key),
    INDEX ix_guest_session_dates (club_id, status_code, starts_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS guest_application (
    application_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    session_id BIGINT NULL,
    event_id BIGINT NULL,
    event_title VARCHAR(200) NULL,
    request_key VARCHAR(36) NULL,
    starts_at DATETIME(6) NULL,
    ends_at DATETIME(6) NULL,
    meeting_guide VARCHAR(2000) NULL,
    profile_id BIGINT NULL,
    guest_contact VARCHAR(100) NULL,
    display_name VARCHAR(100) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    status_code VARCHAR(24) NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    inviter_profile_id BIGINT NULL,
    submitted_by_profile_id BIGINT NULL,
    submitted_by_name VARCHAR(100) NULL,
    review_reason VARCHAR(1000) NOT NULL,
    waitlist_order BIGINT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_guest_request_key (club_id, request_key),
    UNIQUE KEY uk_guest_application_person (session_id, profile_id),
    INDEX ix_guest_application_owner (profile_id, application_id),
    INDEX ix_guest_application_queue (club_id, session_id, status_code, waitlist_order),

    CONSTRAINT fk_guest_application_session FOREIGN KEY (session_id) REFERENCES guest_session (session_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS guest_invite (
    invite_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    session_id BIGINT NOT NULL,
    inviter_profile_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    claimed_profile_id BIGINT NULL,
    revoked BOOLEAN NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_guest_invite_token (token_hash),
    INDEX ix_guest_invite_member (club_id, inviter_profile_id, session_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS guest_audit (
    audit_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    session_id BIGINT NULL,
    application_id BIGINT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    action_code VARCHAR(40) NOT NULL,
    detail VARCHAR(3000) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX ix_guest_audit_session (club_id, session_id, audit_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
