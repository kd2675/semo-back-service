-- Additive independent surveys. Apply only to the intended SEMO schema. Existing data and activation are preserved.
CREATE TABLE IF NOT EXISTS survey_form (
    survey_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    status_code VARCHAR(10) NOT NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    published_at DATETIME(6) NULL,
    closed_at DATETIME(6) NULL,
    deleted BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_survey_request UNIQUE (club_id, request_key),
    CONSTRAINT fk_survey_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_survey_actor FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_survey_status CHECK (status_code IN ('DRAFT', 'OPEN', 'CLOSED')),

    INDEX idx_survey_list (club_id, deleted, status_code, survey_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS survey_question (
    question_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    survey_id BIGINT NOT NULL,
    type_code VARCHAR(10) NOT NULL,
    prompt VARCHAR(500) NOT NULL,
    required BOOLEAN NOT NULL,
    sort_order INT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_survey_question FOREIGN KEY (survey_id) REFERENCES survey_form (survey_id),
    CONSTRAINT uk_survey_question_order UNIQUE (survey_id, sort_order),

    CONSTRAINT ck_survey_question_type CHECK (type_code IN ('SINGLE', 'MULTIPLE', 'TEXT', 'RATING'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS survey_option (
    option_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_id BIGINT NOT NULL,
    label VARCHAR(200) NOT NULL,
    sort_order INT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_survey_option FOREIGN KEY (question_id) REFERENCES survey_question (question_id),
    CONSTRAINT uk_survey_option_order UNIQUE (question_id, sort_order)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS survey_response (
    response_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    survey_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    revision BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_survey_response FOREIGN KEY (survey_id) REFERENCES survey_form (survey_id),
    CONSTRAINT fk_survey_respondent FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT uk_survey_respondent UNIQUE (survey_id, club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS survey_answer (
    answer_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    response_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    text_value VARCHAR(2000) NULL,
    rating_value INT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_survey_answer_response FOREIGN KEY (response_id) REFERENCES survey_response (response_id),
    CONSTRAINT fk_survey_answer_question FOREIGN KEY (question_id) REFERENCES survey_question (question_id),

    CONSTRAINT uk_survey_answer UNIQUE (response_id, question_id),

    INDEX idx_survey_answer_question (question_id, answer_id),

    CONSTRAINT ck_survey_rating CHECK (
        rating_value IS NULL
        OR rating_value BETWEEN 1 AND 5
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS survey_answer_choice (
    choice_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    response_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    option_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_survey_choice_response FOREIGN KEY (response_id) REFERENCES survey_response (response_id),
    CONSTRAINT fk_survey_choice_question FOREIGN KEY (question_id) REFERENCES survey_question (question_id),

    CONSTRAINT fk_survey_choice_option FOREIGN KEY (option_id) REFERENCES survey_option (option_id),
    CONSTRAINT uk_survey_choice UNIQUE (response_id, question_id, option_id),

    INDEX idx_survey_choice_option (question_id, option_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
