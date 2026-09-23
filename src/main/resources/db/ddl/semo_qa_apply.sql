-- Additive member Q&A. Run only in the intended SEMO schema. Existing data and activations are preserved.
CREATE TABLE IF NOT EXISTS qa_question (
    question_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    author_profile_id BIGINT NOT NULL,
    author_name VARCHAR(100) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body VARCHAR(5000) NOT NULL,
    status_code VARCHAR(12) NOT NULL,
    accepted_answer_id BIGINT NULL,
    discussion_started BOOLEAN NOT NULL,
    hidden BOOLEAN NOT NULL,
    moderation_reason VARCHAR(1000) NOT NULL,
    deleted BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_qa_question_request UNIQUE (club_id, author_profile_id, request_key),
    CONSTRAINT fk_qa_question_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_qa_question_author FOREIGN KEY (author_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_qa_question_status CHECK (status_code IN ('OPEN', 'RESOLVED')),

    CONSTRAINT ck_qa_question_acceptance CHECK (
        accepted_answer_id IS NULL
        OR status_code = 'RESOLVED'
    ),
    INDEX idx_qa_question_list (club_id, deleted, hidden, status_code, question_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qa_answer (
    answer_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_id BIGINT NOT NULL,
    author_profile_id BIGINT NOT NULL,
    author_name VARCHAR(100) NOT NULL,
    body VARCHAR(5000) NOT NULL,
    accepted_once BOOLEAN NOT NULL,
    hidden BOOLEAN NOT NULL,
    moderation_reason VARCHAR(1000) NOT NULL,
    deleted BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_qa_answer_question FOREIGN KEY (question_id) REFERENCES qa_question (question_id),
    CONSTRAINT fk_qa_answer_author FOREIGN KEY (author_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_qa_answer_list (question_id, deleted, hidden, answer_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qa_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    answer_id BIGINT NULL,
    note VARCHAR(3000) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_qa_event_question FOREIGN KEY (question_id) REFERENCES qa_question (question_id),
    CONSTRAINT fk_qa_event_actor FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_qa_event_answer FOREIGN KEY (answer_id) REFERENCES qa_answer (answer_id),
    CONSTRAINT uk_qa_event_request UNIQUE (question_id, request_key),

    INDEX idx_qa_event_list (question_id, event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
