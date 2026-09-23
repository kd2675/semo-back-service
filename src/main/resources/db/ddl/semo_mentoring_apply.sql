-- Additive MENTORING schema. Keep all five tables when rolling back application code.
-- Apply only to the intended SEMO schema; activation, grants, reserved pairs and historical records are preserved.
CREATE TABLE IF NOT EXISTS mentoring_program (
    mentoring_program_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    pair_capacity INT NOT NULL,
    mentor_capacity INT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_mentoring_program_club UNIQUE (mentoring_program_id, club_id),
    CONSTRAINT fk_mentoring_program_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT ck_mentoring_program_capacity CHECK (
        pair_capacity BETWEEN 1 AND 100
        AND mentor_capacity BETWEEN 1 AND 10
        AND mentor_capacity <= pair_capacity
    ),
    CONSTRAINT ck_mentoring_program_version CHECK (row_version >= 0),

    CONSTRAINT ck_mentoring_program_status CHECK (status_code IN ('OPEN', 'CLOSED')),

    INDEX idx_mentoring_program_feed (club_id, status_code, mentoring_program_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS mentoring_enrollment (
    mentoring_enrollment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    mentoring_program_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    role_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_mentoring_enrollment_scope UNIQUE (mentoring_enrollment_id, mentoring_program_id, club_id),
    CONSTRAINT fk_mentoring_enrollment_program FOREIGN KEY (mentoring_program_id, club_id) REFERENCES mentoring_program (mentoring_program_id, club_id),

    CONSTRAINT fk_mentoring_enrollment_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_mentoring_enrollment_role CHECK (role_code IN ('MENTOR', 'MENTEE')),

    CONSTRAINT ck_mentoring_enrollment_status CHECK (status_code IN ('ENROLLED', 'WITHDRAWN')),

    INDEX idx_mentoring_enrollment_person (club_id, club_profile_id, status_code, mentoring_program_id),
    INDEX idx_mentoring_enrollment_candidates (mentoring_program_id, status_code, role_code, mentoring_enrollment_id),
    INDEX idx_mentoring_enrollment_history (mentoring_program_id, club_profile_id, mentoring_enrollment_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS mentoring_match (
    mentoring_match_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    mentoring_program_id BIGINT NOT NULL,
    mentor_enrollment_id BIGINT NOT NULL,
    mentee_enrollment_id BIGINT NOT NULL,
    mentor_club_profile_id BIGINT NOT NULL,
    mentee_club_profile_id BIGINT NOT NULL,
    mentor_name VARCHAR(100) NOT NULL,
    mentee_name VARCHAR(100) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    mentor_accepted BOOLEAN NOT NULL DEFAULT FALSE,
    mentee_accepted BOOLEAN NOT NULL DEFAULT FALSE,
    response_due_date DATE NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_mentoring_match_scope UNIQUE (mentoring_match_id, mentoring_program_id, club_id),
    CONSTRAINT fk_mentoring_match_program FOREIGN KEY (mentoring_program_id, club_id) REFERENCES mentoring_program (mentoring_program_id, club_id),

    CONSTRAINT fk_mentoring_match_mentor FOREIGN KEY (mentor_enrollment_id, mentoring_program_id, club_id) REFERENCES mentoring_enrollment (mentoring_enrollment_id, mentoring_program_id, club_id),
    CONSTRAINT fk_mentoring_match_mentee FOREIGN KEY (mentee_enrollment_id, mentoring_program_id, club_id) REFERENCES mentoring_enrollment (mentoring_enrollment_id, mentoring_program_id, club_id),

    CONSTRAINT fk_mentoring_match_mentor_profile FOREIGN KEY (mentor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_mentoring_match_mentee_profile FOREIGN KEY (mentee_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_mentoring_match_parties CHECK (
        mentor_enrollment_id <> mentee_enrollment_id
        AND mentor_club_profile_id <> mentee_club_profile_id
    ),
    CONSTRAINT ck_mentoring_match_status CHECK (
        status_code IN ('PROPOSED', 'ACTIVE', 'DECLINED', 'CANCELLED', 'EXPIRED', 'ENDED')
    ),
    CONSTRAINT ck_mentoring_match_acceptance CHECK (
        (
            status_code IN ('ACTIVE', 'ENDED')
            AND mentor_accepted = TRUE
            AND mentee_accepted = TRUE
        )
        OR (
            status_code NOT IN ('ACTIVE', 'ENDED')
            AND (
                mentor_accepted = FALSE
                OR mentee_accepted = FALSE
            )
        )
    ),
    INDEX idx_mentoring_match_queue (club_id, status_code, response_due_date, mentoring_program_id),
    INDEX idx_mentoring_match_program (mentoring_program_id, status_code, mentoring_match_id),
    INDEX idx_mentoring_match_mentor (mentor_enrollment_id, status_code),
    INDEX idx_mentoring_match_mentee (mentee_enrollment_id, status_code),
    INDEX idx_mentoring_match_mentor_history (mentoring_program_id, mentor_club_profile_id, mentoring_match_id),
    INDEX idx_mentoring_match_mentee_history (mentoring_program_id, mentee_club_profile_id, mentoring_match_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS mentoring_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    mentoring_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    mentoring_program_id BIGINT NOT NULL,
    mentoring_enrollment_id BIGINT NULL,
    mentoring_match_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(20) NOT NULL,
    to_status_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    enrollment_club_profile_id BIGINT NULL,
    mentor_club_profile_id BIGINT NULL,
    mentee_club_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    mentor_name VARCHAR(100) NOT NULL DEFAULT '',
    mentee_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_mentoring_event_club UNIQUE (mentoring_event_id, club_id),
    CONSTRAINT fk_mentoring_event_program FOREIGN KEY (mentoring_program_id, club_id) REFERENCES mentoring_program (mentoring_program_id, club_id),

    CONSTRAINT fk_mentoring_event_enrollment FOREIGN KEY (mentoring_enrollment_id, mentoring_program_id, club_id) REFERENCES mentoring_enrollment (mentoring_enrollment_id, mentoring_program_id, club_id),
    CONSTRAINT fk_mentoring_event_match FOREIGN KEY (mentoring_match_id, mentoring_program_id, club_id) REFERENCES mentoring_match (mentoring_match_id, mentoring_program_id, club_id),

    CONSTRAINT fk_mentoring_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_mentoring_event_enrolled FOREIGN KEY (enrollment_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_mentoring_event_mentor FOREIGN KEY (mentor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_mentoring_event_mentee FOREIGN KEY (mentee_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_mentoring_event_version CHECK (row_version >= 0),
    CONSTRAINT ck_mentoring_event_action CHECK (
        action_code IN (
            'CREATE',
            'UPDATE',
            'ENROLL_MENTOR',
            'ENROLL_MENTEE',
            'WITHDRAW',
            'PROPOSE_MATCH',
            'ACCEPT_MATCH',
            'DECLINE_MATCH',
            'CANCEL_MATCH',
            'EXPIRE_MATCH',
            'END_MATCH',
            'CLOSE_PROGRAM'
        )
    ),
    INDEX idx_mentoring_event_history (mentoring_program_id, mentoring_event_id),
    INDEX idx_mentoring_event_enrolled (mentoring_program_id, enrollment_club_profile_id, mentoring_event_id),
    INDEX idx_mentoring_event_mentor (mentoring_program_id, mentor_club_profile_id, mentoring_event_id),
    INDEX idx_mentoring_event_mentee (mentoring_program_id, mentee_club_profile_id, mentoring_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS mentoring_operation (
    mentoring_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    mentoring_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_mentoring_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_mentoring_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_mentoring_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_mentoring_operation_event FOREIGN KEY (mentoring_event_id, club_id) REFERENCES mentoring_event (mentoring_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
