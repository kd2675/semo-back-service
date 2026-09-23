-- Additive activity album schema. Existing photos and attachments remain unchanged.
CREATE TABLE IF NOT EXISTS activity_album (
    album_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(5000) NOT NULL,
    activity_date DATE,
    source_notice_id BIGINT,
    status_code VARCHAR(20) NOT NULL,
    cover_photo_id BIGINT,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_activity_album_request (club_id, request_key),
    INDEX ix_activity_album_club (club_id, status_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS album_photo (
    created_by_profile_id BIGINT NOT NULL,
    photo_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    album_id BIGINT NOT NULL,
    owner_profile_id BIGINT NOT NULL,
    owner_name VARCHAR(100) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    caption VARCHAR(1000) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    source_notice_id BIGINT,
    source_file_name VARCHAR(255),
    deletion_requested BOOLEAN NOT NULL,
    review_reason VARCHAR(1000) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_album_photo_request (club_id, request_key),

    CONSTRAINT fk_album_photo_album FOREIGN KEY (album_id) REFERENCES activity_album (album_id),

    INDEX ix_album_photo_club (club_id, album_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS album_audit (
    audit_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    album_id BIGINT NOT NULL,
    photo_id BIGINT,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    action_code VARCHAR(40) NOT NULL,
    detail VARCHAR(1000) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    CONSTRAINT fk_album_audit_album FOREIGN KEY (album_id) REFERENCES activity_album (album_id),

    INDEX ix_album_audit_club (club_id, album_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
