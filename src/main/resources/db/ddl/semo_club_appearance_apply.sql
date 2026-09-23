-- Additive migration for an existing SEMO database. No club data or feature settings are changed.
-- Apply before starting the backend with Hibernate schema validation. Existing clubs use base-semo/revision 0.
CREATE TABLE IF NOT EXISTS club_appearance (
    club_id BIGINT NOT NULL PRIMARY KEY,
    theme_key VARCHAR(60) NOT NULL DEFAULT 'base-semo',
    revision BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT fk_club_appearance_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
