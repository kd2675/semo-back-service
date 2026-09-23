-- 기존 신청·납부 데이터는 유지하고 모집 상태를 수동 제어한다.
-- 이전 마감 컬럼은 이력 보존용으로 남기되 신규 저장 시 필수 입력하지 않는다.
SET
    @course_recruitment_exists = (
        SELECT
            COUNT(*)
        FROM
            information_schema.COLUMNS
        WHERE
            TABLE_SCHEMA = DATABASE()
            AND TABLE_NAME = 'course_cohort'
            AND COLUMN_NAME = 'recruitment_open'
    );

SET
    @course_recruitment_sql = IF(
        @course_recruitment_exists = 0,
        'ALTER TABLE course_cohort ADD COLUMN recruitment_open BOOLEAN NOT NULL DEFAULT FALSE',
        'SELECT 1'
    );

PREPARE course_recruitment_stmt
FROM
    @course_recruitment_sql;

EXECUTE course_recruitment_stmt;

DEALLOCATE PREPARE course_recruitment_stmt;

UPDATE course_cohort
SET
    recruitment_open = (status_code = 'OPEN')
WHERE
    @course_recruitment_exists = 0;

SET
    @course_deadline_required = (
        SELECT
            COUNT(*)
        FROM
            information_schema.COLUMNS
        WHERE
            TABLE_SCHEMA = DATABASE()
            AND TABLE_NAME = 'course_cohort'
            AND COLUMN_NAME = 'application_ends_at'
            AND IS_NULLABLE = 'NO'
    );

SET
    @course_recruitment_sql = IF(
        @course_deadline_required > 0,
        'ALTER TABLE course_cohort MODIFY COLUMN application_ends_at DATETIME(6) NULL',
        'SELECT 1'
    );

PREPARE course_recruitment_stmt
FROM
    @course_recruitment_sql;

EXECUTE course_recruitment_stmt;

DEALLOCATE PREPARE course_recruitment_stmt;
