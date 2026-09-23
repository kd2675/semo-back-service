-- App-free guests have no fabricated profile; old applications remain intact.
ALTER TABLE guest_application
MODIFY COLUMN profile_id BIGINT NULL;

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
                AND column_name = 'guest_contact'
        ) = 0,
        'ALTER TABLE guest_application ADD COLUMN guest_contact VARCHAR(100) NULL',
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
    description = '게스트 신청과 승인 결과를 조회합니다.'
WHERE
    permission_key = 'GUEST_VIEW';

UPDATE feature_permission_catalog
SET
    description = '게스트 신청 승인·거절과 신청 정책을 관리합니다.'
WHERE
    permission_key = 'GUEST_MANAGE';
