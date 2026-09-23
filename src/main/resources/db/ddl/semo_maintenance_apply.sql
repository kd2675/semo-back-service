-- Additive FACILITY_MAINTENANCE schema; keep all five tables on application rollback.
-- Execute within the intended SEMO schema. Existing activation, grants and history are preserved.
CREATE TABLE IF NOT EXISTS maintenance_facility (
    maintenance_facility_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    location VARCHAR(200) NOT NULL DEFAULT '',
    checklist VARCHAR(1000) NOT NULL,
    inspection_interval_days INT NOT NULL,
    next_inspection_due_date DATE NOT NULL,
    last_inspected_at DATETIME(6) NULL,
    active BIT NOT NULL DEFAULT TRUE,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_maintenance_facility_club UNIQUE (maintenance_facility_id, club_id),
    CONSTRAINT fk_maintenance_facility_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT ck_maintenance_facility_interval CHECK (inspection_interval_days BETWEEN 1 AND 365),
    CONSTRAINT ck_maintenance_facility_version CHECK (row_version >= 0),

    INDEX idx_maintenance_facility_due (club_id, active, next_inspection_due_date, maintenance_facility_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS maintenance_ticket (
    maintenance_ticket_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    maintenance_facility_id BIGINT NOT NULL,
    facility_name VARCHAR(120) NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    status_code VARCHAR(30) NOT NULL,
    reporter_club_profile_id BIGINT NOT NULL,
    reporter_name VARCHAR(100) NOT NULL,
    assignee_club_profile_id BIGINT NULL,
    assignee_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_maintenance_ticket_club UNIQUE (maintenance_ticket_id, club_id),
    CONSTRAINT uk_maintenance_ticket_facility UNIQUE (maintenance_ticket_id, maintenance_facility_id, club_id),

    CONSTRAINT fk_maintenance_ticket_facility FOREIGN KEY (maintenance_facility_id, club_id) REFERENCES maintenance_facility (maintenance_facility_id, club_id),
    CONSTRAINT fk_maintenance_ticket_reporter FOREIGN KEY (reporter_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_maintenance_ticket_assignee FOREIGN KEY (assignee_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_maintenance_ticket_status CHECK (
        status_code IN ('RECEIVED', 'IN_PROGRESS', 'AWAITING_VERIFICATION', 'RESOLVED', 'CANCELLED')
    ),
    CONSTRAINT ck_maintenance_ticket_version CHECK (row_version >= 0),

    INDEX idx_maintenance_ticket_queue (club_id, status_code, maintenance_ticket_id),
    INDEX idx_maintenance_ticket_reporter (club_id, reporter_club_profile_id, maintenance_ticket_id),
    INDEX idx_maintenance_ticket_assignee (club_id, assignee_club_profile_id, maintenance_ticket_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS maintenance_inspection (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    maintenance_inspection_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    maintenance_facility_id BIGINT NOT NULL,
    facility_name VARCHAR(120) NOT NULL,
    checklist VARCHAR(1000) NOT NULL,
    result_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    inspected_at DATETIME(6) NOT NULL,
    previous_due_date DATE NOT NULL,
    next_due_date DATE NOT NULL,
    maintenance_ticket_id BIGINT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_maintenance_inspection_club UNIQUE (maintenance_inspection_id, club_id),
    CONSTRAINT fk_maintenance_inspection_facility FOREIGN KEY (maintenance_facility_id, club_id) REFERENCES maintenance_facility (maintenance_facility_id, club_id),

    CONSTRAINT fk_maintenance_inspection_ticket FOREIGN KEY (maintenance_ticket_id, maintenance_facility_id, club_id)
        REFERENCES maintenance_ticket (maintenance_ticket_id, maintenance_facility_id, club_id),
    CONSTRAINT fk_maintenance_inspection_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_maintenance_inspection_result CHECK (
        (
            result_code = 'PASS'
            AND maintenance_ticket_id IS NULL
        )
        OR (
            result_code = 'ISSUE'
            AND maintenance_ticket_id IS NOT NULL
        )
    ),
    INDEX idx_maintenance_inspection_history (club_id, maintenance_facility_id, maintenance_inspection_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS maintenance_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    maintenance_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    maintenance_ticket_id BIGINT NOT NULL,
    action_code VARCHAR(30) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    from_status_code VARCHAR(30) NOT NULL,
    to_status_code VARCHAR(30) NOT NULL,
    assignee_club_profile_id BIGINT NULL,
    assignee_name VARCHAR(100) NOT NULL DEFAULT '',
    actor_club_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_maintenance_event_club UNIQUE (maintenance_event_id, club_id),
    CONSTRAINT uk_maintenance_event_version UNIQUE (maintenance_ticket_id, row_version),

    CONSTRAINT fk_maintenance_event_ticket FOREIGN KEY (maintenance_ticket_id, club_id) REFERENCES maintenance_ticket (maintenance_ticket_id, club_id),
    CONSTRAINT fk_maintenance_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_maintenance_event_assignee FOREIGN KEY (assignee_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_maintenance_event_action CHECK (
        action_code IN ('REPORT', 'ASSIGN', 'SUBMIT_REPAIR', 'VERIFY', 'REWORK', 'CANCEL')
    ),
    CONSTRAINT ck_maintenance_event_version CHECK (row_version >= 0),

    INDEX idx_maintenance_event_history (club_id, maintenance_ticket_id, maintenance_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS maintenance_operation (
    maintenance_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    command_code VARCHAR(30) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    maintenance_ticket_id BIGINT NULL,
    maintenance_event_id BIGINT NULL,
    maintenance_inspection_id BIGINT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_maintenance_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_maintenance_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_maintenance_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_maintenance_operation_ticket FOREIGN KEY (maintenance_ticket_id, club_id) REFERENCES maintenance_ticket (maintenance_ticket_id, club_id),

    CONSTRAINT fk_maintenance_operation_event FOREIGN KEY (maintenance_event_id, club_id) REFERENCES maintenance_event (maintenance_event_id, club_id),
    CONSTRAINT fk_maintenance_operation_inspection FOREIGN KEY (maintenance_inspection_id, club_id) REFERENCES maintenance_inspection (maintenance_inspection_id, club_id),

    CONSTRAINT ck_maintenance_operation_result CHECK (
        (
            command_code = 'REPORT'
            AND maintenance_ticket_id IS NOT NULL
            AND maintenance_event_id IS NULL
            AND maintenance_inspection_id IS NULL
        )
        OR (
            command_code = 'EVENT'
            AND maintenance_ticket_id IS NOT NULL
            AND maintenance_event_id IS NOT NULL
            AND maintenance_inspection_id IS NULL
        )
        OR (
            command_code = 'INSPECTION'
            AND maintenance_inspection_id IS NOT NULL
            AND maintenance_event_id IS NULL
        )
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
