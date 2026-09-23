-- Run only in the intended SEMO schema. Additive and repeatable. No seed required.
-- Account-owned trophy selections. No rewards, memberships, activations or existing rows are changed.
CREATE TABLE IF NOT EXISTS personal_showcase (
    profile_id BIGINT NOT NULL PRIMARY KEY,
    featured_challenge_ids VARCHAR(200) NOT NULL DEFAULT '',
    goal_challenge_id VARCHAR(60) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT fk_personal_showcase_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Consent belongs to one application. Absence/empty selection means no activity sharing.
CREATE TABLE IF NOT EXISTS club_join_request_showcase (
    club_join_request_id BIGINT NOT NULL PRIMARY KEY,
    shared_challenge_ids VARCHAR(200) NOT NULL DEFAULT '',
    share_activity_summary TINYINT(1) NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT fk_join_showcase_request FOREIGN KEY (club_join_request_id) REFERENCES club_join_request (club_join_request_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
