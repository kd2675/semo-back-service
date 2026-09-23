-- Independent member marketplace; no payment or finance records.
CREATE TABLE IF NOT EXISTS market_item (
    item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    seller_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    category_code VARCHAR(20) NOT NULL,
    trade_type VARCHAR(10) NOT NULL,
    price BIGINT NOT NULL,
    condition_label VARCHAR(200) NOT NULL,
    area_label VARCHAR(200) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    hidden TINYINT(1) NOT NULL,
    moderation_reason VARCHAR(1000) NOT NULL,
    reserved_application_id BIGINT NULL,
    content_version BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_market_item UNIQUE (club_id, request_key),
    CONSTRAINT fk_market_item_club_id FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_market_item_seller_profile_id FOREIGN KEY (seller_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_market_item_list (club_id, hidden, status_code, item_id),
    INDEX idx_market_item_seller (club_id, seller_profile_id, item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS market_item_version (
    version_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    item_id BIGINT NOT NULL,
    content_version BIGINT NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    category_code VARCHAR(20) NOT NULL,
    trade_type VARCHAR(10) NOT NULL,
    price BIGINT NOT NULL,
    condition_label VARCHAR(200) NOT NULL,
    area_label VARCHAR(200) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_market_item_version UNIQUE (item_id, content_version),
    CONSTRAINT fk_market_item_version_item_id FOREIGN KEY (item_id) REFERENCES market_item (item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS market_application (
    application_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    applicant_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    contact_hint VARCHAR(200) NOT NULL,
    status_code VARCHAR(24) NOT NULL,
    accepted_version BIGINT NOT NULL,
    reservation_note VARCHAR(1000) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_market_application UNIQUE (item_id, applicant_profile_id),
    CONSTRAINT fk_market_application_club_id FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_market_application_item_id FOREIGN KEY (item_id) REFERENCES market_item (item_id),
    CONSTRAINT fk_market_application_applicant_profile_id FOREIGN KEY (applicant_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_market_application_mine (club_id, applicant_profile_id, status_code, application_id),
    INDEX idx_market_application_queue (item_id, status_code, application_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS market_audit (
    audit_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    item_id BIGINT NOT NULL,
    application_id BIGINT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    action_code VARCHAR(32) NOT NULL,
    detail VARCHAR(1500) NOT NULL,
    content_version BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_market_audit_item_id FOREIGN KEY (item_id) REFERENCES market_item (item_id),
    CONSTRAINT fk_market_audit_application_id FOREIGN KEY (application_id) REFERENCES market_application (application_id),

    INDEX idx_market_audit_history (item_id, application_id, audit_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS market_report (
    report_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    reporter_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    category_code VARCHAR(20) NOT NULL,
    reason VARCHAR(1500) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    resolution VARCHAR(1500) NOT NULL,
    reviewer_name VARCHAR(100) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_market_report UNIQUE (club_id, reporter_profile_id, request_key),
    CONSTRAINT fk_market_report_item_id FOREIGN KEY (item_id) REFERENCES market_item (item_id),

    CONSTRAINT fk_market_report_club_id FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_market_report_reporter_profile_id FOREIGN KEY (reporter_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_market_report_queue (club_id, status_code, report_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS market_policy (
    club_id BIGINT PRIMARY KEY,
    rules_text VARCHAR(3000) NOT NULL,
    posting_enabled TINYINT(1) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_market_policy_club_id FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
