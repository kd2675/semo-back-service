-- Public contact is opt-in; never copy existing private contact/bank data.
SET
    @course_directory_ddl = IF(
        (
            SELECT
                COUNT(*)
            FROM
                information_schema.COLUMNS
            WHERE
                TABLE_SCHEMA = DATABASE()
                AND TABLE_NAME = 'course_instructor'
                AND COLUMN_NAME = 'public_contact_text'
        ) = 0,
        'ALTER TABLE course_instructor ADD COLUMN public_contact_text VARCHAR(200) NOT NULL DEFAULT "" AFTER introduction',
        'SELECT 1'
    );

PREPARE course_directory_stmt
FROM
    @course_directory_ddl;

EXECUTE course_directory_stmt;

DEALLOCATE PREPARE course_directory_stmt;
