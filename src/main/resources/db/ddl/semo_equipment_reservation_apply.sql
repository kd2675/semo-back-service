-- Additive install only. Existing records are preserved; no backfill is required.
-- Roll back application code or disable the features; keep these tables for audit/history.
-- Apply to an existing database separately from semo_ddl_all.sql.
CREATE TABLE IF NOT EXISTS equipment_item (
    equipment_item_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(1000) NULL,
    location VARCHAR(200) NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (equipment_item_id),
    UNIQUE KEY uk_equipment_item_club (equipment_item_id, club_id),
    KEY idx_equipment_item_catalog (club_id, active, equipment_item_id),

    CONSTRAINT fk_equipment_item_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS reservation_space (
    reservation_space_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(1000) NULL,
    location VARCHAR(200) NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (reservation_space_id),
    UNIQUE KEY uk_reservation_space_club (reservation_space_id, club_id),
    KEY idx_reservation_space_catalog (club_id, active, reservation_space_id),

    CONSTRAINT fk_reservation_space_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS equipment_loan (
    equipment_loan_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    equipment_item_id BIGINT NOT NULL,
    requester_club_profile_id BIGINT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    due_at DATETIME(6) NOT NULL,
    purpose VARCHAR(500) NOT NULL,
    review_note VARCHAR(500) NULL,
    processed_by_club_profile_id BIGINT NULL,
    processed_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (equipment_loan_id),
    KEY idx_equipment_loan_queue (club_id, status_code, equipment_loan_id),
    KEY idx_equipment_loan_mine (club_id, requester_club_profile_id, equipment_loan_id),
    KEY idx_equipment_loan_resource (equipment_item_id, status_code, due_at),

    CONSTRAINT fk_equipment_loan_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_equipment_loan_resource FOREIGN KEY (equipment_item_id, club_id) REFERENCES equipment_item (equipment_item_id, club_id),

    CONSTRAINT fk_equipment_loan_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_equipment_loan_processor FOREIGN KEY (processed_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_equipment_loan_status CHECK (
        status_code IN ('REQUESTED', 'APPROVED', 'BORROWED', 'RETURNED', 'REJECTED', 'CANCELLED')
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS space_reservation (
    space_reservation_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    reservation_space_id BIGINT NOT NULL,
    requester_club_profile_id BIGINT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    start_at DATETIME(6) NOT NULL,
    end_at DATETIME(6) NOT NULL,
    purpose VARCHAR(500) NOT NULL,
    review_note VARCHAR(500) NULL,
    processed_by_club_profile_id BIGINT NULL,
    processed_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (space_reservation_id),
    KEY idx_space_reservation_queue (club_id, status_code, space_reservation_id),
    KEY idx_space_reservation_mine (club_id, requester_club_profile_id, space_reservation_id),
    KEY idx_space_reservation_resource (reservation_space_id, status_code, start_at, end_at),

    CONSTRAINT fk_space_reservation_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_space_reservation_resource FOREIGN KEY (reservation_space_id, club_id) REFERENCES reservation_space (reservation_space_id, club_id),

    CONSTRAINT fk_space_reservation_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_space_reservation_processor FOREIGN KEY (processed_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_space_reservation_status CHECK (status_code IN ('REQUESTED', 'APPROVED', 'REJECTED', 'CANCELLED', 'COMPLETED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
