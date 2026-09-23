-- Run only in the intended SEMO schema. Additive, repeatable; never run semo_ddl_all.sql on an existing DB.
-- Existing eligible activities are imported by server reconciliation / owner reads.
-- earned_at is the first verified storage time, not an invented historical completion date.
CREATE TABLE IF NOT EXISTS personal_achievement (
    personal_achievement_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    profile_id BIGINT NOT NULL,
    challenge_id VARCHAR(60) NOT NULL,
    title VARCHAR(100) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    reward_type VARCHAR(20) NOT NULL,
    category VARCHAR(30) NOT NULL,
    metric_key VARCHAR(40) NOT NULL,
    earned_value BIGINT NOT NULL,
    target_value BIGINT NOT NULL,
    unit VARCHAR(20) NOT NULL,
    tier INT NOT NULL,
    evidence_label VARCHAR(150) NOT NULL,
    criteria_version INT NOT NULL,
    earned_at DATETIME(6) NOT NULL,

    CONSTRAINT uk_personal_achievement_owner_challenge UNIQUE (profile_id, challenge_id),
    CONSTRAINT fk_personal_achievement_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id),

    CONSTRAINT ck_personal_achievement_threshold CHECK (
        target_value > 0
        AND earned_value >= target_value
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
