-- Additive SHIFT_DUTY schema. Keep all five tables when rolling back the application.
-- Run only in the intended SEMO schema; existing activation, permissions and historical rows are preserved.
CREATE TABLE IF NOT EXISTS duty_shift (
    duty_shift_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    location VARCHAR(200) NOT NULL DEFAULT '',
    instructions VARCHAR(1000) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    capacity INT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_duty_shift_club UNIQUE (duty_shift_id, club_id),
    CONSTRAINT fk_duty_shift_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT ck_duty_shift_capacity CHECK (capacity BETWEEN 1 AND 50),
    CONSTRAINT ck_duty_shift_version CHECK (row_version >= 0),

    CONSTRAINT ck_duty_shift_time CHECK (ends_at > starts_at),
    CONSTRAINT ck_duty_shift_status CHECK (status_code IN ('OPEN', 'COMPLETED', 'CANCELLED')),

    INDEX idx_duty_shift_queue (club_id, status_code, starts_at, ends_at, duty_shift_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS duty_assignment (
    duty_assignment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    duty_shift_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_duty_assignment_scope UNIQUE (duty_assignment_id, duty_shift_id, club_id),
    CONSTRAINT fk_duty_assignment_shift FOREIGN KEY (duty_shift_id, club_id) REFERENCES duty_shift (duty_shift_id, club_id),

    CONSTRAINT fk_duty_assignment_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_duty_assignment_status CHECK (status_code IN ('ACTIVE', 'RELEASED', 'COMPLETED')),

    INDEX idx_duty_assignment_roster (duty_shift_id, status_code, club_profile_id),
    INDEX idx_duty_assignment_person (club_id, club_profile_id, status_code, duty_shift_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS duty_request (
    duty_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    duty_shift_id BIGINT NOT NULL,
    kind VARCHAR(20) NOT NULL,
    status_code VARCHAR(30) NOT NULL,
    from_assignment_id BIGINT NULL,
    requester_club_profile_id BIGINT NOT NULL,
    requester_name VARCHAR(100) NOT NULL,
    candidate_club_profile_id BIGINT NULL,
    candidate_name VARCHAR(100) NOT NULL DEFAULT '',
    note VARCHAR(1000) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_duty_request_scope UNIQUE (duty_request_id, duty_shift_id, club_id),
    CONSTRAINT fk_duty_request_shift FOREIGN KEY (duty_shift_id, club_id) REFERENCES duty_shift (duty_shift_id, club_id),

    CONSTRAINT fk_duty_request_assignment FOREIGN KEY (from_assignment_id, duty_shift_id, club_id) REFERENCES duty_assignment (duty_assignment_id, duty_shift_id, club_id),
    CONSTRAINT fk_duty_request_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_duty_request_candidate FOREIGN KEY (candidate_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_duty_request_kind CHECK (
        (
            kind = 'JOIN'
            AND from_assignment_id IS NULL
            AND candidate_club_profile_id IS NOT NULL
            AND candidate_club_profile_id = requester_club_profile_id
        )
        OR (
            kind = 'REPLACEMENT'
            AND from_assignment_id IS NOT NULL
            AND (
                candidate_club_profile_id IS NULL
                OR candidate_club_profile_id <> requester_club_profile_id
            )
        )
    ),
    CONSTRAINT ck_duty_request_status CHECK (status_code IN ('OPEN', 'REVIEW_PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),

    CONSTRAINT ck_duty_request_candidate CHECK (
        (
            status_code <> 'OPEN'
            OR (
                kind = 'REPLACEMENT'
                AND candidate_club_profile_id IS NULL
            )
        )
        AND (
            status_code NOT IN ('REVIEW_PENDING', 'APPROVED', 'REJECTED')
            OR candidate_club_profile_id IS NOT NULL
        )
    ),
    INDEX idx_duty_request_queue (club_id, status_code, candidate_club_profile_id, duty_shift_id),
    INDEX idx_duty_request_shift (duty_shift_id, status_code, duty_request_id),
    INDEX idx_duty_request_candidate (duty_shift_id, candidate_club_profile_id, status_code),
    INDEX idx_duty_request_requester (duty_shift_id, requester_club_profile_id, duty_request_id),
    INDEX idx_duty_request_replacement (from_assignment_id, status_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS duty_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    duty_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    duty_shift_id BIGINT NOT NULL,
    duty_request_id BIGINT NULL,
    duty_assignment_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(30) NOT NULL,
    to_status_code VARCHAR(30) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    requester_club_profile_id BIGINT NULL,
    candidate_club_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    subject_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_duty_event_club UNIQUE (duty_event_id, club_id),
    CONSTRAINT fk_duty_event_shift FOREIGN KEY (duty_shift_id, club_id) REFERENCES duty_shift (duty_shift_id, club_id),

    CONSTRAINT fk_duty_event_request FOREIGN KEY (duty_request_id, duty_shift_id, club_id) REFERENCES duty_request (duty_request_id, duty_shift_id, club_id),
    CONSTRAINT fk_duty_event_assignment FOREIGN KEY (duty_assignment_id, duty_shift_id, club_id) REFERENCES duty_assignment (duty_assignment_id, duty_shift_id, club_id),

    CONSTRAINT fk_duty_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_duty_event_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_duty_event_candidate FOREIGN KEY (candidate_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_duty_event_version CHECK (row_version >= 0),

    CONSTRAINT ck_duty_event_action CHECK (
        action_code IN (
            'CREATE',
            'UPDATE',
            'APPLY',
            'REQUEST_REPLACEMENT',
            'OFFER_REPLACEMENT',
            'WITHDRAW_OFFER',
            'APPROVE',
            'REJECT',
            'CANCEL_REQUEST',
            'UNASSIGN',
            'COMPLETE_SHIFT',
            'CANCEL_SHIFT',
            'COMPLETE_ASSIGNMENT',
            'RELEASE_ASSIGNMENT'
        )
    ),
    INDEX idx_duty_event_history (duty_shift_id, duty_event_id),
    INDEX idx_duty_event_actor (duty_shift_id, actor_club_profile_id, duty_event_id),
    INDEX idx_duty_event_requester (duty_shift_id, requester_club_profile_id, duty_event_id),
    INDEX idx_duty_event_candidate (duty_shift_id, candidate_club_profile_id, duty_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS duty_operation (
    duty_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    duty_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_duty_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_duty_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_duty_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_duty_operation_event FOREIGN KEY (duty_event_id, club_id) REFERENCES duty_event (duty_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
