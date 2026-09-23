-- Independent free raffle: additive schema only. No payments or benefits required.
CREATE TABLE IF NOT EXISTS raffle_campaign (
    raffle_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    prize_description VARCHAR(3000) NOT NULL,
    rules VARCHAR(3000) NOT NULL,
    winner_count INT NOT NULL,
    status_code VARCHAR(12) NOT NULL,
    revision BIGINT NOT NULL,
    created_by_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    published_at DATETIME(6) NULL,
    closed_at DATETIME(6) NULL,
    deleted BOOLEAN NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_raffle_campaign_request UNIQUE (club_id, request_key),
    CONSTRAINT fk_raffle_campaign_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_raffle_campaign_author FOREIGN KEY (created_by_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_raffle_status CHECK (status_code IN ('DRAFT', 'OPEN', 'CLOSED', 'DRAWN', 'CANCELLED')),

    CONSTRAINT ck_raffle_winners CHECK (winner_count BETWEEN 1 AND 100),

    INDEX idx_raffle_campaign_list (club_id, deleted, status_code, raffle_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS raffle_entry (
    entry_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    raffle_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    entered BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_raffle_entry_member UNIQUE (raffle_id, club_profile_id),
    CONSTRAINT fk_raffle_entry_campaign FOREIGN KEY (raffle_id) REFERENCES raffle_campaign (raffle_id),

    CONSTRAINT fk_raffle_entry_member FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_raffle_entry_pool (raffle_id, entered, entry_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS raffle_round (
    round_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    raffle_id BIGINT NOT NULL,
    round_number INT NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    eligible_count INT NOT NULL,
    selected_count INT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_raffle_round_number UNIQUE (raffle_id, round_number),
    CONSTRAINT fk_raffle_round_campaign FOREIGN KEY (raffle_id) REFERENCES raffle_campaign (raffle_id),

    CONSTRAINT fk_raffle_round_actor FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_raffle_round_counts CHECK (
        eligible_count >= selected_count
        AND selected_count > 0
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS raffle_selection (
    selection_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    raffle_id BIGINT NOT NULL,
    round_id BIGINT NOT NULL,
    entry_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    slot_number INT NOT NULL,
    current_winner BOOLEAN NOT NULL,
    replaces_selection_id BIGINT NULL,
    confirmed_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_raffle_selection_entry UNIQUE (raffle_id, entry_id),
    CONSTRAINT fk_raffle_selection_campaign FOREIGN KEY (raffle_id) REFERENCES raffle_campaign (raffle_id),

    CONSTRAINT fk_raffle_selection_round FOREIGN KEY (round_id) REFERENCES raffle_round (round_id),
    CONSTRAINT fk_raffle_selection_entry FOREIGN KEY (entry_id) REFERENCES raffle_entry (entry_id),

    CONSTRAINT fk_raffle_selection_previous FOREIGN KEY (replaces_selection_id) REFERENCES raffle_selection (selection_id),

    INDEX idx_raffle_selection_current (raffle_id, current_winner, slot_number)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS raffle_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    raffle_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_raffle_event_request UNIQUE (raffle_id, request_key),
    CONSTRAINT fk_raffle_event_campaign FOREIGN KEY (raffle_id) REFERENCES raffle_campaign (raffle_id),

    CONSTRAINT fk_raffle_event_actor FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
