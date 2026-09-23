-- Run only in the selected SEMO schema. Additive and repeatable; never recreates existing tables.
SET
    @semo_continuity_ddl = IF(
        EXISTS (
            SELECT
                1
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'club_handover_note'
                AND column_name = 'revision'
        ),
        'SELECT 1',
        'ALTER TABLE club_handover_note ADD COLUMN revision BIGINT NOT NULL DEFAULT 0'
    );

PREPARE semo_continuity_stmt
FROM
    @semo_continuity_ddl;

EXECUTE semo_continuity_stmt;

DEALLOCATE PREPARE semo_continuity_stmt;

SET
    @semo_continuity_ddl = IF(
        EXISTS (
            SELECT
                1
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'club_term_executive_assignment'
                AND column_name = 'member_name_snapshot'
        ),
        'SELECT 1',
        'ALTER TABLE club_term_executive_assignment ADD COLUMN member_name_snapshot VARCHAR(200) NULL'
    );

PREPARE semo_continuity_stmt
FROM
    @semo_continuity_ddl;

EXECUTE semo_continuity_stmt;

DEALLOCATE PREPARE semo_continuity_stmt;

SET
    @semo_continuity_ddl = IF(
        EXISTS (
            SELECT
                1
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'club_term_executive_assignment'
                AND column_name = 'position_name_snapshot'
        ),
        'SELECT 1',
        'ALTER TABLE club_term_executive_assignment ADD COLUMN position_name_snapshot VARCHAR(200) NULL'
    );

PREPARE semo_continuity_stmt
FROM
    @semo_continuity_ddl;

EXECUTE semo_continuity_stmt;

DEALLOCATE PREPARE semo_continuity_stmt;

CREATE TABLE IF NOT EXISTS club_handover_history (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    club_handover_history_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_handover_note_id BIGINT NOT NULL,
    club_position_id BIGINT NULL,
    assigned_club_profile_id BIGINT NULL,
    from_term_id BIGINT NULL,
    to_term_id BIGINT NULL,
    references_json TEXT NULL,
    revision BIGINT NOT NULL,
    action_code VARCHAR(30) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    position_name VARCHAR(200) NULL,
    assigned_name VARCHAR(200) NULL,
    actor_club_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(200) NOT NULL,
    reason VARCHAR(1000) NULL,
    due_at DATETIME NULL,
    recorded_at DATETIME NOT NULL,
    INDEX idx_handover_history_note (club_id, club_handover_note_id, club_handover_history_id),

    CONSTRAINT fk_handover_history_note FOREIGN KEY (club_handover_note_id) REFERENCES club_handover_note (club_handover_note_id),
    CONSTRAINT fk_handover_history_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

UPDATE feature_catalog
SET
    navigation_scope = 'USER_AND_ADMIN'
WHERE
    feature_key = 'HANDOVER';

CREATE TABLE IF NOT EXISTS profile_push_subscription (
    profile_push_subscription_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    profile_id BIGINT NOT NULL,
    endpoint_hash VARCHAR(64) NOT NULL UNIQUE,
    endpoint VARCHAR(2000) NOT NULL,
    p256dh VARCHAR(200) NOT NULL,
    auth_key VARCHAR(100) NOT NULL,
    last_notification_id BIGINT NOT NULL,
    quiet_start INT NOT NULL,
    quiet_end INT NOT NULL,
    timezone VARCHAR(80) NOT NULL,
    next_attempt_at DATETIME NOT NULL,
    INDEX idx_push_pending (next_attempt_at, profile_push_subscription_id),

    CONSTRAINT fk_push_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS profile_push_receipt (
    profile_push_receipt_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    subscription_id BIGINT NOT NULL,
    notification_id BIGINT NOT NULL,
    UNIQUE KEY uk_push_receipt (subscription_id, notification_id),

    CONSTRAINT fk_push_receipt_subscription FOREIGN KEY (subscription_id) REFERENCES profile_push_subscription (profile_push_subscription_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

SET
    @semo_continuity_ddl = IF(
        EXISTS (
            SELECT
                1
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'club_handover_note'
                AND column_name = 'references_json'
        ),
        'SELECT 1',
        'ALTER TABLE club_handover_note ADD COLUMN references_json TEXT NULL'
    );

PREPARE semo_continuity_stmt
FROM
    @semo_continuity_ddl;

EXECUTE semo_continuity_stmt;

DEALLOCATE PREPARE semo_continuity_stmt;

SET
    @semo_continuity_ddl = IF(
        EXISTS (
            SELECT
                1
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'club_handover_history'
                AND column_name = 'references_json'
        ),
        'SELECT 1',
        'ALTER TABLE club_handover_history ADD COLUMN references_json TEXT NULL'
    );

PREPARE semo_continuity_stmt
FROM
    @semo_continuity_ddl;

EXECUTE semo_continuity_stmt;

DEALLOCATE PREPARE semo_continuity_stmt;
