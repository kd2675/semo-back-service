-- Additive course schema. Preserve existing club data.
CREATE TABLE IF NOT EXISTS course_cohort (
    cohort_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(160) NOT NULL,
    cohort_label VARCHAR(80) NOT NULL,
    description TEXT NOT NULL,
    status_code VARCHAR(24) NOT NULL,
    capacity INT NOT NULL,
    tuition_amount DECIMAL(15, 2) NOT NULL DEFAULT 0,
    tuition_instructions VARCHAR(2000) NOT NULL DEFAULT '',
    attendance_percent INT NOT NULL DEFAULT 0, -- 기존 필수 컬럼 호환용, 수료 판단에 사용하지 않음
    recruitment_open BOOLEAN NOT NULL DEFAULT FALSE,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_course_cohort_scope UNIQUE (cohort_id, club_id),
    CONSTRAINT fk_course_cohort_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    INDEX idx_course_cohort_list (club_id, status_code, cohort_id),

    CONSTRAINT ck_course_cohort_limits CHECK (
        capacity BETWEEN 1 AND 200
        AND attendance_percent BETWEEN 0 AND 100
        AND tuition_amount >= 0
        AND revision >= 0
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS course_instructor (
    instructor_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    cohort_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    introduction VARCHAR(1000) NOT NULL,
    public_contact_text VARCHAR(200) NOT NULL DEFAULT '',
    contact_text VARCHAR(200) NOT NULL,
    bank_name VARCHAR(100) NOT NULL,
    account_number VARCHAR(100) NOT NULL,
    account_holder VARCHAR(100) NOT NULL,
    assigned_at DATETIME(6) NOT NULL,
    ended_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_course_instructor_scope UNIQUE (instructor_id, club_id),
    CONSTRAINT fk_course_instructor_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_course_instructor_cohort FOREIGN KEY (cohort_id, club_id) REFERENCES course_cohort (cohort_id, club_id),
    CONSTRAINT fk_course_instructor_club_profile_id FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT uk_course_instructor_parent UNIQUE (instructor_id, cohort_id, club_id),

    INDEX idx_course_instructor_lookup (club_profile_id, ended_at, cohort_id),
    INDEX idx_course_instructor_list (club_id, cohort_id, instructor_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS course_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    cohort_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    action_code VARCHAR(40) NOT NULL,
    subject_id BIGINT NULL,
    detail_text VARCHAR(2000) NOT NULL,
    private_event BOOLEAN NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_course_event_scope UNIQUE (event_id, club_id),
    CONSTRAINT fk_course_event_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_course_event_cohort FOREIGN KEY (cohort_id, club_id) REFERENCES course_cohort (cohort_id, club_id),
    CONSTRAINT fk_course_event_actor_profile_id FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_course_event_list (club_id, cohort_id, event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS course_operation (
    operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    cohort_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_course_operation_0 UNIQUE (club_id, request_key),
    CONSTRAINT uk_course_operation_scope UNIQUE (operation_id, club_id),

    CONSTRAINT fk_course_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_course_operation_cohort FOREIGN KEY (cohort_id, club_id) REFERENCES course_cohort (cohort_id, club_id),

    CONSTRAINT fk_course_operation_actor_profile_id FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_course_operation_list (club_id, cohort_id, operation_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
