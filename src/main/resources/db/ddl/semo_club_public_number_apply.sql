-- Apply only to the selected existing SEMO schema, with application writes stopped.
-- All existing clubs (including private/closed) receive a random 16-digit number.
-- Internal IDs and all existing data references remain unchanged.
-- Re-running fills only missing mappings and never rotates a published 16-digit number.
-- MySQL 8.0.16+. Requires CREATE ROUTINE privileges. Do not run semo_ddl_all.sql on existing data.

-- Public sharing identity, independent of internal club IDs. Never reuse on closure.
CREATE TABLE IF NOT EXISTS club_public_number (
    club_id BIGINT NOT NULL PRIMARY KEY,
    public_number VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,

    CONSTRAINT uk_club_public_number UNIQUE (public_number),
    CONSTRAINT ck_club_public_number CHECK (
        public_number REGEXP '^[0-9]{16}$'
        AND public_number <> '0000000000000000'
    ),
    CONSTRAINT fk_club_public_number_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

DROP PROCEDURE IF EXISTS semo_backfill_club_public_numbers;
DELIMITER $$
CREATE PROCEDURE semo_backfill_club_public_numbers()
BEGIN
    DECLARE finished BOOLEAN DEFAULT FALSE;
    DECLARE target_id BIGINT;
    DECLARE candidate VARCHAR(16);
    DECLARE random_byte INT;
    DECLARE attempts INT;
    DECLARE assigned BOOLEAN;

    DECLARE clubs_without_number CURSOR FOR
        SELECT c.club_id
        FROM club c
        LEFT JOIN club_public_number n ON n.club_id = c.club_id
        WHERE n.club_id IS NULL
        ORDER BY c.club_id;

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET finished = TRUE;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;
    OPEN clubs_without_number;

    club_loop: LOOP
        FETCH clubs_without_number INTO target_id;

        IF finished THEN
            LEAVE club_loop;
        END IF;

        SET attempts = 0;
        SET assigned = FALSE;

        allocation_loop: WHILE NOT assigned DO
            IF attempts >= 32 THEN
                SIGNAL SQLSTATE '45000'
                    SET MESSAGE_TEXT = 'Club number allocation exhausted; no backfill committed';
            END IF;

            SET attempts = attempts + 1;
            SET candidate = '';

            WHILE CHAR_LENGTH(candidate) < 16 DO
                SET random_byte = ORD(RANDOM_BYTES(1));

                -- Rejection sampling avoids modulo bias (250 is divisible by 10).
                IF random_byte < 250 THEN
                    SET candidate = CONCAT(candidate, MOD(random_byte, 10));
                END IF;
            END WHILE;

            IF candidate <> '0000000000000000' THEN
                INSERT INTO club_public_number (club_id, public_number)
                VALUES (target_id, candidate)
                ON DUPLICATE KEY UPDATE club_id = club_id;

                SELECT EXISTS(
                    SELECT 1
                    FROM club_public_number
                    WHERE club_id = target_id
                ) INTO assigned;
            END IF;
        END WHILE allocation_loop;
    END LOOP club_loop;

    CLOSE clubs_without_number;
    COMMIT;
END$$
DELIMITER ;
CALL semo_backfill_club_public_numbers();
DROP PROCEDURE semo_backfill_club_public_numbers;

-- Both counts must be zero before starting the updated backend/frontend.
SELECT COUNT(*) AS missing_club_numbers FROM club c
    LEFT JOIN club_public_number n ON n.club_id=c.club_id WHERE n.club_id IS NULL;
SELECT COUNT(*) AS invalid_club_numbers FROM club_public_number
    WHERE public_number NOT REGEXP '^[0-9]{16}$' OR public_number='0000000000000000';
