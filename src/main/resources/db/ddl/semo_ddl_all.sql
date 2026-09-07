-- Semo service schema
-- Generated: 2026-03-12

DROP SCHEMA IF EXISTS SEMO;
CREATE SCHEMA SEMO;
USE SEMO;

-- ============================================================
-- User-domain only
-- user_key comes from auth; profile_id is the local identifier used here.
-- Club/activity/feed domains expand from this profile mapping.
-- ============================================================
CREATE TABLE IF NOT EXISTS profile_user (
    profile_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_key VARCHAR(64) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    tagline VARCHAR(255) NULL,
    profile_color VARCHAR(20) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_profile_user_user_key UNIQUE (user_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_profile_user_display_name
    ON profile_user (display_name);

-- Private menu snapshots, shared across clubs owned/managed by the same account.
-- feature_keys stores ordered, validated uppercase identifiers only (comma separated).
CREATE TABLE IF NOT EXISTS menu_preset (
    menu_preset_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    profile_id BIGINT NOT NULL,
    name VARCHAR(40) NOT NULL,
    feature_keys VARCHAR(4096) NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_menu_preset_profile_name UNIQUE (profile_id, name),
    CONSTRAINT fk_menu_preset_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============================================================
-- Club root
-- ============================================================
CREATE TABLE IF NOT EXISTS club (
    club_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    summary VARCHAR(255) NULL,
    description VARCHAR(2000) NULL,
    category_key VARCHAR(40) NULL,
    activity_category VARCHAR(30) NULL,
    affiliation_type VARCHAR(30) NULL,
    visibility_status VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
    membership_policy VARCHAR(20) NOT NULL DEFAULT 'APPROVAL',
    region_scope VARCHAR(20) NOT NULL DEFAULT 'NATIONWIDE',
    region_depth1_code VARCHAR(10) NULL,
    region_depth2_code VARCHAR(10) NULL,
    region_depth1_name VARCHAR(60) NULL,
    region_depth2_name VARCHAR(60) NULL,
    region_label VARCHAR(140) NOT NULL DEFAULT '전국',
    image_file_name VARCHAR(255) NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_category_active
    ON club (category_key, active, club_id);

-- Shared visual setting, independent of club classification and account menu presets.
CREATE TABLE IF NOT EXISTS club_appearance (
    club_id BIGINT NOT NULL PRIMARY KEY,
    theme_key VARCHAR(60) NOT NULL DEFAULT 'base-semo',
    revision BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_club_appearance_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================
-- Mandatory club growth core
-- Created with every club. This is an always-on projection, not a
-- feature activation. Tier is permanent; axis scores are recalculated
-- from canonical club records under a versioned policy.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_growth_core (
    club_id BIGINT PRIMARY KEY,
    tier_level INT NOT NULL DEFAULT 0,
    together_score BIGINT NOT NULL DEFAULT 0,
    operations_score BIGINT NOT NULL DEFAULT 0,
    continuity_score BIGINT NOT NULL DEFAULT 0,
    recent_activity_count INT NOT NULL DEFAULT 0,
    policy_version INT NOT NULL DEFAULT 1,
    last_projected_at DATETIME(6) NULL,
    tier_changed_at DATETIME(6) NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,
    CONSTRAINT fk_club_growth_core_club
        FOREIGN KEY (club_id) REFERENCES club(club_id) ON DELETE CASCADE,
    CONSTRAINT chk_club_growth_core_tier
        CHECK (tier_level BETWEEN 0 AND 6),
    CONSTRAINT chk_club_growth_core_scores
        CHECK (together_score >= 0 AND operations_score >= 0 AND continuity_score >= 0),
    INDEX idx_club_growth_core_stale (last_projected_at, club_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS club_activity_tag (
    club_activity_tag_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    tag_key VARCHAR(30) NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_activity_tag UNIQUE (club_id, tag_key),
    CONSTRAINT fk_club_activity_tag_club FOREIGN KEY (club_id) REFERENCES club(club_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_activity_tag_club
    ON club_activity_tag (club_id, tag_key);

-- ============================================================
-- Club feature catalog / activation
-- Features are globally catalogued and enabled per club.
-- User more/admin more menus expand from these rows.
-- ============================================================
CREATE TABLE IF NOT EXISTS feature_catalog (
    feature_key VARCHAR(50) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    icon_name VARCHAR(50) NOT NULL,
    navigation_scope VARCHAR(20) NOT NULL DEFAULT 'USER_AND_ADMIN',
    active TINYINT(1) NOT NULL DEFAULT 1,
    sort_order INT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS feature_activation (
    feature_activation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    feature_key VARCHAR(50) NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 0,
    sort_order INT NOT NULL DEFAULT 0,
    enabled_by_club_profile_id BIGINT NULL,
    enabled_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_feature_activation_key UNIQUE (club_id, feature_key),
    CONSTRAINT fk_feature_activation_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_feature_activation_catalog FOREIGN KEY (feature_key) REFERENCES feature_catalog(feature_key),
    CONSTRAINT fk_feature_activation_enabled_by FOREIGN KEY (enabled_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_feature_activation_enabled
    ON feature_activation (club_id, enabled, feature_key);

CREATE TABLE IF NOT EXISTS club_more_preference (
    club_more_preference_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    feature_key VARCHAR(50) NOT NULL,
    favorite TINYINT(1) NOT NULL DEFAULT 0,
    last_used_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_more_preference UNIQUE (club_id, club_profile_id, feature_key),
    CONSTRAINT fk_club_more_preference_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_more_preference_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_more_preference_feature FOREIGN KEY (feature_key) REFERENCES feature_catalog(feature_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_more_preference_recent
    ON club_more_preference (club_id, club_profile_id, last_used_at, favorite);

CREATE TABLE IF NOT EXISTS feature_permission_catalog (
    permission_key VARCHAR(80) PRIMARY KEY,
    feature_key VARCHAR(50) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    ownership_scope VARCHAR(20) NOT NULL DEFAULT 'CLUB',
    active TINYINT(1) NOT NULL DEFAULT 1,
    sort_order INT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_feature_permission_catalog_feature FOREIGN KEY (feature_key) REFERENCES feature_catalog(feature_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_feature_permission_catalog_feature
    ON feature_permission_catalog (feature_key, active, sort_order);

CREATE TABLE IF NOT EXISTS club_position (
    club_position_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    position_code VARCHAR(50) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    icon_name VARCHAR(50) NULL,
    color_hex VARCHAR(20) NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_by_club_profile_id BIGINT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_position_code UNIQUE (club_id, position_code),
    CONSTRAINT fk_club_position_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_position_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_position_club_active
    ON club_position (club_id, active, display_name);

CREATE TABLE IF NOT EXISTS club_position_permission (
    club_position_permission_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_position_id BIGINT NOT NULL,
    permission_key VARCHAR(80) NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_position_permission UNIQUE (club_position_id, permission_key),
    CONSTRAINT fk_club_position_permission_position FOREIGN KEY (club_position_id) REFERENCES club_position(club_position_id),
    CONSTRAINT fk_club_position_permission_catalog FOREIGN KEY (permission_key) REFERENCES feature_permission_catalog(permission_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_position_permission_position
    ON club_position_permission (club_position_id, permission_key);

CREATE TABLE IF NOT EXISTS club_position_feature_grant (
    club_position_feature_grant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_position_id BIGINT NOT NULL,
    feature_key VARCHAR(50) NOT NULL,
    access_level VARCHAR(20) NOT NULL,
    policy_version INT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_position_feature_grant UNIQUE (club_position_id, feature_key),
    CONSTRAINT fk_club_position_feature_grant_position FOREIGN KEY (club_position_id) REFERENCES club_position(club_position_id),
    CONSTRAINT fk_club_position_feature_grant_feature FOREIGN KEY (feature_key) REFERENCES feature_catalog(feature_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS club_position_sensitive_grant (
    club_position_sensitive_grant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_position_id BIGINT NOT NULL,
    permission_key VARCHAR(80) NOT NULL,
    granted_by_club_profile_id BIGINT NULL,
    granted_at DATETIME NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_position_sensitive_grant UNIQUE (club_position_id, permission_key),
    CONSTRAINT fk_club_position_sensitive_grant_position FOREIGN KEY (club_position_id) REFERENCES club_position(club_position_id),
    CONSTRAINT fk_club_position_sensitive_grant_permission FOREIGN KEY (permission_key) REFERENCES feature_permission_catalog(permission_key),
    CONSTRAINT fk_club_position_sensitive_grant_granted_by FOREIGN KEY (granted_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS club_member_position (
    club_member_position_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_member_id BIGINT NOT NULL,
    club_position_id BIGINT NOT NULL,
    assigned_by_club_profile_id BIGINT NULL,
    assigned_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_member_position UNIQUE (club_member_id, club_position_id),
    CONSTRAINT fk_club_member_position_member FOREIGN KEY (club_member_id) REFERENCES club_member(club_member_id),
    CONSTRAINT fk_club_member_position_position FOREIGN KEY (club_position_id) REFERENCES club_position(club_position_id),
    CONSTRAINT fk_club_member_position_assigned_by FOREIGN KEY (assigned_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_member_position_member
    ON club_member_position (club_member_id, club_position_id);

CREATE TABLE IF NOT EXISTS club_member_position_history (
    club_member_position_history_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_member_id BIGINT NOT NULL,
    club_profile_id BIGINT NULL,
    club_position_id BIGINT NOT NULL,
    position_code_snapshot VARCHAR(50) NOT NULL,
    position_display_name_snapshot VARCHAR(100) NOT NULL,
    started_at DATETIME(6) NOT NULL,
    ended_at DATETIME(6) NULL,
    assigned_by_club_profile_id BIGINT NULL,
    ended_by_club_profile_id BIGINT NULL,
    deleted TINYINT(1) NOT NULL DEFAULT 0,
    deleted_by_club_profile_id BIGINT NULL,
    deleted_at DATETIME NULL,
    delete_reason VARCHAR(500) NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,
    CONSTRAINT fk_club_member_position_history_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_member_position_history_member FOREIGN KEY (club_member_id) REFERENCES club_member(club_member_id),
    CONSTRAINT fk_club_member_position_history_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_member_position_history_assigned_by FOREIGN KEY (assigned_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_member_position_history_ended_by FOREIGN KEY (ended_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_member_position_history_deleted_by FOREIGN KEY (deleted_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_member_position_history_member
    ON club_member_position_history (club_id, club_member_id, deleted, started_at, ended_at);

CREATE INDEX idx_club_member_position_history_position
    ON club_member_position_history (club_id, club_position_id, deleted, started_at, ended_at);

-- ============================================================
-- Club membership / role
-- USER joins club through this table.
-- One profile can have at most one current membership row per club.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_member (
    club_member_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    profile_id BIGINT NOT NULL,
    role_code VARCHAR(20) NOT NULL DEFAULT 'MEMBER',
    membership_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    join_message VARCHAR(500) NULL,
    invited_by_profile_id BIGINT NULL,
    joined_at DATETIME NULL,
    last_activity_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_member_club_profile UNIQUE (club_id, profile_id),
    CONSTRAINT fk_club_member_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_member_profile FOREIGN KEY (profile_id) REFERENCES profile_user(profile_id),
    CONSTRAINT fk_club_member_invited_by FOREIGN KEY (invited_by_profile_id) REFERENCES profile_user(profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_member_profile_status
    ON club_member (profile_id, membership_status);

CREATE INDEX idx_club_member_club_role
    ON club_member (club_id, role_code, membership_status);

-- ============================================================
-- Club profile
-- Club-scoped identity/profile data lives here.
-- App profile (profile_user) stays global; club activity views can expand from
-- profile_user -> club_member -> club_profile.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_profile (
    club_profile_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_member_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    tagline VARCHAR(255) NULL,
    intro_text VARCHAR(1000) NULL,
    avatar_file_name VARCHAR(255) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_profile_member UNIQUE (club_member_id),
    CONSTRAINT fk_club_profile_member FOREIGN KEY (club_member_id) REFERENCES club_member(club_member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_profile_display_name
    ON club_profile (display_name);

-- Active and dormant memberships must already have a club-scoped profile before
-- read APIs are served. This idempotent backfill repairs rows created by older
-- versions that provisioned club_profile lazily during a GET request.
INSERT INTO club_profile (
    club_member_id,
    display_name,
    tagline,
    intro_text,
    avatar_file_name,
    create_date,
    update_date
)
SELECT
    cm.club_member_id,
    COALESCE(NULLIF(TRIM(pu.display_name), ''), 'SEMO Member'),
    NULLIF(TRIM(pu.tagline), ''),
    NULL,
    NULL,
    NOW(),
    NOW()
FROM club_member cm
JOIN profile_user pu
    ON pu.profile_id = cm.profile_id
LEFT JOIN club_profile cp
    ON cp.club_member_id = cm.club_member_id
WHERE cm.membership_status IN ('ACTIVE', 'DORMANT')
  AND cp.club_profile_id IS NULL;

CREATE TABLE IF NOT EXISTS member_directory_setting (
    member_directory_setting_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    show_positions TINYINT(1) NOT NULL DEFAULT 1,
    show_tagline TINYINT(1) NOT NULL DEFAULT 1,
    show_recent_activity TINYINT(1) NOT NULL DEFAULT 1,
    updated_by_club_profile_id BIGINT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_member_directory_setting_club UNIQUE (club_id),
    CONSTRAINT fk_member_directory_setting_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_member_directory_setting_updated_by FOREIGN KEY (updated_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS club_feedback (
    feedback_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    submitter_club_profile_id BIGINT NOT NULL,
    feedback_type VARCHAR(40) NOT NULL,
    visibility_scope VARCHAR(20) NOT NULL DEFAULT 'PRIVATE',
    status_code VARCHAR(20) NOT NULL DEFAULT 'RECEIVED',
    anonymous TINYINT(1) NOT NULL DEFAULT 0,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    admin_answer TEXT NULL,
    answered_by_club_profile_id BIGINT NULL,
    answered_at DATETIME NULL,
    deleted TINYINT(1) NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_club_feedback_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_feedback_submitter FOREIGN KEY (submitter_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_feedback_answered_by FOREIGN KEY (answered_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_feedback_feed
    ON club_feedback (club_id, deleted, visibility_scope, status_code, create_date, feedback_id);

CREATE INDEX idx_club_feedback_submitter
    ON club_feedback (club_id, submitter_club_profile_id, deleted, create_date, feedback_id);

CREATE TABLE IF NOT EXISTS todo_item (
    todo_item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    assigned_club_profile_id BIGINT NULL,
    assigned_by_club_profile_id BIGINT NULL,
    todo_type VARCHAR(30) NOT NULL,
    assignment_mode VARCHAR(30) NOT NULL DEFAULT 'DIRECT_ASSIGN',
    status_code VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    priority_code VARCHAR(20) NOT NULL DEFAULT 'NORMAL',
    recruitment_capacity INT NOT NULL DEFAULT 1,
    title VARCHAR(150) NOT NULL,
    description VARCHAR(2000) NULL,
    due_at DATETIME NULL,
    work_start_at DATETIME NULL,
    work_end_at DATETIME NULL,
    linked_schedule_event_id BIGINT NULL,
    linked_decision_record_id BIGINT NULL,
    recurrence_frequency VARCHAR(20) NOT NULL DEFAULT 'NONE',
    recurrence_interval INT NOT NULL DEFAULT 1,
    recurrence_end_date DATE NULL,
    recurrence_source_todo_item_id BIGINT NULL,
    completed_by_club_profile_id BIGINT NULL,
    completed_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_todo_item_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_todo_item_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_todo_item_assigned_profile FOREIGN KEY (assigned_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_todo_item_assigned_by FOREIGN KEY (assigned_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_todo_item_completed_by FOREIGN KEY (completed_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT uk_todo_item_recurrence_source UNIQUE (recurrence_source_todo_item_id),
    CONSTRAINT fk_todo_item_recurrence_source FOREIGN KEY (recurrence_source_todo_item_id) REFERENCES todo_item(todo_item_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_todo_item_status
    ON todo_item (club_id, status_code, due_at, todo_item_id);

CREATE INDEX idx_todo_item_assignment
    ON todo_item (club_id, assignment_mode, status_code, todo_item_id);

CREATE INDEX idx_todo_item_priority
    ON todo_item (club_id, status_code, priority_code, due_at, todo_item_id);

CREATE INDEX idx_todo_item_recurrence
    ON todo_item (club_id, recurrence_frequency, recurrence_end_date, todo_item_id);

CREATE TABLE IF NOT EXISTS todo_item_assignee (
    todo_item_assignee_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    todo_item_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    assigned_by_club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_todo_item_assignee UNIQUE (todo_item_id, club_profile_id),
    CONSTRAINT fk_todo_item_assignee_todo FOREIGN KEY (todo_item_id) REFERENCES todo_item(todo_item_id),
    CONSTRAINT fk_todo_item_assignee_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_todo_item_assignee_actor FOREIGN KEY (assigned_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_todo_item_assignee_profile
    ON todo_item_assignee (club_profile_id, todo_item_id);

CREATE TABLE IF NOT EXISTS todo_checklist_item (
    todo_checklist_item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    todo_item_id BIGINT NOT NULL,
    content VARCHAR(300) NOT NULL,
    sort_order INT NOT NULL,
    completed TINYINT(1) NOT NULL DEFAULT 0,
    completed_by_club_profile_id BIGINT NULL,
    completed_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_todo_checklist_item_todo FOREIGN KEY (todo_item_id) REFERENCES todo_item(todo_item_id),
    CONSTRAINT fk_todo_checklist_item_completed_by FOREIGN KEY (completed_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_todo_checklist_item_order
    ON todo_checklist_item (todo_item_id, sort_order, todo_checklist_item_id);

CREATE TABLE IF NOT EXISTS todo_comment (
    todo_comment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    todo_item_id BIGINT NOT NULL,
    author_club_profile_id BIGINT NOT NULL,
    content VARCHAR(2000) NOT NULL,
    deleted TINYINT(1) NOT NULL DEFAULT 0,
    deleted_by_club_profile_id BIGINT NULL,
    deleted_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_todo_comment_todo FOREIGN KEY (todo_item_id) REFERENCES todo_item(todo_item_id),
    CONSTRAINT fk_todo_comment_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_todo_comment_deleted_by FOREIGN KEY (deleted_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_todo_comment_feed
    ON todo_comment (todo_item_id, deleted, create_date, todo_comment_id);

CREATE TABLE IF NOT EXISTS todo_item_application (
    todo_item_application_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    todo_item_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    application_status VARCHAR(20) NOT NULL DEFAULT 'APPLIED',
    application_note VARCHAR(500) NULL,
    review_note VARCHAR(500) NULL,
    reviewed_by_club_profile_id BIGINT NULL,
    reviewed_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_todo_item_application UNIQUE (todo_item_id, club_profile_id),
    CONSTRAINT fk_todo_item_application_todo FOREIGN KEY (todo_item_id) REFERENCES todo_item(todo_item_id),
    CONSTRAINT fk_todo_item_application_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_todo_item_application_reviewed_by FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_todo_item_application_status
    ON todo_item_application (todo_item_id, application_status, create_date, todo_item_application_id);

CREATE INDEX idx_todo_item_application_profile
    ON todo_item_application (club_profile_id, application_status, create_date, todo_item_application_id);

-- ============================================================
-- Join request
-- Supports recommendation/join flows before membership is approved.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_join_request (
    club_join_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    profile_id BIGINT NOT NULL,
    request_message VARCHAR(500) NULL,
    request_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reviewed_by_profile_id BIGINT NULL,
    reviewed_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_join_request_club_profile UNIQUE (club_id, profile_id),
    CONSTRAINT fk_club_join_request_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_join_request_profile FOREIGN KEY (profile_id) REFERENCES profile_user(profile_id),
    CONSTRAINT fk_club_join_request_reviewed_by FOREIGN KEY (reviewed_by_profile_id) REFERENCES profile_user(profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_join_request_status
    ON club_join_request (club_id, request_status, create_date);

-- ============================================================
-- Notice board
-- Club activity records are club-profile scoped.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_notice (
    notice_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    author_club_profile_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    image_file_name VARCHAR(255) NULL,
    location_label VARCHAR(200) NULL,
    schedule_at DATETIME NULL,
    schedule_end_at DATETIME NULL,
    schedule_time_enabled TINYINT(1) NOT NULL DEFAULT 1,
    shared_to_board TINYINT(1) NOT NULL DEFAULT 1,
    shared_to_calendar TINYINT(1) NOT NULL DEFAULT 0,
    pinned TINYINT(1) NOT NULL DEFAULT 0,
    published_at DATETIME NOT NULL,
    deleted TINYINT(1) NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_club_notice_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_notice_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_notice_feed
    ON club_notice (club_id, deleted, published_at);

CREATE INDEX idx_club_notice_pinned
    ON club_notice (club_id, deleted, pinned, published_at, notice_id);

CREATE INDEX idx_club_notice_schedule
    ON club_notice (club_id, schedule_at, deleted);

CREATE TABLE IF NOT EXISTS club_board_item (
    board_item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    content_type VARCHAR(30) NOT NULL,
    content_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_board_item UNIQUE (club_id, content_type, content_id),
    CONSTRAINT fk_club_board_item_club FOREIGN KEY (club_id) REFERENCES club(club_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_board_item_feed
    ON club_board_item (club_id, content_type, content_id);

CREATE TABLE IF NOT EXISTS club_calendar_item (
    calendar_item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    content_type VARCHAR(30) NOT NULL,
    content_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_calendar_item UNIQUE (club_id, content_type, content_id),
    CONSTRAINT fk_club_calendar_item_club FOREIGN KEY (club_id) REFERENCES club(club_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_calendar_item_feed
    ON club_calendar_item (club_id, content_type, content_id);

CREATE TABLE IF NOT EXISTS club_board_item_read (
    club_board_item_read_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    board_item_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    first_read_at DATETIME NOT NULL,
    last_read_at DATETIME NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_board_item_read UNIQUE (board_item_id, club_profile_id),
    CONSTRAINT fk_club_board_item_read_item FOREIGN KEY (board_item_id) REFERENCES club_board_item(board_item_id),
    CONSTRAINT fk_club_board_item_read_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_board_item_read_item
    ON club_board_item_read (board_item_id, club_profile_id);

-- ============================================================
-- Tournament
-- Tournament data is club-scoped.
-- ============================================================
CREATE TABLE IF NOT EXISTS tournament_record (
    tournament_record_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    author_club_profile_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    summary_text VARCHAR(500) NULL,
    detail_text TEXT NULL,
    tournament_status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    approval_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reviewed_by_club_profile_id BIGINT NULL,
    reviewed_at DATETIME NULL,
    rejection_reason VARCHAR(500) NULL,
    application_start_at DATETIME NOT NULL,
    application_end_at DATETIME NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    location_label VARCHAR(200) NULL,
    match_format VARCHAR(20) NOT NULL DEFAULT 'SINGLE',
    team_member_limit INT NULL,
    participant_limit INT NULL,
    fee_required TINYINT(1) NOT NULL DEFAULT 0,
    fee_amount INT NULL,
    fee_currency_code VARCHAR(10) NOT NULL DEFAULT 'KRW',
    shared_to_board TINYINT(1) NOT NULL DEFAULT 0,
    shared_to_calendar TINYINT(1) NOT NULL DEFAULT 0,
    pinned TINYINT(1) NOT NULL DEFAULT 0,
    cancelled_at DATETIME NULL,
    cancel_reason VARCHAR(500) NULL,
    deleted TINYINT(1) NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_tournament_record_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_tournament_record_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_tournament_record_reviewed_by FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_tournament_record_home
    ON tournament_record (club_id, deleted, pinned, start_date, tournament_record_id);

CREATE INDEX idx_tournament_record_calendar
    ON tournament_record (club_id, deleted, start_date, end_date);

CREATE INDEX idx_tournament_record_approval
    ON tournament_record (club_id, deleted, approval_status, create_date);

CREATE TABLE IF NOT EXISTS tournament_application (
    tournament_application_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tournament_record_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    application_status VARCHAR(20) NOT NULL DEFAULT 'APPLIED',
    application_note VARCHAR(500) NULL,
    team_name VARCHAR(100) NULL,
    waitlist_position INT NULL,
    finance_payment_id BIGINT NULL,
    checked_in_at DATETIME NULL,
    checked_in_by_club_profile_id BIGINT NULL,
    placement INT NULL,
    result_note VARCHAR(1000) NULL,
    reviewed_by_club_profile_id BIGINT NULL,
    reviewed_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_tournament_application UNIQUE (tournament_record_id, club_profile_id),
    CONSTRAINT fk_tournament_application_tournament FOREIGN KEY (tournament_record_id) REFERENCES tournament_record(tournament_record_id),
    CONSTRAINT fk_tournament_application_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_tournament_application_reviewed_by FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_tournament_application_checked_in_by FOREIGN KEY (checked_in_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT uk_tournament_application_finance_payment UNIQUE (finance_payment_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_tournament_application_status
    ON tournament_application (tournament_record_id, application_status, create_date);

CREATE INDEX idx_tournament_application_waitlist
    ON tournament_application (tournament_record_id, application_status, waitlist_position, tournament_application_id);

CREATE TABLE IF NOT EXISTS tournament_roster_member (
    tournament_roster_member_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tournament_application_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    roster_role_code VARCHAR(20) NOT NULL DEFAULT 'MEMBER',
    sort_order INT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_tournament_roster_application_profile UNIQUE (tournament_application_id, club_profile_id),
    CONSTRAINT fk_tournament_roster_application FOREIGN KEY (tournament_application_id) REFERENCES tournament_application(tournament_application_id),
    CONSTRAINT fk_tournament_roster_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id),
    KEY idx_tournament_roster_application (tournament_application_id, sort_order, tournament_roster_member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS tournament_schedule_slot (
    tournament_schedule_slot_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tournament_record_id BIGINT NOT NULL,
    title VARCHAR(150) NOT NULL,
    court_label VARCHAR(100) NULL,
    start_at DATETIME NOT NULL,
    end_at DATETIME NOT NULL,
    note VARCHAR(500) NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_tournament_schedule_tournament FOREIGN KEY (tournament_record_id) REFERENCES tournament_record(tournament_record_id),
    CONSTRAINT fk_tournament_schedule_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    KEY idx_tournament_schedule_time (tournament_record_id, start_at, tournament_schedule_slot_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============================================================
-- Bracket
-- User-created bracket drafts can optionally import approved tournament
-- participants, then submit for admin approval.
-- ============================================================
CREATE TABLE IF NOT EXISTS bracket_record (
    bracket_record_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    author_club_profile_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    summary_text VARCHAR(500) NULL,
    bracket_type VARCHAR(30) NOT NULL DEFAULT 'SINGLE_ELIMINATION',
    participant_type VARCHAR(20) NOT NULL DEFAULT 'MEMBER',
    source_type VARCHAR(20) NOT NULL DEFAULT 'DIRECT',
    source_tournament_record_id BIGINT NULL,
    approval_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    reviewed_by_club_profile_id BIGINT NULL,
    reviewed_at DATETIME NULL,
    rejection_reason VARCHAR(500) NULL,
    participant_count INT NOT NULL DEFAULT 0,
    deleted TINYINT(1) NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_bracket_record_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_bracket_record_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_bracket_record_reviewed_by FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_bracket_record_tournament FOREIGN KEY (source_tournament_record_id) REFERENCES tournament_record(tournament_record_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_bracket_record_approval
    ON bracket_record (club_id, deleted, approval_status, create_date);

CREATE INDEX idx_bracket_record_author
    ON bracket_record (club_id, author_club_profile_id, deleted, create_date);

CREATE TABLE IF NOT EXISTS bracket_participant (
    bracket_participant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    bracket_record_id BIGINT NOT NULL,
    seed_number INT NOT NULL,
    club_profile_id BIGINT NULL,
    display_name VARCHAR(100) NOT NULL,
    participant_role VARCHAR(20) NOT NULL DEFAULT 'PLAYER',
    entry_source_type VARCHAR(20) NOT NULL DEFAULT 'DIRECT',
    source_tournament_application_id BIGINT NULL,
    guest_entry TINYINT(1) NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_bracket_participant_seed UNIQUE (bracket_record_id, seed_number),
    CONSTRAINT fk_bracket_participant_record FOREIGN KEY (bracket_record_id) REFERENCES bracket_record(bracket_record_id),
    CONSTRAINT fk_bracket_participant_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_bracket_participant_application FOREIGN KEY (source_tournament_application_id) REFERENCES tournament_application(tournament_application_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_bracket_participant_record
    ON bracket_participant (bracket_record_id, seed_number, bracket_participant_id);

-- ============================================================
-- Schedule / events
-- Event authors and participants are also club-profile scoped.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_schedule_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    author_club_profile_id BIGINT NOT NULL,
    linked_notice_id BIGINT NULL,
    shared_to_board TINYINT(1) NOT NULL DEFAULT 0,
    shared_to_calendar TINYINT(1) NOT NULL DEFAULT 1,
    pinned TINYINT(1) NOT NULL DEFAULT 0,
    category_key VARCHAR(30) NOT NULL DEFAULT 'GENERAL',
    title VARCHAR(200) NOT NULL,
    description VARCHAR(2000) NULL,
    location_label VARCHAR(200) NULL,
    participation_condition_text VARCHAR(1000) NULL,
    start_at DATETIME NOT NULL,
    end_at DATETIME NULL,
    attendee_limit INT NULL,
    participation_enabled TINYINT(1) NOT NULL DEFAULT 0,
    fee_required TINYINT(1) NOT NULL DEFAULT 0,
    fee_amount INT NULL,
    fee_amount_undecided TINYINT(1) NOT NULL DEFAULT 0,
    fee_n_way_split TINYINT(1) NOT NULL DEFAULT 0,
    visibility_status VARCHAR(20) NOT NULL DEFAULT 'CLUB',
    event_status VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED',
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_club_schedule_event_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_schedule_event_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_schedule_event_notice FOREIGN KEY (linked_notice_id) REFERENCES club_notice(notice_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_schedule_event_club_start
    ON club_schedule_event (club_id, start_at);

CREATE INDEX idx_club_schedule_event_status
    ON club_schedule_event (club_id, event_status, start_at);

ALTER TABLE todo_item
    ADD CONSTRAINT fk_todo_item_schedule_event
        FOREIGN KEY (linked_schedule_event_id) REFERENCES club_schedule_event(event_id);

CREATE TABLE IF NOT EXISTS club_event_participant (
    club_event_participant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    participation_status VARCHAR(20) NOT NULL DEFAULT 'GOING',
    attendance_status VARCHAR(20) NULL,
    checked_in_at DATETIME NULL,
    verified_by_club_profile_id BIGINT NULL,
    attendance_note VARCHAR(500) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_event_participant_event_profile UNIQUE (event_id, club_profile_id),
    CONSTRAINT fk_club_event_participant_event FOREIGN KEY (event_id) REFERENCES club_schedule_event(event_id),
    CONSTRAINT fk_club_event_participant_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_event_participant_verifier FOREIGN KEY (verified_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_event_participant_profile
    ON club_event_participant (club_profile_id, participation_status);

CREATE INDEX idx_club_event_participant_attendance
    ON club_event_participant (event_id, attendance_status);

CREATE TABLE IF NOT EXISTS club_schedule_vote (
    vote_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    author_club_profile_id BIGINT NOT NULL,
    linked_notice_id BIGINT NULL,
    shared_to_board TINYINT(1) NOT NULL DEFAULT 0,
    shared_to_calendar TINYINT(1) NOT NULL DEFAULT 0,
    pinned TINYINT(1) NOT NULL DEFAULT 0,
    title VARCHAR(200) NOT NULL,
    vote_start_date DATE NOT NULL,
    vote_end_date DATE NOT NULL,
    vote_start_time TIME NULL,
    vote_end_time TIME NULL,
    closed_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_club_schedule_vote_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_schedule_vote_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_schedule_vote_notice FOREIGN KEY (linked_notice_id) REFERENCES club_notice(notice_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_schedule_vote_club
    ON club_schedule_vote (club_id, create_date);

CREATE TABLE IF NOT EXISTS club_schedule_vote_option (
    vote_option_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    vote_id BIGINT NOT NULL,
    option_label VARCHAR(120) NOT NULL,
    sort_order INT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_club_schedule_vote_option_vote FOREIGN KEY (vote_id) REFERENCES club_schedule_vote(vote_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_schedule_vote_option_vote
    ON club_schedule_vote_option (vote_id, sort_order);

CREATE TABLE IF NOT EXISTS club_schedule_vote_selection (
    vote_selection_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    vote_id BIGINT NOT NULL,
    vote_option_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_schedule_vote_selection_vote_profile UNIQUE (vote_id, club_profile_id),
    CONSTRAINT fk_club_schedule_vote_selection_vote FOREIGN KEY (vote_id) REFERENCES club_schedule_vote(vote_id),
    CONSTRAINT fk_club_schedule_vote_selection_option FOREIGN KEY (vote_option_id) REFERENCES club_schedule_vote_option(vote_option_id),
    CONSTRAINT fk_club_schedule_vote_selection_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_schedule_vote_selection_vote
    ON club_schedule_vote_selection (vote_id, vote_option_id);

-- ============================================================
-- Member stats / profile widgets
-- Dashboard cards, top rankings, profile summary all expand from club_profile.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_member_stat (
    club_member_stat_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    ranking_points INT NOT NULL DEFAULT 0,
    rank_position INT NULL,
    matches_played INT NOT NULL DEFAULT 0,
    wins INT NOT NULL DEFAULT 0,
    losses INT NOT NULL DEFAULT 0,
    win_rate DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    streak_count INT NOT NULL DEFAULT 0,
    best_streak_count INT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_member_stat_club_profile UNIQUE (club_id, club_profile_id),
    CONSTRAINT fk_club_member_stat_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_member_stat_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_member_stat_rank
    ON club_member_stat (club_id, rank_position, ranking_points);

CREATE TABLE IF NOT EXISTS finance_account (
    finance_account_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    account_type_code VARCHAR(20) NOT NULL,
    provider_name VARCHAR(100) NULL,
    masked_identifier VARCHAR(120) NULL,
    holder_name VARCHAR(100) NULL,
    usage_scope_code VARCHAR(20) NOT NULL DEFAULT 'BOTH',
    active TINYINT(1) NOT NULL DEFAULT 1,
    default_collection TINYINT(1) NOT NULL DEFAULT 0,
    default_expense TINYINT(1) NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_finance_account_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_finance_account_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_finance_account_club_active
    ON finance_account (club_id, active, display_name, finance_account_id);

CREATE TABLE IF NOT EXISTS finance_period (
    finance_period_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_operating_term_id BIGINT NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status_code VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    opening_balance DECIMAL(14,2) NOT NULL DEFAULT 0.00,
    closing_balance DECIMAL(14,2) NULL,
    closed_by_club_profile_id BIGINT NULL,
    closed_at DATETIME NULL,
    note VARCHAR(1000) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_finance_period_club_dates UNIQUE (club_id, start_date, end_date),
    CONSTRAINT fk_finance_period_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_finance_period_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_finance_period_closed_by FOREIGN KEY (closed_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_finance_period_club_status
    ON finance_period (club_id, status_code, start_date, end_date);

CREATE TABLE IF NOT EXISTS finance_budget (
    finance_budget_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    finance_period_id BIGINT NOT NULL,
    category_code VARCHAR(40) NOT NULL,
    allocated_amount DECIMAL(14,2) NOT NULL,
    note VARCHAR(500) NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_finance_budget_period_category UNIQUE (finance_period_id, category_code),
    CONSTRAINT fk_finance_budget_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_finance_budget_period FOREIGN KEY (finance_period_id) REFERENCES finance_period(finance_period_id),
    CONSTRAINT fk_finance_budget_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_finance_budget_club_period
    ON finance_budget (club_id, finance_period_id, category_code);

CREATE TABLE IF NOT EXISTS finance_obligation (
    finance_obligation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    created_by_club_profile_id BIGINT NULL,
    finance_period_id BIGINT NULL,
    finance_account_id BIGINT NULL,
    linked_schedule_event_id BIGINT NULL,
    obligation_type_code VARCHAR(30) NOT NULL DEFAULT 'FEE',
    title VARCHAR(150) NOT NULL,
    target_scope_code VARCHAR(30) NOT NULL DEFAULT 'ALL_ACTIVE_MEMBERS',
    amount DECIMAL(12,2) NOT NULL,
    currency_code VARCHAR(10) NOT NULL DEFAULT 'KRW',
    due_at DATETIME NULL,
    status_code VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    note VARCHAR(500) NULL,
    recurrence_frequency VARCHAR(20) NOT NULL DEFAULT 'NONE',
    recurrence_interval INT NOT NULL DEFAULT 1,
    recurrence_end_date DATE NULL,
    recurrence_source_finance_obligation_id BIGINT NULL,
    source_tournament_application_id BIGINT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_finance_obligation_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_finance_obligation_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_finance_obligation_period FOREIGN KEY (finance_period_id) REFERENCES finance_period(finance_period_id),
    CONSTRAINT fk_finance_obligation_account FOREIGN KEY (finance_account_id) REFERENCES finance_account(finance_account_id),
    CONSTRAINT fk_finance_obligation_schedule_event FOREIGN KEY (linked_schedule_event_id) REFERENCES club_schedule_event(event_id),
    CONSTRAINT fk_finance_obligation_recurrence_source FOREIGN KEY (recurrence_source_finance_obligation_id) REFERENCES finance_obligation(finance_obligation_id),
    CONSTRAINT fk_finance_obligation_tournament_application FOREIGN KEY (source_tournament_application_id) REFERENCES tournament_application(tournament_application_id),
    CONSTRAINT uk_finance_obligation_recurrence_source UNIQUE (recurrence_source_finance_obligation_id),
    CONSTRAINT uk_finance_obligation_tournament_application UNIQUE (source_tournament_application_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_finance_obligation_club_sort
    ON finance_obligation (club_id, create_date, finance_obligation_id);

CREATE INDEX idx_finance_obligation_status
    ON finance_obligation (club_id, status_code, finance_obligation_id);

CREATE INDEX idx_finance_obligation_period
    ON finance_obligation (finance_period_id, status_code, finance_obligation_id);

CREATE INDEX idx_finance_obligation_recurrence
    ON finance_obligation (club_id, recurrence_frequency, recurrence_end_date, finance_obligation_id);

CREATE TABLE IF NOT EXISTS finance_payment (
    finance_payment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    finance_obligation_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    finance_account_id BIGINT NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency_code VARCHAR(10) NOT NULL DEFAULT 'KRW',
    payment_status_code VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    paid_at DATETIME NULL,
    payment_method_code VARCHAR(20) NULL,
    note VARCHAR(500) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_finance_payment_obligation_profile UNIQUE (finance_obligation_id, club_profile_id),
    CONSTRAINT fk_finance_payment_obligation FOREIGN KEY (finance_obligation_id) REFERENCES finance_obligation(finance_obligation_id),
    CONSTRAINT fk_finance_payment_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_finance_payment_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_finance_payment_account FOREIGN KEY (finance_account_id) REFERENCES finance_account(finance_account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_finance_payment_status
    ON finance_payment (club_id, payment_status_code, finance_obligation_id);

ALTER TABLE tournament_application
    ADD CONSTRAINT fk_tournament_application_finance_payment
        FOREIGN KEY (finance_payment_id) REFERENCES finance_payment(finance_payment_id);

CREATE TABLE IF NOT EXISTS finance_request (
    finance_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    requester_club_profile_id BIGINT NOT NULL,
    request_type_code VARCHAR(30) NOT NULL,
    title VARCHAR(200) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency_code VARCHAR(10) NOT NULL DEFAULT 'KRW',
    linked_schedule_event_id BIGINT NULL,
    related_event_name VARCHAR(120) NULL,
    note VARCHAR(1000) NULL,
    status_code VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED',
    reviewed_by_club_profile_id BIGINT NULL,
    reviewed_at DATETIME NULL,
    review_note VARCHAR(1000) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_finance_request_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_finance_request_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_finance_request_reviewed_by FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_finance_request_schedule_event FOREIGN KEY (linked_schedule_event_id) REFERENCES club_schedule_event(event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_finance_request_club_status
    ON finance_request (club_id, status_code, finance_request_id);

CREATE INDEX idx_finance_request_requester_status
    ON finance_request (requester_club_profile_id, status_code, finance_request_id);

CREATE TABLE IF NOT EXISTS finance_expense (
    finance_expense_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    entered_by_club_profile_id BIGINT NOT NULL,
    source_finance_request_id BIGINT NULL,
    finance_period_id BIGINT NULL,
    finance_account_id BIGINT NULL,
    linked_schedule_event_id BIGINT NULL,
    expense_type_code VARCHAR(30) NOT NULL,
    category_code VARCHAR(40) NOT NULL,
    title VARCHAR(200) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency_code VARCHAR(10) NOT NULL DEFAULT 'KRW',
    spent_at DATETIME NOT NULL,
    related_event_name VARCHAR(120) NULL,
    note VARCHAR(1000) NULL,
    status_code VARCHAR(20) NOT NULL DEFAULT 'POSTED',
    voided_by_club_profile_id BIGINT NULL,
    voided_at DATETIME NULL,
    void_reason VARCHAR(1000) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_finance_expense_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_finance_expense_entered_by FOREIGN KEY (entered_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_finance_expense_source_request FOREIGN KEY (source_finance_request_id) REFERENCES finance_request(finance_request_id),
    CONSTRAINT fk_finance_expense_period FOREIGN KEY (finance_period_id) REFERENCES finance_period(finance_period_id),
    CONSTRAINT fk_finance_expense_account FOREIGN KEY (finance_account_id) REFERENCES finance_account(finance_account_id),
    CONSTRAINT fk_finance_expense_schedule_event FOREIGN KEY (linked_schedule_event_id) REFERENCES club_schedule_event(event_id),
    CONSTRAINT fk_finance_expense_voided_by FOREIGN KEY (voided_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT uk_finance_expense_source_request UNIQUE (source_finance_request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_finance_expense_club_spent
    ON finance_expense (club_id, spent_at, finance_expense_id);

CREATE INDEX idx_finance_expense_period_category
    ON finance_expense (finance_period_id, status_code, category_code, spent_at);

CREATE TABLE IF NOT EXISTS finance_expense_revision (
    finance_expense_revision_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    finance_expense_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    revised_by_club_profile_id BIGINT NOT NULL,
    revision_type_code VARCHAR(20) NOT NULL,
    previous_title VARCHAR(200) NOT NULL,
    next_title VARCHAR(200) NULL,
    previous_category_code VARCHAR(40) NOT NULL,
    next_category_code VARCHAR(40) NULL,
    previous_amount DECIMAL(14,2) NOT NULL,
    next_amount DECIMAL(14,2) NULL,
    previous_spent_at DATETIME NOT NULL,
    next_spent_at DATETIME NULL,
    previous_schedule_event_id BIGINT NULL,
    next_schedule_event_id BIGINT NULL,
    previous_finance_account_id BIGINT NULL,
    next_finance_account_id BIGINT NULL,
    previous_finance_period_id BIGINT NULL,
    next_finance_period_id BIGINT NULL,
    previous_note VARCHAR(1000) NULL,
    next_note VARCHAR(1000) NULL,
    previous_status_code VARCHAR(20) NOT NULL,
    next_status_code VARCHAR(20) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_finance_expense_revision_expense FOREIGN KEY (finance_expense_id) REFERENCES finance_expense(finance_expense_id),
    CONSTRAINT fk_finance_expense_revision_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_finance_expense_revision_revised_by FOREIGN KEY (revised_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_finance_expense_revision_previous_event FOREIGN KEY (previous_schedule_event_id) REFERENCES club_schedule_event(event_id),
    CONSTRAINT fk_finance_expense_revision_next_event FOREIGN KEY (next_schedule_event_id) REFERENCES club_schedule_event(event_id),
    CONSTRAINT fk_finance_expense_revision_previous_account FOREIGN KEY (previous_finance_account_id) REFERENCES finance_account(finance_account_id),
    CONSTRAINT fk_finance_expense_revision_next_account FOREIGN KEY (next_finance_account_id) REFERENCES finance_account(finance_account_id),
    CONSTRAINT fk_finance_expense_revision_previous_period FOREIGN KEY (previous_finance_period_id) REFERENCES finance_period(finance_period_id),
    CONSTRAINT fk_finance_expense_revision_next_period FOREIGN KEY (next_finance_period_id) REFERENCES finance_period(finance_period_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_finance_expense_revision_expense
    ON finance_expense_revision (finance_expense_id, finance_expense_revision_id);

-- ============================================================
-- Dashboard widget catalog / layout
-- Widget catalog is global and activated/ordered per club.
-- USER_HOME widgets can be edited by admin and exposed to all members.
-- ============================================================
CREATE TABLE IF NOT EXISTS dashboard_widget_catalog (
    widget_key VARCHAR(50) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    description VARCHAR(255) NULL,
    icon_name VARCHAR(50) NOT NULL,
    required_feature_key VARCHAR(50) NULL,
    default_visibility_scope VARCHAR(20) NOT NULL DEFAULT 'USER_HOME',
    default_column_span INT NOT NULL DEFAULT 1,
    default_row_span INT NOT NULL DEFAULT 1,
    default_sort_order INT NOT NULL DEFAULT 0,
    active TINYINT(1) NOT NULL DEFAULT 1,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_dashboard_widget_required_feature
      FOREIGN KEY (required_feature_key) REFERENCES feature_catalog(feature_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS club_dashboard_widget (
    club_dashboard_widget_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    widget_key VARCHAR(50) NOT NULL,
    title_override VARCHAR(100) NULL,
    column_span INT NOT NULL DEFAULT 1,
    row_span INT NOT NULL DEFAULT 1,
    sort_order INT NOT NULL DEFAULT 0,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    visibility_scope VARCHAR(20) NOT NULL DEFAULT 'USER_HOME',
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_dashboard_widget_key UNIQUE (club_id, widget_key),
    CONSTRAINT fk_club_dashboard_widget_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_dashboard_widget_catalog FOREIGN KEY (widget_key) REFERENCES dashboard_widget_catalog(widget_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_dashboard_widget_sort
    ON club_dashboard_widget (club_id, visibility_scope, enabled, sort_order);

-- ============================================================
-- Operating terms and handover center
-- Terms model years, semesters, sports seasons, or custom operating periods.
-- Planned executive assignments are snapshots and never grant live permissions.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_operating_term (
    club_operating_term_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    term_name VARCHAR(100) NOT NULL,
    term_type VARCHAR(20) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status_code VARCHAR(20) NOT NULL DEFAULT 'PLANNED',
    description VARCHAR(1000) NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    activated_by_club_profile_id BIGINT NULL,
    activated_at DATETIME NULL,
    closed_by_club_profile_id BIGINT NULL,
    closed_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_operating_term_name_start UNIQUE (club_id, term_name, start_date),
    CONSTRAINT fk_club_operating_term_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_operating_term_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_operating_term_activated_by FOREIGN KEY (activated_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_operating_term_closed_by FOREIGN KEY (closed_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_operating_term_status
    ON club_operating_term (club_id, status_code, start_date, club_operating_term_id);

ALTER TABLE finance_period
    ADD CONSTRAINT fk_finance_period_operating_term
        FOREIGN KEY (club_operating_term_id) REFERENCES club_operating_term(club_operating_term_id);

CREATE TABLE IF NOT EXISTS club_term_executive_assignment (
    club_term_executive_assignment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_operating_term_id BIGINT NOT NULL,
    club_member_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    club_position_id BIGINT NOT NULL,
    responsibility VARCHAR(1000) NULL,
    sort_order INT NOT NULL DEFAULT 0,
    created_by_club_profile_id BIGINT NOT NULL,
    updated_by_club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_term_executive_member_position UNIQUE (club_operating_term_id, club_member_id, club_position_id),
    CONSTRAINT fk_club_term_executive_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_term_executive_term FOREIGN KEY (club_operating_term_id) REFERENCES club_operating_term(club_operating_term_id),
    CONSTRAINT fk_club_term_executive_member FOREIGN KEY (club_member_id) REFERENCES club_member(club_member_id),
    CONSTRAINT fk_club_term_executive_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_term_executive_position FOREIGN KEY (club_position_id) REFERENCES club_position(club_position_id),
    CONSTRAINT fk_club_term_executive_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_term_executive_updated_by FOREIGN KEY (updated_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_term_executive_roster
    ON club_term_executive_assignment (club_operating_term_id, sort_order, club_term_executive_assignment_id);

CREATE TABLE IF NOT EXISTS club_term_carryover_item (
    club_term_carryover_item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    from_term_id BIGINT NOT NULL,
    to_term_id BIGINT NOT NULL,
    resource_type VARCHAR(40) NOT NULL,
    resource_id BIGINT NOT NULL,
    title_snapshot VARCHAR(200) NOT NULL,
    status_snapshot VARCHAR(50) NOT NULL,
    target_path VARCHAR(500) NOT NULL,
    due_at DATETIME NULL,
    status_code VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    transferred_by_club_profile_id BIGINT NOT NULL,
    transferred_at DATETIME NOT NULL,
    resolved_by_club_profile_id BIGINT NULL,
    resolved_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_term_carryover_resource UNIQUE (to_term_id, resource_type, resource_id),
    CONSTRAINT fk_club_term_carryover_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_term_carryover_from_term FOREIGN KEY (from_term_id) REFERENCES club_operating_term(club_operating_term_id),
    CONSTRAINT fk_club_term_carryover_to_term FOREIGN KEY (to_term_id) REFERENCES club_operating_term(club_operating_term_id),
    CONSTRAINT fk_club_term_carryover_transferred_by FOREIGN KEY (transferred_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_term_carryover_resolved_by FOREIGN KEY (resolved_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_term_carryover_status
    ON club_term_carryover_item (club_id, to_term_id, status_code, due_at, club_term_carryover_item_id);

CREATE TABLE IF NOT EXISTS club_handover_note (
    club_handover_note_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    from_term_id BIGINT NULL,
    to_term_id BIGINT NULL,
    club_position_id BIGINT NULL,
    assigned_club_profile_id BIGINT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    status_code VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    due_at DATETIME NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    acknowledged_by_club_profile_id BIGINT NULL,
    acknowledged_at DATETIME NULL,
    deleted TINYINT(1) NOT NULL DEFAULT 0,
    deleted_by_club_profile_id BIGINT NULL,
    deleted_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_club_handover_note_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_handover_note_from_term FOREIGN KEY (from_term_id) REFERENCES club_operating_term(club_operating_term_id),
    CONSTRAINT fk_club_handover_note_to_term FOREIGN KEY (to_term_id) REFERENCES club_operating_term(club_operating_term_id),
    CONSTRAINT fk_club_handover_note_position FOREIGN KEY (club_position_id) REFERENCES club_position(club_position_id),
    CONSTRAINT fk_club_handover_note_assignee FOREIGN KEY (assigned_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_handover_note_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_handover_note_acknowledged_by FOREIGN KEY (acknowledged_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_club_handover_note_deleted_by FOREIGN KEY (deleted_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_handover_note_feed
    ON club_handover_note (club_id, deleted, status_code, due_at, club_handover_note_id);

CREATE INDEX idx_club_handover_note_terms
    ON club_handover_note (club_id, from_term_id, to_term_id, deleted);

-- ============================================================
-- Meeting minutes and decision log
-- Confirmed records are immutable. A policy change creates a new record
-- that supersedes the previous decision while preserving both histories.
-- Polymorphic resource links store title/path snapshots for audit durability.
-- ============================================================
CREATE TABLE IF NOT EXISTS decision_record (
    decision_record_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_operating_term_id BIGINT NULL,
    record_type VARCHAR(30) NOT NULL,
    status_code VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    visibility_scope VARCHAR(20) NOT NULL DEFAULT 'OPERATORS',
    title VARCHAR(200) NOT NULL,
    decision_content TEXT NOT NULL,
    background_context TEXT NULL,
    rationale TEXT NULL,
    meeting_at DATETIME NULL,
    effective_date DATE NULL,
    review_date DATE NULL,
    supersedes_decision_record_id BIGINT NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    confirmed_by_club_profile_id BIGINT NULL,
    confirmed_at DATETIME NULL,
    archived_by_club_profile_id BIGINT NULL,
    archived_at DATETIME NULL,
    deleted TINYINT(1) NOT NULL DEFAULT 0,
    deleted_by_club_profile_id BIGINT NULL,
    deleted_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT fk_decision_record_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_decision_record_term FOREIGN KEY (club_operating_term_id) REFERENCES club_operating_term(club_operating_term_id),
    CONSTRAINT fk_decision_record_supersedes FOREIGN KEY (supersedes_decision_record_id) REFERENCES decision_record(decision_record_id),
    CONSTRAINT fk_decision_record_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_decision_record_confirmed_by FOREIGN KEY (confirmed_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_decision_record_archived_by FOREIGN KEY (archived_by_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_decision_record_deleted_by FOREIGN KEY (deleted_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_decision_record_feed
    ON decision_record (club_id, deleted, status_code, confirmed_at, decision_record_id);

CREATE INDEX idx_decision_record_review
    ON decision_record (club_id, deleted, status_code, review_date, decision_record_id);

CREATE INDEX idx_decision_record_term
    ON decision_record (club_id, club_operating_term_id, status_code, decision_record_id);

ALTER TABLE todo_item
    ADD CONSTRAINT fk_todo_item_decision_record
        FOREIGN KEY (linked_decision_record_id) REFERENCES decision_record(decision_record_id);

CREATE TABLE IF NOT EXISTS decision_participant (
    decision_participant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    decision_record_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    participant_role VARCHAR(20) NOT NULL,
    display_name_snapshot VARCHAR(100) NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_decision_participant_profile UNIQUE (decision_record_id, club_profile_id),
    CONSTRAINT fk_decision_participant_record FOREIGN KEY (decision_record_id) REFERENCES decision_record(decision_record_id),
    CONSTRAINT fk_decision_participant_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_decision_participant_profile
    ON decision_participant (club_profile_id, decision_record_id);

CREATE TABLE IF NOT EXISTS decision_resource_link (
    decision_resource_link_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    decision_record_id BIGINT NOT NULL,
    relation_type VARCHAR(20) NOT NULL,
    resource_type VARCHAR(40) NOT NULL,
    resource_id BIGINT NOT NULL,
    resource_title_snapshot VARCHAR(200) NOT NULL,
    resource_path_snapshot VARCHAR(500) NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_decision_resource_link UNIQUE (decision_record_id, relation_type, resource_type, resource_id),
    CONSTRAINT fk_decision_resource_link_record FOREIGN KEY (decision_record_id) REFERENCES decision_record(decision_record_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_decision_resource_target
    ON decision_resource_link (resource_type, resource_id, decision_record_id);

-- ============================================================
-- Persistent notification inbox
-- Recipient uses the app profile so pre-membership events such as a
-- rejected join request can still be delivered.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_notification (
    club_notification_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    profile_id BIGINT NOT NULL,
    club_id BIGINT NULL,
    notification_type VARCHAR(50) NOT NULL,
    title VARCHAR(150) NOT NULL,
    message VARCHAR(500) NOT NULL,
    resource_type VARCHAR(50) NULL,
    resource_id BIGINT NULL,
    target_path VARCHAR(500) NULL,
    event_key VARCHAR(190) NOT NULL,
    read_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_club_notification_event UNIQUE (event_key),
    CONSTRAINT fk_club_notification_profile FOREIGN KEY (profile_id) REFERENCES profile_user(profile_id),
    CONSTRAINT fk_club_notification_club FOREIGN KEY (club_id) REFERENCES club(club_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_notification_recipient_feed
    ON club_notification (profile_id, club_notification_id);

CREATE INDEX idx_club_notification_recipient_unread
    ON club_notification (profile_id, read_at, club_notification_id);

-- ============================================================
-- Common resource attachments
-- Resource ownership is validated in the domain policy because the target is polymorphic.
-- A soft-deleted record keeps its storage metadata for retention and audit purposes.
-- ============================================================
CREATE TABLE IF NOT EXISTS resource_attachment (
    resource_attachment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    resource_type VARCHAR(40) NOT NULL,
    resource_id BIGINT NOT NULL,
    uploader_club_profile_id BIGINT NOT NULL,
    file_name VARCHAR(500) NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(150) NOT NULL,
    size_bytes BIGINT NOT NULL,
    visibility_scope VARCHAR(30) NOT NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_by_club_profile_id BIGINT NULL,
    deleted_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,
    CONSTRAINT uk_resource_attachment_file UNIQUE (file_name),
    CONSTRAINT fk_resource_attachment_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_resource_attachment_uploader FOREIGN KEY (uploader_club_profile_id) REFERENCES club_profile(club_profile_id),
    CONSTRAINT fk_resource_attachment_deleter FOREIGN KEY (deleted_by_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_resource_attachment_target
    ON resource_attachment (club_id, resource_type, resource_id, deleted, resource_attachment_id);

CREATE INDEX idx_resource_attachment_uploader
    ON resource_attachment (uploader_club_profile_id, deleted, resource_attachment_id);

-- ============================================================
-- Club activity log
-- Recent activity is stored as an append-only stream for admin home
-- and future audit-style views. Actor is the user who triggered the
-- action, detail is a human-readable sentence, and status stores outcome.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_activity_log (
    club_activity_log_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    actor_club_member_id BIGINT NULL,
    actor_club_profile_id BIGINT NULL,
    actor_display_name VARCHAR(100) NOT NULL,
    subject VARCHAR(100) NOT NULL,
    detail_text VARCHAR(500) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    error_message VARCHAR(500) NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,
    CONSTRAINT fk_club_activity_log_club FOREIGN KEY (club_id) REFERENCES club(club_id),
    CONSTRAINT fk_club_activity_log_member FOREIGN KEY (actor_club_member_id) REFERENCES club_member(club_member_id),
    CONSTRAINT fk_club_activity_log_profile FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile(club_profile_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_club_activity_log_recent
    ON club_activity_log (club_id, create_date, club_activity_log_id);

CREATE INDEX idx_club_activity_log_status
    ON club_activity_log (club_id, status_code, create_date);
