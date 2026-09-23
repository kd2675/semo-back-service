-- Additive CARPOOL schema. Preserve all four tables when rolling back the application.
-- Apply to the intended SEMO schema only; existing activation, grants, private data and historical rows remain intact.
CREATE TABLE IF NOT EXISTS carpool_ride (
    carpool_ride_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    driver_club_profile_id BIGINT NOT NULL,
    driver_name VARCHAR(100) NOT NULL,
    title VARCHAR(120) NOT NULL,
    origin_area VARCHAR(120) NOT NULL,
    destination_area VARCHAR(120) NOT NULL,
    instructions VARCHAR(1000) NOT NULL,
    meeting_details VARCHAR(2000) NOT NULL,
    departs_at DATETIME(6) NOT NULL,
    arrives_at DATETIME(6) NOT NULL,
    passenger_seats INT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_carpool_ride_club UNIQUE (carpool_ride_id, club_id),
    CONSTRAINT fk_carpool_ride_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_carpool_ride_driver FOREIGN KEY (driver_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_carpool_ride_seats CHECK (passenger_seats BETWEEN 1 AND 8),

    CONSTRAINT ck_carpool_ride_version CHECK (row_version >= 0),
    CONSTRAINT ck_carpool_ride_time CHECK (arrives_at > departs_at),

    CONSTRAINT ck_carpool_ride_status CHECK (status_code IN ('OPEN', 'COMPLETED', 'CANCELLED')),

    INDEX idx_carpool_ride_queue (club_id, status_code, departs_at, arrives_at, carpool_ride_id),
    INDEX idx_carpool_ride_driver (club_id, driver_club_profile_id, status_code, departs_at, arrives_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS carpool_request (
    carpool_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    carpool_ride_id BIGINT NOT NULL,
    rider_club_profile_id BIGINT NOT NULL,
    rider_name VARCHAR(100) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_carpool_request_scope UNIQUE (carpool_request_id, carpool_ride_id, club_id),
    CONSTRAINT fk_carpool_request_ride FOREIGN KEY (carpool_ride_id, club_id) REFERENCES carpool_ride (carpool_ride_id, club_id),

    CONSTRAINT fk_carpool_request_rider FOREIGN KEY (rider_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_carpool_request_status CHECK (status_code IN ('REQUESTED', 'APPROVED', 'REJECTED', 'CANCELLED', 'COMPLETED')),

    INDEX idx_carpool_request_queue (club_id, status_code, carpool_ride_id),
    INDEX idx_carpool_request_ride (carpool_ride_id, status_code, carpool_request_id),
    INDEX idx_carpool_request_rider (carpool_ride_id, rider_club_profile_id, status_code),
    INDEX idx_carpool_request_person (club_id, rider_club_profile_id, status_code, carpool_ride_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS carpool_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    carpool_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    carpool_ride_id BIGINT NOT NULL,
    carpool_request_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(20) NOT NULL,
    to_status_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    subject_club_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    subject_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_carpool_event_club UNIQUE (carpool_event_id, club_id),
    CONSTRAINT fk_carpool_event_ride FOREIGN KEY (carpool_ride_id, club_id) REFERENCES carpool_ride (carpool_ride_id, club_id),

    CONSTRAINT fk_carpool_event_request FOREIGN KEY (carpool_request_id, carpool_ride_id, club_id) REFERENCES carpool_request (carpool_request_id, carpool_ride_id, club_id),
    CONSTRAINT fk_carpool_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_carpool_event_subject FOREIGN KEY (subject_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_carpool_event_version CHECK (row_version >= 0),

    CONSTRAINT ck_carpool_event_action CHECK (
        action_code IN (
            'CREATE',
            'UPDATE',
            'APPLY',
            'APPROVE',
            'REJECT',
            'CANCEL_REQUEST',
            'CANCEL_RIDE',
            'COMPLETE_RIDE',
            'COMPLETE_REQUEST'
        )
    ),
    INDEX idx_carpool_event_history (carpool_ride_id, carpool_event_id),
    INDEX idx_carpool_event_actor (carpool_ride_id, actor_club_profile_id, carpool_event_id),
    INDEX idx_carpool_event_subject (carpool_ride_id, subject_club_profile_id, carpool_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS carpool_operation (
    carpool_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    carpool_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_carpool_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_carpool_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_carpool_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_carpool_operation_event FOREIGN KEY (carpool_event_id, club_id) REFERENCES carpool_event (carpool_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
