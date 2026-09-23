-- Additive CONSUMABLE_STOCK schema. Keep all three tables on application rollback.
-- Run on the intended SEMO schema; no existing activation or historical row is modified.
CREATE TABLE IF NOT EXISTS consumable_item (
    consumable_item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(1000) NOT NULL DEFAULT '',
    location VARCHAR(200) NULL,
    unit VARCHAR(20) NOT NULL,
    quantity INT NOT NULL DEFAULT 0,
    low_stock_threshold INT NOT NULL DEFAULT 0,
    active BIT NOT NULL DEFAULT TRUE,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uk_consumable_item_club UNIQUE (consumable_item_id, club_id),
    CONSTRAINT fk_consumable_item_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT ck_consumable_item_quantity CHECK (quantity BETWEEN 0 AND 1000000),
    CONSTRAINT ck_consumable_item_threshold CHECK (low_stock_threshold BETWEEN 0 AND 1000000),

    INDEX idx_consumable_item_catalog (club_id, active, consumable_item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS consumable_request (
    consumable_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    consumable_item_id BIGINT NOT NULL,
    requester_club_profile_id BIGINT NOT NULL,
    item_name VARCHAR(120) NOT NULL,
    unit VARCHAR(20) NOT NULL,
    quantity INT NOT NULL,
    purpose VARCHAR(500) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    review_note VARCHAR(500) NOT NULL DEFAULT '',
    processed_by_club_profile_id BIGINT NULL,
    processed_at DATETIME NULL,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uk_consumable_request_resource UNIQUE (consumable_request_id, consumable_item_id, club_id),
    CONSTRAINT fk_consumable_request_item FOREIGN KEY (consumable_item_id, club_id) REFERENCES consumable_item (consumable_item_id, club_id),

    CONSTRAINT fk_consumable_request_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_consumable_request_processor FOREIGN KEY (processed_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_consumable_request_quantity CHECK (quantity BETWEEN 1 AND 1000000),
    CONSTRAINT ck_consumable_request_status CHECK (status_code IN ('REQUESTED', 'FULFILLED', 'REJECTED', 'CANCELLED')),

    INDEX idx_consumable_request_queue (club_id, status_code, consumable_request_id),
    INDEX idx_consumable_request_member (club_id, requester_club_profile_id, consumable_request_id),
    INDEX idx_consumable_request_item (consumable_item_id, status_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS consumable_movement (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    consumable_movement_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    consumable_item_id BIGINT NOT NULL,
    item_name VARCHAR(120) NOT NULL,
    unit VARCHAR(20) NOT NULL,
    type_code VARCHAR(20) NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    quantity INT NOT NULL,
    expected_quantity INT NULL,
    delta INT NOT NULL,
    balance_after INT NOT NULL,
    reason VARCHAR(500) NOT NULL,
    consumable_request_id BIGINT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uk_consumable_movement_operation UNIQUE (club_id, operation_key),
    CONSTRAINT uk_consumable_movement_request UNIQUE (consumable_request_id),

    CONSTRAINT fk_consumable_movement_item FOREIGN KEY (consumable_item_id, club_id) REFERENCES consumable_item (consumable_item_id, club_id),
    CONSTRAINT fk_consumable_movement_request FOREIGN KEY (consumable_request_id, consumable_item_id, club_id) REFERENCES consumable_request (consumable_request_id, consumable_item_id, club_id),

    CONSTRAINT fk_consumable_movement_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_consumable_movement_type CHECK (type_code IN ('RECEIPT', 'ADJUSTMENT', 'FULFILLMENT')),

    CONSTRAINT ck_consumable_movement_quantity CHECK (quantity BETWEEN 0 AND 1000000),
    CONSTRAINT ck_consumable_movement_expected CHECK (
        expected_quantity IS NULL
        OR expected_quantity BETWEEN 0 AND 1000000
    ),
    CONSTRAINT ck_consumable_movement_delta CHECK (
        delta BETWEEN -1000000 AND 1000000
        AND delta <> 0
    ),
    CONSTRAINT ck_consumable_movement_balance CHECK (balance_after BETWEEN 0 AND 1000000),

    CONSTRAINT ck_consumable_movement_request_type CHECK (
        (
            type_code = 'FULFILLMENT'
            AND consumable_request_id IS NOT NULL
            AND delta < 0
        )
        OR (
            type_code IN ('RECEIPT', 'ADJUSTMENT')
            AND consumable_request_id IS NULL
        )
    ),
    INDEX idx_consumable_movement_history (club_id, consumable_item_id, consumable_movement_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
