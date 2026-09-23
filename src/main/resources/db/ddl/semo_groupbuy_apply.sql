-- Additive GROUP_BUY schema. Existing data is retained.
CREATE TABLE IF NOT EXISTS group_buy_campaign (
    group_buy_campaign_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    payment_instructions VARCHAR(1000) NOT NULL,
    pickup_instructions VARCHAR(1000) NOT NULL,
    closes_at DATETIME NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    cancel_reason VARCHAR(500) NOT NULL,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT fk_group_buy_campaign_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_group_buy_campaign_creator FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_group_buy_campaign_club (club_id, status_code, group_buy_campaign_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS group_buy_option (
    group_buy_option_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_buy_campaign_id BIGINT NOT NULL,
    name VARCHAR(80) NOT NULL,
    unit_price DECIMAL(12, 2) NOT NULL,
    quantity_limit INT NOT NULL,
    sort_order INT NOT NULL,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT fk_group_buy_option_campaign FOREIGN KEY (group_buy_campaign_id) REFERENCES group_buy_campaign (group_buy_campaign_id),

    INDEX idx_group_buy_option_campaign (group_buy_campaign_id, sort_order)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS group_buy_order (
    group_buy_order_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_buy_campaign_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    group_buy_option_id BIGINT NOT NULL,
    option_name VARCHAR(80) NOT NULL,
    unit_price DECIMAL(12, 2) NOT NULL,
    quantity INT NOT NULL,
    total_amount DECIMAL(16, 2) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    distributed_by_club_profile_id BIGINT NULL,
    distributed_at DATETIME NULL,
    closure_reason VARCHAR(500) NOT NULL DEFAULT '',
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uk_group_buy_order_member UNIQUE (group_buy_campaign_id, club_profile_id),
    CONSTRAINT fk_group_buy_order_campaign FOREIGN KEY (group_buy_campaign_id) REFERENCES group_buy_campaign (group_buy_campaign_id),

    CONSTRAINT fk_group_buy_order_option FOREIGN KEY (group_buy_option_id) REFERENCES group_buy_option (group_buy_option_id),
    CONSTRAINT fk_group_buy_order_member FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_group_buy_order_distributor FOREIGN KEY (distributed_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_group_buy_order_campaign (group_buy_campaign_id, status_code, group_buy_order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
