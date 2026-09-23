-- Run in the existing SEMO schema before deploying. No seed or feature toggle.
-- Account-owned private scraps. Source content is referenced, never copied.
CREATE TABLE IF NOT EXISTS personal_scrap_folder (
    folder_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    profile_id BIGINT NOT NULL,
    name VARCHAR(40) NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_scrap_folder_name UNIQUE (profile_id, name),
    CONSTRAINT fk_scrap_folder_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS personal_scrap (
    scrap_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    profile_id BIGINT NOT NULL,
    folder_id BIGINT NULL,
    club_id BIGINT NULL,
    kind VARCHAR(50) NOT NULL,
    resource_id BIGINT NULL,
    title VARCHAR(200) NOT NULL,
    address VARCHAR(500) NOT NULL,
    url VARCHAR(2000) NOT NULL,
    note VARCHAR(3000) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_scrap_source UNIQUE (profile_id, club_id, kind, resource_id),
    CONSTRAINT uk_scrap_request UNIQUE (profile_id, request_key),

    CONSTRAINT fk_scrap_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id),
    CONSTRAINT fk_scrap_folder FOREIGN KEY (folder_id) REFERENCES personal_scrap_folder (folder_id),

    INDEX idx_scrap_folder (profile_id, folder_id, scrap_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
