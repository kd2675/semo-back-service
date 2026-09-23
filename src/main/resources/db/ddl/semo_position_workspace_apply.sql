-- Additive migration. Select the SEMO schema and inspect information_schema before execution.
SET
    @semo_position_ddl = IF(
        EXISTS (
            SELECT
                1
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'todo_item'
                AND column_name = 'responsible_position_id'
        ),
        'SELECT 1',
        'ALTER TABLE todo_item ADD COLUMN responsible_position_id BIGINT NULL'
    );

PREPARE semo_position_stmt
FROM
    @semo_position_ddl;

EXECUTE semo_position_stmt;

DEALLOCATE PREPARE semo_position_stmt;

SET
    @semo_position_ddl = IF(
        EXISTS (
            SELECT
                1
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'todo_item'
                AND column_name = 'responsible_position_name'
        ),
        'SELECT 1',
        'ALTER TABLE todo_item ADD COLUMN responsible_position_name VARCHAR(100) NULL'
    );

PREPARE semo_position_stmt
FROM
    @semo_position_ddl;

EXECUTE semo_position_stmt;

DEALLOCATE PREPARE semo_position_stmt;

SET
    @semo_position_ddl = IF(
        EXISTS (
            SELECT
                1
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'club_member_position_history'
                AND column_name = 'member_name_snapshot'
        ),
        'SELECT 1',
        'ALTER TABLE club_member_position_history ADD COLUMN member_name_snapshot VARCHAR(100) NULL'
    );

PREPARE semo_position_stmt
FROM
    @semo_position_ddl;

EXECUTE semo_position_stmt;

DEALLOCATE PREPARE semo_position_stmt;

CREATE TABLE IF NOT EXISTS club_position_activity (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    club_position_activity_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_position_id BIGINT NOT NULL,
    assignment_history_id BIGINT NULL,
    actor_club_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    position_name VARCHAR(100) NOT NULL,
    feature_key VARCHAR(50) NOT NULL,
    action_code VARCHAR(100) NOT NULL,
    subject VARCHAR(100) NOT NULL,
    detail_text VARCHAR(500) NOT NULL,
    resource_type VARCHAR(30) NULL,
    resource_id BIGINT NULL,
    resource_version INT NULL,
    todo_item_id BIGINT NULL,
    occurred_at DATETIME(6) NOT NULL,
    INDEX idx_position_activity_feed (club_id, club_position_id, club_position_activity_id),

    CONSTRAINT fk_position_activity_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_position_activity_position FOREIGN KEY (club_position_id) REFERENCES club_position (club_position_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

UPDATE feature_catalog
SET
    navigation_scope = 'USER_AND_ADMIN'
WHERE
    feature_key = 'ROLE_MANAGEMENT';

UPDATE feature_catalog
SET
    navigation_scope = 'ADMIN_ONLY'
WHERE
    feature_key = 'HANDOVER';
