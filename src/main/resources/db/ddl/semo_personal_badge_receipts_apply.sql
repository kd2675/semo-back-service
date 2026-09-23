-- Run once during rollout, before enabling the new badge receipt API.
-- Additive: existing badge IDs, criteria, dates and showcase choices remain untouched.
-- Baseline runs only when this migration first creates the receipt table.
SET
    @semo_badge_receipt_first_install = (
        SELECT
            COUNT(*) = 0
        FROM
            information_schema.tables
        WHERE
            table_schema = DATABASE()
            AND table_name = 'personal_badge_receipt'
    );

-- Presentation receipts are separate from immutable badge ownership.
CREATE TABLE IF NOT EXISTS personal_badge_receipt (
    personal_achievement_id BIGINT NOT NULL PRIMARY KEY,
    viewed_at DATETIME(6) NOT NULL,

    CONSTRAINT fk_personal_badge_receipt_award FOREIGN KEY (personal_achievement_id) REFERENCES personal_achievement (personal_achievement_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Existing collections are already owned; avoid announcing the whole historical collection.
INSERT INTO
    personal_badge_receipt (personal_achievement_id, viewed_at)
SELECT
    a.personal_achievement_id,
    CONVERT_TZ(UTC_TIMESTAMP(6), '+00:00', '+09:00')
FROM
    personal_achievement a
    LEFT JOIN personal_badge_receipt r ON r.personal_achievement_id = a.personal_achievement_id
WHERE
    r.personal_achievement_id IS NULL
    AND @semo_badge_receipt_first_install = 1;
