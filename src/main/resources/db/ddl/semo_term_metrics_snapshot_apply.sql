-- Run once on the selected SEMO schema before deploying the matching backend.
SET
    time_zone = '+09:00';

CREATE TABLE IF NOT EXISTS club_term_metrics_snapshot (
    club_operating_term_id BIGINT PRIMARY KEY,
    todo_count INT NOT NULL,
    schedule_count INT NOT NULL,
    tournament_count INT NOT NULL,
    finance_obligation_count INT NOT NULL,
    finance_request_count INT NOT NULL,
    finance_expense_amount DECIMAL(20, 2) NOT NULL,
    currency_code VARCHAR(3) NOT NULL,
    snapshot_source VARCHAR(20) NOT NULL,
    recorded_at DATETIME NOT NULL,
    criteria_version INT NOT NULL,

    CONSTRAINT fk_club_term_metrics_term FOREIGN KEY (club_operating_term_id) REFERENCES club_operating_term (club_operating_term_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

START TRANSACTION;

-- Existing closed terms did not have a closure snapshot. Preserve today's surviving
-- records once and explicitly label them LEGACY_CAPTURE; never claim these were
-- the values at the historical closed_at time. Existing snapshots are untouched.
INSERT INTO
    club_term_metrics_snapshot (
        club_operating_term_id,
        todo_count,
        schedule_count,
        tournament_count,
        finance_obligation_count,
        finance_request_count,
        finance_expense_amount,
        currency_code,
        snapshot_source,
        recorded_at,
        criteria_version
    )
SELECT
    t.club_operating_term_id,
    (
        SELECT
            LEAST(COUNT(*), 2147483647)
        FROM
            todo_item x
        WHERE
            x.club_id = t.club_id
            AND COALESCE(x.due_at, x.create_date) >= t.start_date
            AND COALESCE(x.due_at, x.create_date) < DATE_ADD(t.end_date, INTERVAL 1 DAY)
    ),
    (
        SELECT
            LEAST(COUNT(*), 2147483647)
        FROM
            club_schedule_event x
        WHERE
            x.club_id = t.club_id
            AND x.event_status <> 'CANCELLED'
            AND x.start_at >= t.start_date
            AND x.start_at < DATE_ADD(t.end_date, INTERVAL 1 DAY)
    ),
    (
        SELECT
            LEAST(COUNT(*), 2147483647)
        FROM
            tournament_record x
        WHERE
            x.club_id = t.club_id
            AND x.deleted = FALSE
            AND x.start_date <= t.end_date
            AND x.end_date >= t.start_date
    ),
    (
        SELECT
            LEAST(COUNT(*), 2147483647)
        FROM
            finance_obligation x
        WHERE
            x.club_id = t.club_id
            AND COALESCE(x.due_at, x.create_date) >= t.start_date
            AND COALESCE(x.due_at, x.create_date) < DATE_ADD(t.end_date, INTERVAL 1 DAY)
    ),
    (
        SELECT
            LEAST(COUNT(*), 2147483647)
        FROM
            finance_request x
        WHERE
            x.club_id = t.club_id
            AND x.create_date >= t.start_date
            AND x.create_date < DATE_ADD(t.end_date, INTERVAL 1 DAY)
    ),
    (
        SELECT
            COALESCE(SUM(x.amount), 0)
        FROM
            finance_expense x
        WHERE
            x.club_id = t.club_id
            AND x.status_code = 'POSTED'
            AND x.spent_at >= t.start_date
            AND x.spent_at < DATE_ADD(t.end_date, INTERVAL 1 DAY)
    ),
    'KRW',
    'LEGACY_CAPTURE',
    CURRENT_TIMESTAMP,
    1
FROM
    club_operating_term t
WHERE
    t.status_code = 'CLOSED'
    AND NOT EXISTS (
        SELECT
            1
        FROM
            club_term_metrics_snapshot s
        WHERE
            s.club_operating_term_id = t.club_operating_term_id
    );

COMMIT;
