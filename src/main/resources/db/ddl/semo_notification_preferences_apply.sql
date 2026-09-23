-- Apply to the existing SEMO schema. No existing rows are modified.
-- Account-wide (scope_club_id = 0) and per-club inbox delivery preferences.
-- Absence of a row means enabled. Does not enable OS push notifications.
CREATE TABLE IF NOT EXISTS profile_notification_preference (
    profile_notification_preference_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    profile_id BIGINT NOT NULL,
    scope_club_id BIGINT NOT NULL DEFAULT 0,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_notification_preference_scope UNIQUE (profile_id, scope_club_id),
    CONSTRAINT fk_notification_preference_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
