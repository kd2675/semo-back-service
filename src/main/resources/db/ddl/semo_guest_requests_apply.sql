-- Preserve historical session-based rows. New requests do not create or require a session.
ALTER TABLE guest_application
MODIFY COLUMN session_id BIGINT NULL;

SET
    @guest_sql = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'guest_application'
                AND column_name = 'submitted_by_profile_id'
        ) = 0,
        'ALTER TABLE guest_application ADD COLUMN submitted_by_profile_id BIGINT NULL',
        'SELECT 1'
    );

PREPARE guest_stmt
FROM
    @guest_sql;

EXECUTE guest_stmt;

DEALLOCATE PREPARE guest_stmt;

SET
    @guest_sql = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'guest_application'
                AND column_name = 'submitted_by_name'
        ) = 0,
        'ALTER TABLE guest_application ADD COLUMN submitted_by_name VARCHAR(100) NULL',
        'SELECT 1'
    );

PREPARE guest_stmt
FROM
    @guest_sql;

EXECUTE guest_stmt;

DEALLOCATE PREPARE guest_stmt;

SET
    @guest_sql = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'guest_application'
                AND column_name = 'request_key'
        ) = 0,
        'ALTER TABLE guest_application ADD COLUMN request_key VARCHAR(36) NULL',
        'SELECT 1'
    );

PREPARE guest_stmt
FROM
    @guest_sql;

EXECUTE guest_stmt;

DEALLOCATE PREPARE guest_stmt;

SET
    @guest_sql = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'guest_application'
                AND column_name = 'starts_at'
        ) = 0,
        'ALTER TABLE guest_application ADD COLUMN starts_at DATETIME(6) NULL',
        'SELECT 1'
    );

PREPARE guest_stmt
FROM
    @guest_sql;

EXECUTE guest_stmt;

DEALLOCATE PREPARE guest_stmt;

SET
    @guest_sql = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'guest_application'
                AND column_name = 'ends_at'
        ) = 0,
        'ALTER TABLE guest_application ADD COLUMN ends_at DATETIME(6) NULL',
        'SELECT 1'
    );

PREPARE guest_stmt
FROM
    @guest_sql;

EXECUTE guest_stmt;

DEALLOCATE PREPARE guest_stmt;

SET
    @guest_sql = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'guest_application'
                AND column_name = 'meeting_guide'
        ) = 0,
        'ALTER TABLE guest_application ADD COLUMN meeting_guide VARCHAR(2000) NULL',
        'SELECT 1'
    );

PREPARE guest_stmt
FROM
    @guest_sql;

EXECUTE guest_stmt;

DEALLOCATE PREPARE guest_stmt;

SET
    @guest_sql = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.statistics
            WHERE
                table_schema = DATABASE()
                AND table_name = 'guest_application'
                AND index_name = 'uk_guest_request_key'
        ) = 0,
        'ALTER TABLE guest_application ADD UNIQUE KEY uk_guest_request_key (club_id,request_key)',
        'SELECT 1'
    );

PREPARE guest_stmt
FROM
    @guest_sql;

EXECUTE guest_stmt;

DEALLOCATE PREPARE guest_stmt;

SET
    @guest_sql = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'guest_application'
                AND column_name = 'event_id'
        ) = 0,
        'ALTER TABLE guest_application ADD COLUMN event_id BIGINT NULL',
        'SELECT 1'
    );

PREPARE guest_stmt
FROM
    @guest_sql;

EXECUTE guest_stmt;

DEALLOCATE PREPARE guest_stmt;

SET
    @guest_sql = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'guest_application'
                AND column_name = 'event_title'
        ) = 0,
        'ALTER TABLE guest_application ADD COLUMN event_title VARCHAR(200) NULL',
        'SELECT 1'
    );

PREPARE guest_stmt
FROM
    @guest_sql;

EXECUTE guest_stmt;

DEALLOCATE PREPARE guest_stmt;

SET
    @guest_sql = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.columns
            WHERE
                table_schema = DATABASE()
                AND table_name = 'club_schedule_event'
                AND column_name = 'guest_applications_enabled'
        ) = 0,
        'ALTER TABLE club_schedule_event ADD COLUMN guest_applications_enabled TINYINT(1) NOT NULL DEFAULT 0',
        'SELECT 1'
    );

PREPARE guest_stmt
FROM
    @guest_sql;

EXECUTE guest_stmt;

DEALLOCATE PREPARE guest_stmt;

UPDATE feature_catalog
SET
    description = '앱 사용자·미사용자의 게스트 신청을 검토하고 승인합니다.'
WHERE
    feature_key = 'GUEST_VISIT';

UPDATE feature_permission_catalog
SET
    description = '게스트 신청 승인·거절과 신청 정책을 관리합니다.'
WHERE
    permission_key = 'GUEST_MANAGE';
