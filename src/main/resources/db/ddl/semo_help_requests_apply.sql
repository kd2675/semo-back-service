-- Additive only. Apply in the intended SEMO schema; preserves existing data and activations.
CREATE TABLE IF NOT EXISTS help_request (
    help_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    author_profile_id BIGINT NOT NULL,
    author_name VARCHAR(100) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body VARCHAR(5000) NOT NULL,
    location VARCHAR(200) NOT NULL,
    help_date DATE NULL,
    status_code VARCHAR(30) NOT NULL,
    selected_offer_id BIGINT NULL,
    offers_started BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_help_request_create UNIQUE (club_id, author_profile_id, request_key),
    CONSTRAINT fk_help_request_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_help_request_author FOREIGN KEY (author_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_help_request_status CHECK (
        status_code IN (
            'OPEN',
            'MATCHED',
            'IN_PROGRESS',
            'COMPLETION_REQUESTED',
            'COMPLETED',
            'CANCELLED'
        )
    ),
    CONSTRAINT ck_help_request_selection CHECK (
        (
            status_code = 'OPEN'
            AND selected_offer_id IS NULL
        )
        OR status_code = 'CANCELLED'
        OR (
            status_code IN ('MATCHED', 'IN_PROGRESS', 'COMPLETION_REQUESTED', 'COMPLETED')
            AND selected_offer_id IS NOT NULL
        )
    ),
    INDEX idx_help_request_list (club_id, status_code, help_request_id),
    INDEX idx_help_request_date (club_id, help_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS help_offer (
    offer_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    help_request_id BIGINT NOT NULL,
    author_profile_id BIGINT NOT NULL,
    author_name VARCHAR(100) NOT NULL,
    body VARCHAR(2000) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_help_offer_member UNIQUE (help_request_id, author_profile_id),
    CONSTRAINT fk_help_offer_request FOREIGN KEY (help_request_id) REFERENCES help_request (help_request_id),

    CONSTRAINT fk_help_offer_author FOREIGN KEY (author_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_help_offer_status CHECK (status_code IN ('APPLIED', 'SELECTED', 'WITHDRAWN')),

    INDEX idx_help_offer_list (help_request_id, offer_id),
    INDEX idx_help_offer_member (author_profile_id, status_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS help_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    help_request_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    offer_id BIGINT NULL,
    note VARCHAR(2000) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_help_event_request UNIQUE (help_request_id, request_key),
    CONSTRAINT fk_help_event_request FOREIGN KEY (help_request_id) REFERENCES help_request (help_request_id),

    CONSTRAINT fk_help_event_actor FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_help_event_offer FOREIGN KEY (offer_id) REFERENCES help_offer (offer_id),

    INDEX idx_help_event_list (help_request_id, event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
