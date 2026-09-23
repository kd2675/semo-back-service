-- Additive LOCKER_ALLOCATION schema. Reapply safely without changing existing assignments or activation.
-- On application rollback preserve all four tables, offers, immutable term/return history and UUID results.
CREATE TABLE IF NOT EXISTS locker_resource (
    locker_resource_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    resource_label VARCHAR(80) NOT NULL,
    location VARCHAR(200) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    pickup_instructions VARCHAR(2000) NOT NULL,
    active BOOLEAN NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_locker_resource_club UNIQUE (locker_resource_id, club_id),
    CONSTRAINT uk_locker_resource_label UNIQUE (club_id, resource_label),

    CONSTRAINT fk_locker_resource_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT ck_locker_resource_version CHECK (row_version >= 0),

    INDEX idx_locker_resource_feed (club_id, active, locker_resource_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS locker_allocation (
    locker_allocation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    claimant_club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    request_note VARCHAR(1000) NOT NULL,
    queued_at DATETIME(6) NOT NULL,
    status_code VARCHAR(30) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    locker_resource_id BIGINT NULL,
    resource_label VARCHAR(80) NOT NULL DEFAULT '',
    location VARCHAR(200) NOT NULL DEFAULT '',
    pickup_instructions VARCHAR(2000) NOT NULL DEFAULT '',
    offer_due_at DATETIME(6) NULL,
    proposed_ends_on DATE NULL,
    assigned_at DATETIME(6) NULL,
    ends_on DATE NULL,
    requested_ends_on DATE NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_locker_allocation_club UNIQUE (locker_allocation_id, club_id),
    CONSTRAINT fk_locker_allocation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_locker_allocation_resource FOREIGN KEY (locker_resource_id, club_id) REFERENCES locker_resource (locker_resource_id, club_id),
    CONSTRAINT fk_locker_allocation_claimant FOREIGN KEY (claimant_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_locker_allocation_version CHECK (row_version >= 0),
    CONSTRAINT ck_locker_allocation_status CHECK (
        status_code IN (
            'WAITING',
            'OFFERED',
            'ASSIGNED',
            'RENEWAL_PENDING',
            'RETURN_PENDING',
            'CLOSED',
            'CANCELLED',
            'REJECTED',
            'OFFER_EXPIRED'
        )
    ),
    CONSTRAINT ck_locker_allocation_waiting CHECK (
        status_code <> 'WAITING'
        OR (
            locker_resource_id IS NULL
            AND offer_due_at IS NULL
            AND proposed_ends_on IS NULL
            AND assigned_at IS NULL
            AND ends_on IS NULL
        )
    ),
    CONSTRAINT ck_locker_allocation_offer CHECK (
        status_code NOT IN (
            'OFFERED',
            'OFFER_EXPIRED',
            'ASSIGNED',
            'RENEWAL_PENDING',
            'RETURN_PENDING',
            'CLOSED'
        )
        OR (
            locker_resource_id IS NOT NULL
            AND offer_due_at IS NOT NULL
            AND proposed_ends_on IS NOT NULL
        )
    ),
    CONSTRAINT ck_locker_allocation_assigned CHECK (
        status_code NOT IN ('ASSIGNED', 'RENEWAL_PENDING', 'RETURN_PENDING', 'CLOSED')
        OR (
            assigned_at IS NOT NULL
            AND ends_on IS NOT NULL
        )
    ),
    CONSTRAINT ck_locker_allocation_renewal CHECK (
        (
            status_code = 'RENEWAL_PENDING'
            AND requested_ends_on IS NOT NULL
            AND requested_ends_on > ends_on
        )
        OR (
            status_code <> 'RENEWAL_PENDING'
            AND requested_ends_on IS NULL
        )
    ),
    INDEX idx_locker_allocation_fifo (club_id, status_code, queued_at, locker_allocation_id),
    INDEX idx_locker_allocation_owner (club_id, claimant_club_profile_id, status_code),
    INDEX idx_locker_allocation_holder (club_id, locker_resource_id, status_code),
    INDEX idx_locker_allocation_offer_due (club_id, status_code, offer_due_at),
    INDEX idx_locker_allocation_term_due (club_id, status_code, ends_on)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS locker_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    locker_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    locker_allocation_id BIGINT NULL,
    locker_resource_id BIGINT NULL,
    source_event_id BIGINT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    claimant_club_profile_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(30) NOT NULL,
    to_status_code VARCHAR(30) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    resource_label VARCHAR(80) NOT NULL,
    location VARCHAR(200) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    pickup_instructions VARCHAR(2000) NOT NULL,
    resource_active BOOLEAN NULL,
    resource_version INT NULL,
    queued_at DATETIME(6) NULL,
    offer_due_at DATETIME(6) NULL,
    proposed_ends_on DATE NULL,
    assigned_at DATETIME(6) NULL,
    before_ends_on DATE NULL,
    after_ends_on DATE NULL,
    before_requested_ends_on DATE NULL,
    after_requested_ends_on DATE NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_locker_event_club UNIQUE (locker_event_id, club_id),
    CONSTRAINT uk_locker_event_source UNIQUE (locker_event_id, locker_allocation_id, club_id),

    CONSTRAINT fk_locker_event_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_locker_event_allocation FOREIGN KEY (locker_allocation_id, club_id) REFERENCES locker_allocation (locker_allocation_id, club_id),

    CONSTRAINT fk_locker_event_resource FOREIGN KEY (locker_resource_id, club_id) REFERENCES locker_resource (locker_resource_id, club_id),
    CONSTRAINT fk_locker_event_source FOREIGN KEY (source_event_id, locker_allocation_id, club_id) REFERENCES locker_event (locker_event_id, locker_allocation_id, club_id),

    CONSTRAINT fk_locker_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_locker_event_claimant FOREIGN KEY (claimant_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_locker_event_version CHECK (
        row_version >= 0
        AND (
            resource_version IS NULL
            OR resource_version >= 0
        )
    ),
    CONSTRAINT ck_locker_event_action CHECK (
        action_code IN (
            'CREATE_RESOURCE',
            'UPDATE_RESOURCE',
            'REQUEST',
            'OFFER',
            'CANCEL_REQUEST',
            'REJECT_REQUEST',
            'ACCEPT',
            'DECLINE',
            'CANCEL_OFFER',
            'EXPIRE_OFFER',
            'REQUEST_RENEWAL',
            'APPROVE_RENEWAL',
            'REJECT_RENEWAL',
            'REQUEST_RETURN',
            'CONFIRM_EMPTY'
        )
    ),
    CONSTRAINT ck_locker_event_scope CHECK (
        (
            action_code IN ('CREATE_RESOURCE', 'UPDATE_RESOURCE')
            AND locker_allocation_id IS NULL
            AND claimant_club_profile_id IS NULL
            AND locker_resource_id IS NOT NULL
            AND source_event_id IS NULL
        )
        OR (
            action_code = 'REQUEST'
            AND locker_allocation_id IS NOT NULL
            AND claimant_club_profile_id IS NOT NULL
            AND locker_resource_id IS NULL
            AND source_event_id IS NULL
        )
        OR (
            action_code NOT IN ('CREATE_RESOURCE', 'UPDATE_RESOURCE', 'REQUEST')
            AND locker_allocation_id IS NOT NULL
            AND claimant_club_profile_id IS NOT NULL
            AND source_event_id IS NOT NULL
        )
    ),
    INDEX idx_locker_event_history (locker_allocation_id, locker_event_id),
    INDEX idx_locker_event_resource (locker_resource_id, locker_event_id),
    INDEX idx_locker_event_latest (locker_allocation_id, action_code, locker_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS locker_operation (
    locker_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    locker_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_locker_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_locker_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_locker_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_locker_operation_event FOREIGN KEY (locker_event_id, club_id) REFERENCES locker_event (locker_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
