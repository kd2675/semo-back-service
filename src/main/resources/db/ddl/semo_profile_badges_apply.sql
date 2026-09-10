-- Explicit public profile badge selection. Safe to repeat; no existing trophies or consent are copied.
CREATE TABLE IF NOT EXISTS personal_profile_badge (
    personal_profile_badge_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    profile_id BIGINT NOT NULL,
    display_order INT NOT NULL,
    challenge_id VARCHAR(60) NOT NULL,
    CONSTRAINT uk_profile_badge_slot UNIQUE (profile_id, display_order),
    CONSTRAINT uk_profile_badge_challenge UNIQUE (profile_id, challenge_id),
    CONSTRAINT ck_profile_badge_slot CHECK (display_order BETWEEN 0 AND 2),
    CONSTRAINT fk_profile_badge_achievement FOREIGN KEY (profile_id, challenge_id)
        REFERENCES personal_achievement(profile_id, challenge_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
