-- Additive, repeatable install only. Never runs the destructive full schema.
CREATE TABLE IF NOT EXISTS document_record (
    document_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    draft_title VARCHAR(200) NOT NULL,
    draft_content TEXT NOT NULL,
    draft_reference_url VARCHAR(1000),
    published_title VARCHAR(200),
    published_version INT NOT NULL DEFAULT 0,
    draft_pending BOOLEAN NOT NULL DEFAULT TRUE,
    created_by_club_profile_id BIGINT NOT NULL,
    updated_by_club_profile_id BIGINT NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (document_id),
    UNIQUE KEY uk_document_club (document_id, club_id),
    KEY idx_document_feed (club_id, status_code, document_id),
    KEY idx_document_drafts (club_id, draft_pending, status_code),

    CONSTRAINT fk_document_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_document_creator FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_document_editor FOREIGN KEY (updated_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS document_version (
    document_version_id BIGINT NOT NULL AUTO_INCREMENT,
    document_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    version_number INT NOT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    reference_url VARCHAR(1000),
    published_by_club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (document_version_id),
    UNIQUE KEY uk_document_version_number (document_id, version_number),

    CONSTRAINT fk_document_version_document FOREIGN KEY (document_id, club_id) REFERENCES document_record (document_id, club_id),
    CONSTRAINT fk_document_version_publisher FOREIGN KEY (published_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS lost_found_item (
    item_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    found_by_club_profile_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    found_place VARCHAR(200) NOT NULL,
    found_date DATE NOT NULL,
    status_code VARCHAR(30) NOT NULL,
    approved_claimant_club_profile_id BIGINT,
    closure_reason VARCHAR(1000),
    handled_by_club_profile_id BIGINT,
    handed_over_at DATETIME,
    revision BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (item_id),
    UNIQUE KEY uk_lost_found_item_club (item_id, club_id),
    KEY idx_lost_found_feed (club_id, status_code, item_id),

    CONSTRAINT fk_lost_found_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_lost_found_finder FOREIGN KEY (found_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_lost_found_owner FOREIGN KEY (approved_claimant_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_lost_found_operator FOREIGN KEY (handled_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS lost_found_claim (
    claim_id BIGINT NOT NULL AUTO_INCREMENT,
    item_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    claimant_club_profile_id BIGINT NOT NULL,
    evidence TEXT NOT NULL,
    contact_hint VARCHAR(200) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    review_note VARCHAR(1000),
    reviewed_by_club_profile_id BIGINT,
    reviewed_at DATETIME,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (claim_id),
    UNIQUE KEY uk_lost_found_claimant (item_id, claimant_club_profile_id),
    KEY idx_lost_found_claim_queue (club_id, status_code, claim_id),
    KEY idx_lost_found_my_claim (club_id, claimant_club_profile_id, claim_id),

    CONSTRAINT fk_lost_found_claim_item FOREIGN KEY (item_id, club_id) REFERENCES lost_found_item (item_id, club_id),
    CONSTRAINT fk_lost_found_claimant FOREIGN KEY (claimant_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_lost_found_reviewer FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
