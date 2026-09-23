-- Independent secret friend. Additive schema only; activations and existing grants are preserved.
CREATE TABLE IF NOT EXISTS manitto_campaign (
    manitto_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    status_code VARCHAR(12) NOT NULL,
    revision BIGINT NOT NULL,
    created_by_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_manitto_campaign_0 UNIQUE (club_id, request_key),
    CONSTRAINT fk_manitto_campaign_club_id FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_manitto_campaign_created_by_profile_id FOREIGN KEY (created_by_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_manitto_status CHECK (status_code IN ('OPEN', 'CLOSED', 'ASSIGNED', 'ENDED', 'REVEALED', 'CANCELLED')),

    CONSTRAINT ck_manitto_revision CHECK (revision >= 0),

    INDEX idx_manitto_list (club_id, status_code, manitto_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS manitto_participant (
    participant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    manitto_id BIGINT NOT NULL,
    profile_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    active TINYINT(1) NOT NULL,
    target_profile_id BIGINT NULL,
    confirmed TINYINT(1) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_manitto_participant_0 UNIQUE (manitto_id, profile_id),
    CONSTRAINT uk_manitto_participant_1 UNIQUE (manitto_id, target_profile_id),

    CONSTRAINT fk_manitto_participant_manitto_id FOREIGN KEY (manitto_id) REFERENCES manitto_campaign (manitto_id),
    CONSTRAINT fk_manitto_participant_profile_id FOREIGN KEY (profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_manitto_participant_target_profile_id FOREIGN KEY (target_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_manitto_not_self CHECK (
        target_profile_id IS NULL
        OR target_profile_id <> profile_id
    ),
    INDEX idx_manitto_participants (manitto_id, active, participant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS manitto_exclusion (
    exclusion_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    manitto_id BIGINT NOT NULL,
    first_profile_id BIGINT NOT NULL,
    second_profile_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_manitto_exclusion_0 UNIQUE (manitto_id, first_profile_id, second_profile_id),
    CONSTRAINT fk_manitto_exclusion_manitto_id FOREIGN KEY (manitto_id) REFERENCES manitto_campaign (manitto_id),

    CONSTRAINT fk_manitto_exclusion_first_profile_id FOREIGN KEY (first_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_manitto_exclusion_second_profile_id FOREIGN KEY (second_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_manitto_pair CHECK (first_profile_id < second_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS manitto_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    manitto_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_manitto_event_0 UNIQUE (manitto_id, request_key),
    CONSTRAINT fk_manitto_event_manitto_id FOREIGN KEY (manitto_id) REFERENCES manitto_campaign (manitto_id),

    CONSTRAINT fk_manitto_event_actor_profile_id FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_manitto_history (manitto_id, event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
