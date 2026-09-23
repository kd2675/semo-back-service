-- Shared exchange with independently confirmed participating clubs.
CREATE TABLE IF NOT EXISTS club_exchange (
    exchange_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    location_label VARCHAR(200) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    cancel_reason VARCHAR(1000) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_club_exchange_request (club_id, request_key),
    INDEX ix_club_exchange_discovery (status_code, starts_at, exchange_id),
    INDEX ix_club_exchange_host (club_id, exchange_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS exchange_participation (
    participation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    exchange_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    direction VARCHAR(20) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    reply VARCHAR(1000) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_exchange_participation_club (exchange_id, club_id),
    INDEX ix_exchange_participation_club (club_id, status_code, exchange_id),

    CONSTRAINT fk_exchange_participation_event FOREIGN KEY (exchange_id) REFERENCES club_exchange (exchange_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS exchange_audit (
    audit_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    exchange_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    participation_id BIGINT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    action_code VARCHAR(30) NOT NULL,
    detail VARCHAR(1000) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX ix_exchange_audit_event (exchange_id, audit_id),

    CONSTRAINT fk_exchange_audit_event FOREIGN KEY (exchange_id) REFERENCES club_exchange (exchange_id),
    CONSTRAINT fk_exchange_audit_participation FOREIGN KEY (participation_id) REFERENCES exchange_participation (participation_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
