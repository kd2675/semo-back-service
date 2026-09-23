-- Independent random wheel. Additive schema; no existing records or activations changed.
CREATE TABLE IF NOT EXISTS wheel_record (
    wheel_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    candidates_json TEXT NOT NULL,
    status_code VARCHAR(12) NOT NULL,
    revision BIGINT NOT NULL,
    spin_count BIGINT NOT NULL,
    created_by_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_wheel_record_request UNIQUE (club_id, request_key),
    CONSTRAINT fk_wheel_record_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_wheel_record_author FOREIGN KEY (created_by_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_wheel_status CHECK (status_code IN ('ACTIVE', 'ARCHIVED')),

    CONSTRAINT ck_wheel_counts CHECK (
        revision >= 0
        AND spin_count >= 0
    ),
    INDEX idx_wheel_record_list (club_id, status_code, wheel_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS wheel_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    wheel_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(12) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    title VARCHAR(100) NOT NULL,
    candidates_json TEXT NOT NULL,
    wheel_revision BIGINT NOT NULL,
    spin_number BIGINT NULL,
    selected_index INT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_wheel_event_request UNIQUE (wheel_id, request_key),
    CONSTRAINT uk_wheel_event_number UNIQUE (wheel_id, spin_number),

    CONSTRAINT fk_wheel_event_record FOREIGN KEY (wheel_id) REFERENCES wheel_record (wheel_id),
    CONSTRAINT fk_wheel_event_actor FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_wheel_event_type CHECK (event_type IN ('CREATE', 'EDIT', 'ARCHIVE', 'RESTORE', 'SPIN')),
    CONSTRAINT ck_wheel_event_result CHECK (
        (
            event_type = 'SPIN'
            AND spin_number IS NOT NULL
            AND spin_number > 0
            AND selected_index IS NOT NULL
            AND selected_index BETWEEN 0 AND 29
        )
        OR (
            event_type <> 'SPIN'
            AND spin_number IS NULL
            AND selected_index IS NULL
        )
    ),
    INDEX idx_wheel_event_history (wheel_id, event_type, event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
