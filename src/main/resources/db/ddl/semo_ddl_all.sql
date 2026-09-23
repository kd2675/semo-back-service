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
    activity_region_scope VARCHAR(20) NULL,
    activity_region_depth1_code VARCHAR(10) NULL,
    activity_region_depth2_code VARCHAR(10) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_profile_user_user_key UNIQUE (user_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_profile_user_display_name ON profile_user (display_name);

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
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- ============================================================
-- Club root
-- ============================================================
CREATE TABLE IF NOT EXISTS club (
    club_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    summary VARCHAR(255) NULL,
    description VARCHAR(2000) NULL,
    target_audience VARCHAR(300) NULL COMMENT '참여 대상 안내',
    meeting_schedule VARCHAR(200) NULL COMMENT '정기모임 안내',
    fee_guide VARCHAR(300) NULL COMMENT '회비 및 참여 비용 안내',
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
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_category_active ON club (category_key, active, club_id);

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

-- Shared visual setting, independent of club classification and account menu presets.
CREATE TABLE IF NOT EXISTS club_appearance (
    club_id BIGINT NOT NULL PRIMARY KEY,
    theme_key VARCHAR(60) NOT NULL DEFAULT 'base-semo',
    revision BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT fk_club_appearance_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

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

    CONSTRAINT fk_club_growth_core_club FOREIGN KEY (club_id) REFERENCES club (club_id) ON DELETE CASCADE,
    CONSTRAINT chk_club_growth_core_tier CHECK (tier_level BETWEEN 0 AND 6),

    CONSTRAINT chk_club_growth_core_scores CHECK (
        together_score >= 0
        AND operations_score >= 0
        AND continuity_score >= 0
    ),
    INDEX idx_club_growth_core_stale (last_projected_at, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS club_activity_tag (
    club_activity_tag_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    tag_key VARCHAR(30) NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_activity_tag UNIQUE (club_id, tag_key),
    CONSTRAINT fk_club_activity_tag_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_activity_tag_club ON club_activity_tag (club_id, tag_key);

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
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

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
    CONSTRAINT fk_feature_activation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_feature_activation_catalog FOREIGN KEY (feature_key) REFERENCES feature_catalog (feature_key),
    CONSTRAINT fk_feature_activation_enabled_by FOREIGN KEY (enabled_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_feature_activation_enabled ON feature_activation (club_id, enabled, feature_key);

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
    CONSTRAINT fk_club_more_preference_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_club_more_preference_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_club_more_preference_feature FOREIGN KEY (feature_key) REFERENCES feature_catalog (feature_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_more_preference_recent ON club_more_preference (club_id, club_profile_id, last_used_at, favorite);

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

    CONSTRAINT fk_feature_permission_catalog_feature FOREIGN KEY (feature_key) REFERENCES feature_catalog (feature_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_feature_permission_catalog_feature ON feature_permission_catalog (feature_key, active, sort_order);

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
    CONSTRAINT fk_club_position_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_club_position_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_position_club_active ON club_position (club_id, active, display_name);

CREATE TABLE IF NOT EXISTS club_position_permission (
    club_position_permission_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_position_id BIGINT NOT NULL,
    permission_key VARCHAR(80) NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_position_permission UNIQUE (club_position_id, permission_key),
    CONSTRAINT fk_club_position_permission_position FOREIGN KEY (club_position_id) REFERENCES club_position (club_position_id),

    CONSTRAINT fk_club_position_permission_catalog FOREIGN KEY (permission_key) REFERENCES feature_permission_catalog (permission_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_position_permission_position ON club_position_permission (club_position_id, permission_key);

CREATE TABLE IF NOT EXISTS club_position_feature_grant (
    club_position_feature_grant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_position_id BIGINT NOT NULL,
    feature_key VARCHAR(50) NOT NULL,
    access_level VARCHAR(20) NOT NULL,
    policy_version INT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_position_feature_grant UNIQUE (club_position_id, feature_key),
    CONSTRAINT fk_club_position_feature_grant_position FOREIGN KEY (club_position_id) REFERENCES club_position (club_position_id),

    CONSTRAINT fk_club_position_feature_grant_feature FOREIGN KEY (feature_key) REFERENCES feature_catalog (feature_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS club_position_sensitive_grant (
    club_position_sensitive_grant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_position_id BIGINT NOT NULL,
    permission_key VARCHAR(80) NOT NULL,
    granted_by_club_profile_id BIGINT NULL,
    granted_at DATETIME NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_position_sensitive_grant UNIQUE (club_position_id, permission_key),
    CONSTRAINT fk_club_position_sensitive_grant_position FOREIGN KEY (club_position_id) REFERENCES club_position (club_position_id),

    CONSTRAINT fk_club_position_sensitive_grant_permission FOREIGN KEY (permission_key) REFERENCES feature_permission_catalog (permission_key),
    CONSTRAINT fk_club_position_sensitive_grant_granted_by FOREIGN KEY (granted_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS club_member_position (
    club_member_position_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_member_id BIGINT NOT NULL,
    club_position_id BIGINT NOT NULL,
    assigned_by_club_profile_id BIGINT NULL,
    assigned_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_member_position UNIQUE (club_member_id, club_position_id),
    CONSTRAINT fk_club_member_position_member FOREIGN KEY (club_member_id) REFERENCES club_member (club_member_id),

    CONSTRAINT fk_club_member_position_position FOREIGN KEY (club_position_id) REFERENCES club_position (club_position_id),
    CONSTRAINT fk_club_member_position_assigned_by FOREIGN KEY (assigned_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_member_position_member ON club_member_position (club_member_id, club_position_id);

CREATE TABLE IF NOT EXISTS club_member_position_history (
    club_member_position_history_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_member_id BIGINT NOT NULL,
    club_profile_id BIGINT NULL,
    club_position_id BIGINT NOT NULL,
    position_code_snapshot VARCHAR(50) NOT NULL,
    position_display_name_snapshot VARCHAR(100) NOT NULL,
    member_name_snapshot VARCHAR(100) NULL,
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

    CONSTRAINT fk_club_member_position_history_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_club_member_position_history_member FOREIGN KEY (club_member_id) REFERENCES club_member (club_member_id),

    CONSTRAINT fk_club_member_position_history_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_club_member_position_history_assigned_by FOREIGN KEY (assigned_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_club_member_position_history_ended_by FOREIGN KEY (ended_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_club_member_position_history_deleted_by FOREIGN KEY (deleted_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_member_position_history_member ON club_member_position_history (club_id, club_member_id, deleted, started_at, ended_at);

CREATE INDEX idx_club_member_position_history_position ON club_member_position_history (club_id, club_position_id, deleted, started_at, ended_at);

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
    CONSTRAINT fk_club_member_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_club_member_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id),
    CONSTRAINT fk_club_member_invited_by FOREIGN KEY (invited_by_profile_id) REFERENCES profile_user (profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_member_profile_status ON club_member (profile_id, membership_status);

CREATE INDEX idx_club_member_club_role ON club_member (club_id, role_code, membership_status);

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
    CONSTRAINT fk_club_profile_member FOREIGN KEY (club_member_id) REFERENCES club_member (club_member_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_profile_display_name ON club_profile (display_name);

-- Active and dormant memberships must already have a club-scoped profile before
-- read APIs are served. This idempotent backfill repairs rows created by older
-- versions that provisioned club_profile lazily during a GET request.
INSERT INTO
    club_profile (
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
    COALESCE(NULLIF(TRIM(pu.display_name), ''), '세모동 회원'),
    NULLIF(TRIM(pu.tagline), ''),
    NULL,
    NULL,
    NOW(),
    NOW()
FROM
    club_member cm
    JOIN profile_user pu ON pu.profile_id = cm.profile_id
    LEFT JOIN club_profile cp ON cp.club_member_id = cm.club_member_id
WHERE
    cm.membership_status IN ('ACTIVE', 'DORMANT')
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
    CONSTRAINT fk_member_directory_setting_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_member_directory_setting_updated_by FOREIGN KEY (updated_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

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

    CONSTRAINT fk_club_feedback_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_club_feedback_submitter FOREIGN KEY (submitter_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_club_feedback_answered_by FOREIGN KEY (answered_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_feedback_feed ON club_feedback (club_id, deleted, visibility_scope, status_code, create_date, feedback_id);

CREATE INDEX idx_club_feedback_submitter ON club_feedback (club_id, submitter_club_profile_id, deleted, create_date, feedback_id);

CREATE TABLE IF NOT EXISTS todo_item (
    todo_item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    responsible_position_id BIGINT NULL,
    responsible_position_name VARCHAR(100) NULL,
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
    recurrence_mode VARCHAR(24) NOT NULL DEFAULT 'AFTER_COMPLETION',
    recurrence_anchor_day INT NULL,
    next_occurrence_at DATETIME NULL,
    completed_by_club_profile_id BIGINT NULL,
    completed_at DATETIME NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT fk_todo_item_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_todo_item_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_todo_item_assigned_profile FOREIGN KEY (assigned_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_todo_item_assigned_by FOREIGN KEY (assigned_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_todo_item_completed_by FOREIGN KEY (completed_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT uk_todo_item_recurrence_source UNIQUE (recurrence_source_todo_item_id),

    CONSTRAINT fk_todo_item_recurrence_source FOREIGN KEY (recurrence_source_todo_item_id) REFERENCES todo_item (todo_item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_todo_item_status ON todo_item (club_id, status_code, due_at, todo_item_id);

CREATE INDEX idx_todo_item_assignment ON todo_item (club_id, assignment_mode, status_code, todo_item_id);

CREATE INDEX idx_todo_item_priority ON todo_item (club_id, status_code, priority_code, due_at, todo_item_id);

CREATE INDEX idx_todo_item_recurrence ON todo_item (club_id, recurrence_frequency, recurrence_end_date, todo_item_id);

CREATE INDEX idx_todo_calendar_due ON todo_item (recurrence_mode, next_occurrence_at, todo_item_id);

CREATE TABLE IF NOT EXISTS todo_item_assignee (
    todo_item_assignee_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    todo_item_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    assigned_by_club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_todo_item_assignee UNIQUE (todo_item_id, club_profile_id),
    CONSTRAINT fk_todo_item_assignee_todo FOREIGN KEY (todo_item_id) REFERENCES todo_item (todo_item_id),

    CONSTRAINT fk_todo_item_assignee_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_todo_item_assignee_actor FOREIGN KEY (assigned_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_todo_item_assignee_profile ON todo_item_assignee (club_profile_id, todo_item_id);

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

    CONSTRAINT fk_todo_checklist_item_todo FOREIGN KEY (todo_item_id) REFERENCES todo_item (todo_item_id),
    CONSTRAINT fk_todo_checklist_item_completed_by FOREIGN KEY (completed_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_todo_checklist_item_order ON todo_checklist_item (todo_item_id, sort_order, todo_checklist_item_id);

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

    CONSTRAINT fk_todo_comment_todo FOREIGN KEY (todo_item_id) REFERENCES todo_item (todo_item_id),
    CONSTRAINT fk_todo_comment_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_todo_comment_deleted_by FOREIGN KEY (deleted_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_todo_comment_feed ON todo_comment (todo_item_id, deleted, create_date, todo_comment_id);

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
    CONSTRAINT fk_todo_item_application_todo FOREIGN KEY (todo_item_id) REFERENCES todo_item (todo_item_id),

    CONSTRAINT fk_todo_item_application_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_todo_item_application_reviewed_by FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_todo_item_application_status ON todo_item_application (todo_item_id, application_status, create_date, todo_item_application_id);

CREATE INDEX idx_todo_item_application_profile ON todo_item_application (club_profile_id, application_status, create_date, todo_item_application_id);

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
    CONSTRAINT fk_club_join_request_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_club_join_request_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id),
    CONSTRAINT fk_club_join_request_reviewed_by FOREIGN KEY (reviewed_by_profile_id) REFERENCES profile_user (profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_join_request_status ON club_join_request (club_id, request_status, create_date);

-- ============================================================
-- Notice board
-- Club activity records are club-profile scoped.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_notice (
    creator_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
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

    CONSTRAINT fk_club_notice_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_club_notice_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_notice_feed ON club_notice (club_id, deleted, published_at);

CREATE INDEX idx_club_notice_pinned ON club_notice (club_id, deleted, pinned, published_at, notice_id);

CREATE INDEX idx_club_notice_schedule ON club_notice (club_id, schedule_at, deleted);

CREATE TABLE IF NOT EXISTS club_board_item (
    board_item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    content_type VARCHAR(30) NOT NULL,
    content_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_board_item UNIQUE (club_id, content_type, content_id),
    CONSTRAINT fk_club_board_item_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_board_item_feed ON club_board_item (club_id, content_type, content_id);

CREATE TABLE IF NOT EXISTS club_calendar_item (
    calendar_item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    content_type VARCHAR(30) NOT NULL,
    content_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_calendar_item UNIQUE (club_id, content_type, content_id),
    CONSTRAINT fk_club_calendar_item_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_calendar_item_feed ON club_calendar_item (club_id, content_type, content_id);

CREATE TABLE IF NOT EXISTS club_board_item_read (
    club_board_item_read_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    board_item_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    first_read_at DATETIME NOT NULL,
    last_read_at DATETIME NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_board_item_read UNIQUE (board_item_id, club_profile_id),
    CONSTRAINT fk_club_board_item_read_item FOREIGN KEY (board_item_id) REFERENCES club_board_item (board_item_id),

    CONSTRAINT fk_club_board_item_read_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_board_item_read_item ON club_board_item_read (board_item_id, club_profile_id);

-- ============================================================
-- Tournament
-- Tournament data is club-scoped.
-- ============================================================
CREATE TABLE IF NOT EXISTS tournament_record (
    creator_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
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

    CONSTRAINT fk_tournament_record_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_tournament_record_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_tournament_record_reviewed_by FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_tournament_record_home ON tournament_record (club_id, deleted, pinned, start_date, tournament_record_id);

CREATE INDEX idx_tournament_record_calendar ON tournament_record (club_id, deleted, start_date, end_date);

CREATE INDEX idx_tournament_record_approval ON tournament_record (club_id, deleted, approval_status, create_date);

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
    CONSTRAINT fk_tournament_application_tournament FOREIGN KEY (tournament_record_id) REFERENCES tournament_record (tournament_record_id),

    CONSTRAINT fk_tournament_application_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_tournament_application_reviewed_by FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_tournament_application_checked_in_by FOREIGN KEY (checked_in_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT uk_tournament_application_finance_payment UNIQUE (finance_payment_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_tournament_application_status ON tournament_application (tournament_record_id, application_status, create_date);

CREATE INDEX idx_tournament_application_waitlist ON tournament_application (
    tournament_record_id,
    application_status,
    waitlist_position,
    tournament_application_id
);

CREATE TABLE IF NOT EXISTS tournament_roster_member (
    tournament_roster_member_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tournament_application_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    roster_role_code VARCHAR(20) NOT NULL DEFAULT 'MEMBER',
    sort_order INT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_tournament_roster_application_profile UNIQUE (tournament_application_id, club_profile_id),
    CONSTRAINT fk_tournament_roster_application FOREIGN KEY (tournament_application_id) REFERENCES tournament_application (tournament_application_id),

    CONSTRAINT fk_tournament_roster_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    KEY idx_tournament_roster_application (tournament_application_id, sort_order, tournament_roster_member_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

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

    CONSTRAINT fk_tournament_schedule_tournament FOREIGN KEY (tournament_record_id) REFERENCES tournament_record (tournament_record_id),
    CONSTRAINT fk_tournament_schedule_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    KEY idx_tournament_schedule_time (tournament_record_id, start_at, tournament_schedule_slot_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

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

    CONSTRAINT fk_bracket_record_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_bracket_record_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_bracket_record_reviewed_by FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_bracket_record_tournament FOREIGN KEY (source_tournament_record_id) REFERENCES tournament_record (tournament_record_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_bracket_record_approval ON bracket_record (club_id, deleted, approval_status, create_date);

CREATE INDEX idx_bracket_record_author ON bracket_record (club_id, author_club_profile_id, deleted, create_date);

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
    CONSTRAINT fk_bracket_participant_record FOREIGN KEY (bracket_record_id) REFERENCES bracket_record (bracket_record_id),

    CONSTRAINT fk_bracket_participant_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_bracket_participant_application FOREIGN KEY (source_tournament_application_id) REFERENCES tournament_application (tournament_application_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_bracket_participant_record ON bracket_participant (bracket_record_id, seed_number, bracket_participant_id);

-- ============================================================
-- Schedule / events
-- Event authors and participants are also club-profile scoped.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_schedule_event (
    creator_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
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
    guest_applications_enabled TINYINT(1) NOT NULL DEFAULT 0,
    participation_enabled TINYINT(1) NOT NULL DEFAULT 0,
    fee_required TINYINT(1) NOT NULL DEFAULT 0,
    fee_amount INT NULL,
    fee_amount_undecided TINYINT(1) NOT NULL DEFAULT 0,
    fee_n_way_split TINYINT(1) NOT NULL DEFAULT 0,
    visibility_status VARCHAR(20) NOT NULL DEFAULT 'CLUB',
    event_status VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED',
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT fk_club_schedule_event_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_club_schedule_event_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_club_schedule_event_notice FOREIGN KEY (linked_notice_id) REFERENCES club_notice (notice_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_schedule_event_club_start ON club_schedule_event (club_id, start_at);

CREATE INDEX idx_club_schedule_event_status ON club_schedule_event (club_id, event_status, start_at);

ALTER TABLE todo_item
ADD CONSTRAINT fk_todo_item_schedule_event FOREIGN KEY (linked_schedule_event_id) REFERENCES club_schedule_event (event_id);

CREATE TABLE IF NOT EXISTS club_event_participant (
    club_event_participant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    participation_status VARCHAR(20) NOT NULL DEFAULT 'GOING',
    waitlist_order BIGINT NULL,
    waitlisted_at DATETIME(6) NULL,
    attendance_status VARCHAR(20) NULL,
    checked_in_at DATETIME NULL,
    verified_by_club_profile_id BIGINT NULL,
    attendance_note VARCHAR(500) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_event_participant_event_profile UNIQUE (event_id, club_profile_id),
    CONSTRAINT fk_club_event_participant_event FOREIGN KEY (event_id) REFERENCES club_schedule_event (event_id),

    CONSTRAINT fk_club_event_participant_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_club_event_participant_verifier FOREIGN KEY (verified_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_event_participant_profile ON club_event_participant (club_profile_id, participation_status);

CREATE INDEX idx_club_event_participant_attendance ON club_event_participant (event_id, attendance_status);

CREATE INDEX idx_club_event_participant_waitlist ON club_event_participant (event_id, participation_status, waitlist_order);

CREATE TABLE IF NOT EXISTS club_schedule_vote (
    creator_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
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

    CONSTRAINT fk_club_schedule_vote_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_club_schedule_vote_author FOREIGN KEY (author_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_club_schedule_vote_notice FOREIGN KEY (linked_notice_id) REFERENCES club_notice (notice_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_schedule_vote_club ON club_schedule_vote (club_id, create_date);

CREATE TABLE IF NOT EXISTS club_schedule_vote_option (
    vote_option_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    vote_id BIGINT NOT NULL,
    option_label VARCHAR(120) NOT NULL,
    sort_order INT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT fk_club_schedule_vote_option_vote FOREIGN KEY (vote_id) REFERENCES club_schedule_vote (vote_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_schedule_vote_option_vote ON club_schedule_vote_option (vote_id, sort_order);

CREATE TABLE IF NOT EXISTS club_schedule_vote_selection (
    vote_selection_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    vote_id BIGINT NOT NULL,
    vote_option_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_schedule_vote_selection_vote_profile UNIQUE (vote_id, club_profile_id),
    CONSTRAINT fk_club_schedule_vote_selection_vote FOREIGN KEY (vote_id) REFERENCES club_schedule_vote (vote_id),

    CONSTRAINT fk_club_schedule_vote_selection_option FOREIGN KEY (vote_option_id) REFERENCES club_schedule_vote_option (vote_option_id),
    CONSTRAINT fk_club_schedule_vote_selection_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_schedule_vote_selection_vote ON club_schedule_vote_selection (vote_id, vote_option_id);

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
    win_rate DECIMAL(5, 2) NOT NULL DEFAULT 0.00,
    streak_count INT NOT NULL DEFAULT 0,
    best_streak_count INT NOT NULL DEFAULT 0,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_member_stat_club_profile UNIQUE (club_id, club_profile_id),
    CONSTRAINT fk_club_member_stat_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_club_member_stat_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_member_stat_rank ON club_member_stat (club_id, rank_position, ranking_points);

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

    CONSTRAINT fk_finance_account_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_finance_account_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_finance_account_club_active ON finance_account (club_id, active, display_name, finance_account_id);

CREATE TABLE IF NOT EXISTS finance_period (
    finance_period_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_operating_term_id BIGINT NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status_code VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    opening_balance DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    closing_balance DECIMAL(14, 2) NULL,
    closed_by_club_profile_id BIGINT NULL,
    closed_at DATETIME NULL,
    note VARCHAR(1000) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_finance_period_club_dates UNIQUE (club_id, start_date, end_date),
    CONSTRAINT fk_finance_period_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_finance_period_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_finance_period_closed_by FOREIGN KEY (closed_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_finance_period_club_status ON finance_period (club_id, status_code, start_date, end_date);

CREATE TABLE IF NOT EXISTS finance_budget (
    finance_budget_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    finance_period_id BIGINT NOT NULL,
    category_code VARCHAR(40) NOT NULL,
    allocated_amount DECIMAL(14, 2) NOT NULL,
    note VARCHAR(500) NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_finance_budget_period_category UNIQUE (finance_period_id, category_code),
    CONSTRAINT fk_finance_budget_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_finance_budget_period FOREIGN KEY (finance_period_id) REFERENCES finance_period (finance_period_id),
    CONSTRAINT fk_finance_budget_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_finance_budget_club_period ON finance_budget (club_id, finance_period_id, category_code);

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
    amount DECIMAL(12, 2) NOT NULL,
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

    CONSTRAINT fk_finance_obligation_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_finance_obligation_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_finance_obligation_period FOREIGN KEY (finance_period_id) REFERENCES finance_period (finance_period_id),
    CONSTRAINT fk_finance_obligation_account FOREIGN KEY (finance_account_id) REFERENCES finance_account (finance_account_id),

    CONSTRAINT fk_finance_obligation_schedule_event FOREIGN KEY (linked_schedule_event_id) REFERENCES club_schedule_event (event_id),
    CONSTRAINT fk_finance_obligation_recurrence_source FOREIGN KEY (recurrence_source_finance_obligation_id) REFERENCES finance_obligation (finance_obligation_id),

    CONSTRAINT fk_finance_obligation_tournament_application FOREIGN KEY (source_tournament_application_id) REFERENCES tournament_application (tournament_application_id),
    CONSTRAINT uk_finance_obligation_recurrence_source UNIQUE (recurrence_source_finance_obligation_id),

    CONSTRAINT uk_finance_obligation_tournament_application UNIQUE (source_tournament_application_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_finance_obligation_club_sort ON finance_obligation (club_id, create_date, finance_obligation_id);

CREATE INDEX idx_finance_obligation_status ON finance_obligation (club_id, status_code, finance_obligation_id);

CREATE INDEX idx_finance_obligation_period ON finance_obligation (finance_period_id, status_code, finance_obligation_id);

CREATE INDEX idx_finance_obligation_recurrence ON finance_obligation (club_id, recurrence_frequency, recurrence_end_date, finance_obligation_id);

CREATE TABLE IF NOT EXISTS finance_payment (
    finance_payment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    finance_obligation_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    finance_account_id BIGINT NULL,
    amount DECIMAL(12, 2) NOT NULL,
    currency_code VARCHAR(10) NOT NULL DEFAULT 'KRW',
    payment_status_code VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    paid_at DATETIME NULL,
    payment_method_code VARCHAR(20) NULL,
    note VARCHAR(500) NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_finance_payment_obligation_profile UNIQUE (finance_obligation_id, club_profile_id),
    CONSTRAINT fk_finance_payment_obligation FOREIGN KEY (finance_obligation_id) REFERENCES finance_obligation (finance_obligation_id),

    CONSTRAINT fk_finance_payment_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_finance_payment_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_finance_payment_account FOREIGN KEY (finance_account_id) REFERENCES finance_account (finance_account_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_finance_payment_status ON finance_payment (club_id, payment_status_code, finance_obligation_id);

ALTER TABLE tournament_application
ADD CONSTRAINT fk_tournament_application_finance_payment FOREIGN KEY (finance_payment_id) REFERENCES finance_payment (finance_payment_id);

CREATE TABLE IF NOT EXISTS finance_request (
    finance_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    requester_club_profile_id BIGINT NOT NULL,
    request_type_code VARCHAR(30) NOT NULL,
    title VARCHAR(200) NOT NULL,
    amount DECIMAL(12, 2) NOT NULL,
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

    CONSTRAINT fk_finance_request_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_finance_request_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_finance_request_reviewed_by FOREIGN KEY (reviewed_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_finance_request_schedule_event FOREIGN KEY (linked_schedule_event_id) REFERENCES club_schedule_event (event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_finance_request_club_status ON finance_request (club_id, status_code, finance_request_id);

CREATE INDEX idx_finance_request_requester_status ON finance_request (requester_club_profile_id, status_code, finance_request_id);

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
    amount DECIMAL(12, 2) NOT NULL,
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

    CONSTRAINT fk_finance_expense_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_finance_expense_entered_by FOREIGN KEY (entered_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_finance_expense_source_request FOREIGN KEY (source_finance_request_id) REFERENCES finance_request (finance_request_id),
    CONSTRAINT fk_finance_expense_period FOREIGN KEY (finance_period_id) REFERENCES finance_period (finance_period_id),

    CONSTRAINT fk_finance_expense_account FOREIGN KEY (finance_account_id) REFERENCES finance_account (finance_account_id),
    CONSTRAINT fk_finance_expense_schedule_event FOREIGN KEY (linked_schedule_event_id) REFERENCES club_schedule_event (event_id),

    CONSTRAINT fk_finance_expense_voided_by FOREIGN KEY (voided_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT uk_finance_expense_source_request UNIQUE (source_finance_request_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_finance_expense_club_spent ON finance_expense (club_id, spent_at, finance_expense_id);

CREATE INDEX idx_finance_expense_period_category ON finance_expense (finance_period_id, status_code, category_code, spent_at);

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
    previous_amount DECIMAL(14, 2) NOT NULL,
    next_amount DECIMAL(14, 2) NULL,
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

    CONSTRAINT fk_finance_expense_revision_expense FOREIGN KEY (finance_expense_id) REFERENCES finance_expense (finance_expense_id),
    CONSTRAINT fk_finance_expense_revision_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_finance_expense_revision_revised_by FOREIGN KEY (revised_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_finance_expense_revision_previous_event FOREIGN KEY (previous_schedule_event_id) REFERENCES club_schedule_event (event_id),

    CONSTRAINT fk_finance_expense_revision_next_event FOREIGN KEY (next_schedule_event_id) REFERENCES club_schedule_event (event_id),
    CONSTRAINT fk_finance_expense_revision_previous_account FOREIGN KEY (previous_finance_account_id) REFERENCES finance_account (finance_account_id),

    CONSTRAINT fk_finance_expense_revision_next_account FOREIGN KEY (next_finance_account_id) REFERENCES finance_account (finance_account_id),
    CONSTRAINT fk_finance_expense_revision_previous_period FOREIGN KEY (previous_finance_period_id) REFERENCES finance_period (finance_period_id),

    CONSTRAINT fk_finance_expense_revision_next_period FOREIGN KEY (next_finance_period_id) REFERENCES finance_period (finance_period_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_finance_expense_revision_expense ON finance_expense_revision (finance_expense_id, finance_expense_revision_id);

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

    CONSTRAINT fk_dashboard_widget_required_feature FOREIGN KEY (required_feature_key) REFERENCES feature_catalog (feature_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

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
    CONSTRAINT fk_club_dashboard_widget_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_club_dashboard_widget_catalog FOREIGN KEY (widget_key) REFERENCES dashboard_widget_catalog (widget_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_dashboard_widget_sort ON club_dashboard_widget (club_id, visibility_scope, enabled, sort_order);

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
    CONSTRAINT fk_club_operating_term_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_club_operating_term_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_club_operating_term_activated_by FOREIGN KEY (activated_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_club_operating_term_closed_by FOREIGN KEY (closed_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_operating_term_status ON club_operating_term (club_id, status_code, start_date, club_operating_term_id);

CREATE TABLE IF NOT EXISTS club_term_metrics_snapshot (
    club_operating_term_id BIGINT PRIMARY KEY,
    todo_count INT NOT NULL,
    schedule_count INT NOT NULL,
    tournament_count INT NOT NULL,
    finance_obligation_count INT NOT NULL,
    finance_request_count INT NOT NULL,
    finance_expense_amount DECIMAL(20, 2) NOT NULL,
    currency_code VARCHAR(3) NOT NULL,
    snapshot_source VARCHAR(20) NOT NULL,
    recorded_at DATETIME NOT NULL,
    criteria_version INT NOT NULL,

    CONSTRAINT fk_club_term_metrics_term FOREIGN KEY (club_operating_term_id) REFERENCES club_operating_term (club_operating_term_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

ALTER TABLE finance_period
ADD CONSTRAINT fk_finance_period_operating_term FOREIGN KEY (club_operating_term_id) REFERENCES club_operating_term (club_operating_term_id);

CREATE TABLE IF NOT EXISTS club_term_executive_assignment (
    club_term_executive_assignment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_operating_term_id BIGINT NOT NULL,
    club_member_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    club_position_id BIGINT NOT NULL,
    member_name_snapshot VARCHAR(200) NULL,
    position_name_snapshot VARCHAR(200) NULL,
    responsibility VARCHAR(1000) NULL,
    sort_order INT NOT NULL DEFAULT 0,
    created_by_club_profile_id BIGINT NOT NULL,
    updated_by_club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_club_term_executive_member_position UNIQUE (club_operating_term_id, club_member_id, club_position_id),
    CONSTRAINT fk_club_term_executive_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_club_term_executive_term FOREIGN KEY (club_operating_term_id) REFERENCES club_operating_term (club_operating_term_id),
    CONSTRAINT fk_club_term_executive_member FOREIGN KEY (club_member_id) REFERENCES club_member (club_member_id),

    CONSTRAINT fk_club_term_executive_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_club_term_executive_position FOREIGN KEY (club_position_id) REFERENCES club_position (club_position_id),

    CONSTRAINT fk_club_term_executive_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_club_term_executive_updated_by FOREIGN KEY (updated_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_term_executive_roster ON club_term_executive_assignment (club_operating_term_id, sort_order, club_term_executive_assignment_id);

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
    CONSTRAINT fk_club_term_carryover_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_club_term_carryover_from_term FOREIGN KEY (from_term_id) REFERENCES club_operating_term (club_operating_term_id),
    CONSTRAINT fk_club_term_carryover_to_term FOREIGN KEY (to_term_id) REFERENCES club_operating_term (club_operating_term_id),

    CONSTRAINT fk_club_term_carryover_transferred_by FOREIGN KEY (transferred_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_club_term_carryover_resolved_by FOREIGN KEY (resolved_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_term_carryover_status ON club_term_carryover_item (club_id, to_term_id, status_code, due_at, club_term_carryover_item_id);

CREATE TABLE IF NOT EXISTS club_handover_note (
    club_handover_note_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    from_term_id BIGINT NULL,
    to_term_id BIGINT NULL,
    club_position_id BIGINT NULL,
    assigned_club_profile_id BIGINT NULL,
    references_json TEXT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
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

    CONSTRAINT fk_club_handover_note_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_club_handover_note_from_term FOREIGN KEY (from_term_id) REFERENCES club_operating_term (club_operating_term_id),

    CONSTRAINT fk_club_handover_note_to_term FOREIGN KEY (to_term_id) REFERENCES club_operating_term (club_operating_term_id),
    CONSTRAINT fk_club_handover_note_position FOREIGN KEY (club_position_id) REFERENCES club_position (club_position_id),

    CONSTRAINT fk_club_handover_note_assignee FOREIGN KEY (assigned_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_club_handover_note_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_club_handover_note_acknowledged_by FOREIGN KEY (acknowledged_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_club_handover_note_deleted_by FOREIGN KEY (deleted_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_handover_note_feed ON club_handover_note (club_id, deleted, status_code, due_at, club_handover_note_id);

CREATE INDEX idx_club_handover_note_terms ON club_handover_note (club_id, from_term_id, to_term_id, deleted);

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

    CONSTRAINT fk_decision_record_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_decision_record_term FOREIGN KEY (club_operating_term_id) REFERENCES club_operating_term (club_operating_term_id),

    CONSTRAINT fk_decision_record_supersedes FOREIGN KEY (supersedes_decision_record_id) REFERENCES decision_record (decision_record_id),
    CONSTRAINT fk_decision_record_created_by FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_decision_record_confirmed_by FOREIGN KEY (confirmed_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_decision_record_archived_by FOREIGN KEY (archived_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_decision_record_deleted_by FOREIGN KEY (deleted_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_decision_record_feed ON decision_record (club_id, deleted, status_code, confirmed_at, decision_record_id);

CREATE INDEX idx_decision_record_review ON decision_record (club_id, deleted, status_code, review_date, decision_record_id);

CREATE INDEX idx_decision_record_term ON decision_record (club_id, club_operating_term_id, status_code, decision_record_id);

ALTER TABLE todo_item
ADD CONSTRAINT fk_todo_item_decision_record FOREIGN KEY (linked_decision_record_id) REFERENCES decision_record (decision_record_id);

CREATE TABLE IF NOT EXISTS decision_participant (
    decision_participant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    decision_record_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    participant_role VARCHAR(20) NOT NULL,
    display_name_snapshot VARCHAR(100) NOT NULL,
    create_date DATETIME NOT NULL,
    update_date DATETIME NOT NULL,

    CONSTRAINT uk_decision_participant_profile UNIQUE (decision_record_id, club_profile_id),
    CONSTRAINT fk_decision_participant_record FOREIGN KEY (decision_record_id) REFERENCES decision_record (decision_record_id),

    CONSTRAINT fk_decision_participant_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_decision_participant_profile ON decision_participant (club_profile_id, decision_record_id);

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
    CONSTRAINT fk_decision_resource_link_record FOREIGN KEY (decision_record_id) REFERENCES decision_record (decision_record_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_decision_resource_target ON decision_resource_link (resource_type, resource_id, decision_record_id);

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
    CONSTRAINT fk_club_notification_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id),

    CONSTRAINT fk_club_notification_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_notification_recipient_feed ON club_notification (profile_id, club_notification_id);

CREATE INDEX idx_club_notification_recipient_unread ON club_notification (profile_id, read_at, club_notification_id);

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
    CONSTRAINT fk_resource_attachment_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_resource_attachment_uploader FOREIGN KEY (uploader_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_resource_attachment_deleter FOREIGN KEY (deleted_by_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_resource_attachment_target ON resource_attachment (club_id, resource_type, resource_id, deleted, resource_attachment_id);

CREATE INDEX idx_resource_attachment_uploader ON resource_attachment (uploader_club_profile_id, deleted, resource_attachment_id);

-- ============================================================
-- Club activity log
-- Recent activity is stored as an append-only stream for admin home
-- and future audit-style views. Actor is the user who triggered the
-- action, detail is a human-readable sentence, and status stores outcome.
-- ============================================================
CREATE TABLE IF NOT EXISTS club_activity_log (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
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

    CONSTRAINT fk_club_activity_log_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_club_activity_log_member FOREIGN KEY (actor_club_member_id) REFERENCES club_member (club_member_id),

    CONSTRAINT fk_club_activity_log_profile FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE INDEX idx_club_activity_log_recent ON club_activity_log (club_id, create_date, club_activity_log_id);

CREATE INDEX idx_club_activity_log_status ON club_activity_log (club_id, status_code, create_date);

-- Integrated More operations: semo_equipment_reservation_apply.sql
-- Additive install only. Existing records are preserved; no backfill is required.
-- Roll back application code or disable the features; keep these tables for audit/history.
-- Apply to an existing database separately from semo_ddl_all.sql.
CREATE TABLE IF NOT EXISTS equipment_item (
    equipment_item_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(1000) NULL,
    location VARCHAR(200) NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (equipment_item_id),
    UNIQUE KEY uk_equipment_item_club (equipment_item_id, club_id),
    KEY idx_equipment_item_catalog (club_id, active, equipment_item_id),

    CONSTRAINT fk_equipment_item_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS reservation_space (
    reservation_space_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(1000) NULL,
    location VARCHAR(200) NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (reservation_space_id),
    UNIQUE KEY uk_reservation_space_club (reservation_space_id, club_id),
    KEY idx_reservation_space_catalog (club_id, active, reservation_space_id),

    CONSTRAINT fk_reservation_space_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS equipment_loan (
    equipment_loan_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    equipment_item_id BIGINT NOT NULL,
    requester_club_profile_id BIGINT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    due_at DATETIME(6) NOT NULL,
    purpose VARCHAR(500) NOT NULL,
    review_note VARCHAR(500) NULL,
    processed_by_club_profile_id BIGINT NULL,
    processed_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (equipment_loan_id),
    KEY idx_equipment_loan_queue (club_id, status_code, equipment_loan_id),
    KEY idx_equipment_loan_mine (club_id, requester_club_profile_id, equipment_loan_id),
    KEY idx_equipment_loan_resource (equipment_item_id, status_code, due_at),

    CONSTRAINT fk_equipment_loan_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_equipment_loan_resource FOREIGN KEY (equipment_item_id, club_id) REFERENCES equipment_item (equipment_item_id, club_id),

    CONSTRAINT fk_equipment_loan_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_equipment_loan_processor FOREIGN KEY (processed_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_equipment_loan_status CHECK (
        status_code IN ('REQUESTED', 'APPROVED', 'BORROWED', 'RETURNED', 'REJECTED', 'CANCELLED')
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS space_reservation (
    space_reservation_id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    reservation_space_id BIGINT NOT NULL,
    requester_club_profile_id BIGINT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    start_at DATETIME(6) NOT NULL,
    end_at DATETIME(6) NOT NULL,
    purpose VARCHAR(500) NOT NULL,
    review_note VARCHAR(500) NULL,
    processed_by_club_profile_id BIGINT NULL,
    processed_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (space_reservation_id),
    KEY idx_space_reservation_queue (club_id, status_code, space_reservation_id),
    KEY idx_space_reservation_mine (club_id, requester_club_profile_id, space_reservation_id),
    KEY idx_space_reservation_resource (reservation_space_id, status_code, start_at, end_at),

    CONSTRAINT fk_space_reservation_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_space_reservation_resource FOREIGN KEY (reservation_space_id, club_id) REFERENCES reservation_space (reservation_space_id, club_id),

    CONSTRAINT fk_space_reservation_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_space_reservation_processor FOREIGN KEY (processed_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_space_reservation_status CHECK (status_code IN ('REQUESTED', 'APPROVED', 'REJECTED', 'CANCELLED', 'COMPLETED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Integrated More operations: semo_documents_lostfound_apply.sql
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

-- Integrated More operations: semo_groupbuy_apply.sql
-- Additive GROUP_BUY schema. Existing data is retained.
CREATE TABLE IF NOT EXISTS group_buy_campaign (
    group_buy_campaign_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    payment_instructions VARCHAR(1000) NOT NULL,
    pickup_instructions VARCHAR(1000) NOT NULL,
    closes_at DATETIME NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    cancel_reason VARCHAR(500) NOT NULL,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT fk_group_buy_campaign_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_group_buy_campaign_creator FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_group_buy_campaign_club (club_id, status_code, group_buy_campaign_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS group_buy_option (
    group_buy_option_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_buy_campaign_id BIGINT NOT NULL,
    name VARCHAR(80) NOT NULL,
    unit_price DECIMAL(12, 2) NOT NULL,
    quantity_limit INT NOT NULL,
    sort_order INT NOT NULL,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT fk_group_buy_option_campaign FOREIGN KEY (group_buy_campaign_id) REFERENCES group_buy_campaign (group_buy_campaign_id),

    INDEX idx_group_buy_option_campaign (group_buy_campaign_id, sort_order)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS group_buy_order (
    group_buy_order_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_buy_campaign_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    group_buy_option_id BIGINT NOT NULL,
    option_name VARCHAR(80) NOT NULL,
    unit_price DECIMAL(12, 2) NOT NULL,
    quantity INT NOT NULL,
    total_amount DECIMAL(16, 2) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    distributed_by_club_profile_id BIGINT NULL,
    distributed_at DATETIME NULL,
    closure_reason VARCHAR(500) NOT NULL DEFAULT '',
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uk_group_buy_order_member UNIQUE (group_buy_campaign_id, club_profile_id),
    CONSTRAINT fk_group_buy_order_campaign FOREIGN KEY (group_buy_campaign_id) REFERENCES group_buy_campaign (group_buy_campaign_id),

    CONSTRAINT fk_group_buy_order_option FOREIGN KEY (group_buy_option_id) REFERENCES group_buy_option (group_buy_option_id),
    CONSTRAINT fk_group_buy_order_member FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_group_buy_order_distributor FOREIGN KEY (distributed_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_group_buy_order_campaign (group_buy_campaign_id, status_code, group_buy_order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive CONSUMABLE_STOCK schema. Keep all three tables on application rollback.
-- Run on the intended SEMO schema; no existing activation or historical row is modified.
CREATE TABLE IF NOT EXISTS consumable_item (
    consumable_item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(1000) NOT NULL DEFAULT '',
    location VARCHAR(200) NULL,
    unit VARCHAR(20) NOT NULL,
    quantity INT NOT NULL DEFAULT 0,
    low_stock_threshold INT NOT NULL DEFAULT 0,
    active BIT NOT NULL DEFAULT TRUE,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uk_consumable_item_club UNIQUE (consumable_item_id, club_id),
    CONSTRAINT fk_consumable_item_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT ck_consumable_item_quantity CHECK (quantity BETWEEN 0 AND 1000000),
    CONSTRAINT ck_consumable_item_threshold CHECK (low_stock_threshold BETWEEN 0 AND 1000000),

    INDEX idx_consumable_item_catalog (club_id, active, consumable_item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS consumable_request (
    consumable_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    consumable_item_id BIGINT NOT NULL,
    requester_club_profile_id BIGINT NOT NULL,
    item_name VARCHAR(120) NOT NULL,
    unit VARCHAR(20) NOT NULL,
    quantity INT NOT NULL,
    purpose VARCHAR(500) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    review_note VARCHAR(500) NOT NULL DEFAULT '',
    processed_by_club_profile_id BIGINT NULL,
    processed_at DATETIME NULL,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uk_consumable_request_resource UNIQUE (consumable_request_id, consumable_item_id, club_id),
    CONSTRAINT fk_consumable_request_item FOREIGN KEY (consumable_item_id, club_id) REFERENCES consumable_item (consumable_item_id, club_id),

    CONSTRAINT fk_consumable_request_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_consumable_request_processor FOREIGN KEY (processed_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_consumable_request_quantity CHECK (quantity BETWEEN 1 AND 1000000),
    CONSTRAINT ck_consumable_request_status CHECK (status_code IN ('REQUESTED', 'FULFILLED', 'REJECTED', 'CANCELLED')),

    INDEX idx_consumable_request_queue (club_id, status_code, consumable_request_id),
    INDEX idx_consumable_request_member (club_id, requester_club_profile_id, consumable_request_id),
    INDEX idx_consumable_request_item (consumable_item_id, status_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS consumable_movement (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    consumable_movement_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    consumable_item_id BIGINT NOT NULL,
    item_name VARCHAR(120) NOT NULL,
    unit VARCHAR(20) NOT NULL,
    type_code VARCHAR(20) NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    quantity INT NOT NULL,
    expected_quantity INT NULL,
    delta INT NOT NULL,
    balance_after INT NOT NULL,
    reason VARCHAR(500) NOT NULL,
    consumable_request_id BIGINT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    create_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_date DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uk_consumable_movement_operation UNIQUE (club_id, operation_key),
    CONSTRAINT uk_consumable_movement_request UNIQUE (consumable_request_id),

    CONSTRAINT fk_consumable_movement_item FOREIGN KEY (consumable_item_id, club_id) REFERENCES consumable_item (consumable_item_id, club_id),
    CONSTRAINT fk_consumable_movement_request FOREIGN KEY (consumable_request_id, consumable_item_id, club_id) REFERENCES consumable_request (consumable_request_id, consumable_item_id, club_id),

    CONSTRAINT fk_consumable_movement_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_consumable_movement_type CHECK (type_code IN ('RECEIPT', 'ADJUSTMENT', 'FULFILLMENT')),

    CONSTRAINT ck_consumable_movement_quantity CHECK (quantity BETWEEN 0 AND 1000000),
    CONSTRAINT ck_consumable_movement_expected CHECK (
        expected_quantity IS NULL
        OR expected_quantity BETWEEN 0 AND 1000000
    ),
    CONSTRAINT ck_consumable_movement_delta CHECK (
        delta BETWEEN -1000000 AND 1000000
        AND delta <> 0
    ),
    CONSTRAINT ck_consumable_movement_balance CHECK (balance_after BETWEEN 0 AND 1000000),

    CONSTRAINT ck_consumable_movement_request_type CHECK (
        (
            type_code = 'FULFILLMENT'
            AND consumable_request_id IS NOT NULL
            AND delta < 0
        )
        OR (
            type_code IN ('RECEIPT', 'ADJUSTMENT')
            AND consumable_request_id IS NULL
        )
    ),
    INDEX idx_consumable_movement_history (club_id, consumable_item_id, consumable_movement_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive FACILITY_MAINTENANCE schema; keep all five tables on application rollback.
-- Execute within the intended SEMO schema. Existing activation, grants and history are preserved.
CREATE TABLE IF NOT EXISTS maintenance_facility (
    maintenance_facility_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    name VARCHAR(120) NOT NULL,
    location VARCHAR(200) NOT NULL DEFAULT '',
    checklist VARCHAR(1000) NOT NULL,
    inspection_interval_days INT NOT NULL,
    next_inspection_due_date DATE NOT NULL,
    last_inspected_at DATETIME(6) NULL,
    active BIT NOT NULL DEFAULT TRUE,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_maintenance_facility_club UNIQUE (maintenance_facility_id, club_id),
    CONSTRAINT fk_maintenance_facility_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT ck_maintenance_facility_interval CHECK (inspection_interval_days BETWEEN 1 AND 365),
    CONSTRAINT ck_maintenance_facility_version CHECK (row_version >= 0),

    INDEX idx_maintenance_facility_due (club_id, active, next_inspection_due_date, maintenance_facility_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS maintenance_ticket (
    maintenance_ticket_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    maintenance_facility_id BIGINT NOT NULL,
    facility_name VARCHAR(120) NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    status_code VARCHAR(30) NOT NULL,
    reporter_club_profile_id BIGINT NOT NULL,
    reporter_name VARCHAR(100) NOT NULL,
    assignee_club_profile_id BIGINT NULL,
    assignee_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_maintenance_ticket_club UNIQUE (maintenance_ticket_id, club_id),
    CONSTRAINT uk_maintenance_ticket_facility UNIQUE (maintenance_ticket_id, maintenance_facility_id, club_id),

    CONSTRAINT fk_maintenance_ticket_facility FOREIGN KEY (maintenance_facility_id, club_id) REFERENCES maintenance_facility (maintenance_facility_id, club_id),
    CONSTRAINT fk_maintenance_ticket_reporter FOREIGN KEY (reporter_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_maintenance_ticket_assignee FOREIGN KEY (assignee_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_maintenance_ticket_status CHECK (
        status_code IN ('RECEIVED', 'IN_PROGRESS', 'AWAITING_VERIFICATION', 'RESOLVED', 'CANCELLED')
    ),
    CONSTRAINT ck_maintenance_ticket_version CHECK (row_version >= 0),

    INDEX idx_maintenance_ticket_queue (club_id, status_code, maintenance_ticket_id),
    INDEX idx_maintenance_ticket_reporter (club_id, reporter_club_profile_id, maintenance_ticket_id),
    INDEX idx_maintenance_ticket_assignee (club_id, assignee_club_profile_id, maintenance_ticket_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS maintenance_inspection (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    maintenance_inspection_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    maintenance_facility_id BIGINT NOT NULL,
    facility_name VARCHAR(120) NOT NULL,
    checklist VARCHAR(1000) NOT NULL,
    result_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    inspected_at DATETIME(6) NOT NULL,
    previous_due_date DATE NOT NULL,
    next_due_date DATE NOT NULL,
    maintenance_ticket_id BIGINT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_maintenance_inspection_club UNIQUE (maintenance_inspection_id, club_id),
    CONSTRAINT fk_maintenance_inspection_facility FOREIGN KEY (maintenance_facility_id, club_id) REFERENCES maintenance_facility (maintenance_facility_id, club_id),

    CONSTRAINT fk_maintenance_inspection_ticket FOREIGN KEY (maintenance_ticket_id, maintenance_facility_id, club_id)
        REFERENCES maintenance_ticket (maintenance_ticket_id, maintenance_facility_id, club_id),
    CONSTRAINT fk_maintenance_inspection_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_maintenance_inspection_result CHECK (
        (
            result_code = 'PASS'
            AND maintenance_ticket_id IS NULL
        )
        OR (
            result_code = 'ISSUE'
            AND maintenance_ticket_id IS NOT NULL
        )
    ),
    INDEX idx_maintenance_inspection_history (club_id, maintenance_facility_id, maintenance_inspection_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS maintenance_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    maintenance_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    maintenance_ticket_id BIGINT NOT NULL,
    action_code VARCHAR(30) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    from_status_code VARCHAR(30) NOT NULL,
    to_status_code VARCHAR(30) NOT NULL,
    assignee_club_profile_id BIGINT NULL,
    assignee_name VARCHAR(100) NOT NULL DEFAULT '',
    actor_club_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_maintenance_event_club UNIQUE (maintenance_event_id, club_id),
    CONSTRAINT uk_maintenance_event_version UNIQUE (maintenance_ticket_id, row_version),

    CONSTRAINT fk_maintenance_event_ticket FOREIGN KEY (maintenance_ticket_id, club_id) REFERENCES maintenance_ticket (maintenance_ticket_id, club_id),
    CONSTRAINT fk_maintenance_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_maintenance_event_assignee FOREIGN KEY (assignee_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_maintenance_event_action CHECK (
        action_code IN ('REPORT', 'ASSIGN', 'SUBMIT_REPAIR', 'VERIFY', 'REWORK', 'CANCEL')
    ),
    CONSTRAINT ck_maintenance_event_version CHECK (row_version >= 0),

    INDEX idx_maintenance_event_history (club_id, maintenance_ticket_id, maintenance_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS maintenance_operation (
    maintenance_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    command_code VARCHAR(30) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    maintenance_ticket_id BIGINT NULL,
    maintenance_event_id BIGINT NULL,
    maintenance_inspection_id BIGINT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_maintenance_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_maintenance_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_maintenance_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_maintenance_operation_ticket FOREIGN KEY (maintenance_ticket_id, club_id) REFERENCES maintenance_ticket (maintenance_ticket_id, club_id),

    CONSTRAINT fk_maintenance_operation_event FOREIGN KEY (maintenance_event_id, club_id) REFERENCES maintenance_event (maintenance_event_id, club_id),
    CONSTRAINT fk_maintenance_operation_inspection FOREIGN KEY (maintenance_inspection_id, club_id) REFERENCES maintenance_inspection (maintenance_inspection_id, club_id),

    CONSTRAINT ck_maintenance_operation_result CHECK (
        (
            command_code = 'REPORT'
            AND maintenance_ticket_id IS NOT NULL
            AND maintenance_event_id IS NULL
            AND maintenance_inspection_id IS NULL
        )
        OR (
            command_code = 'EVENT'
            AND maintenance_ticket_id IS NOT NULL
            AND maintenance_event_id IS NOT NULL
            AND maintenance_inspection_id IS NULL
        )
        OR (
            command_code = 'INSPECTION'
            AND maintenance_inspection_id IS NOT NULL
            AND maintenance_event_id IS NULL
        )
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive SHIFT_DUTY schema. Keep all five tables when rolling back the application.
-- Run only in the intended SEMO schema; existing activation, permissions and historical rows are preserved.
CREATE TABLE IF NOT EXISTS duty_shift (
    duty_shift_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    location VARCHAR(200) NOT NULL DEFAULT '',
    instructions VARCHAR(1000) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    capacity INT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_duty_shift_club UNIQUE (duty_shift_id, club_id),
    CONSTRAINT fk_duty_shift_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT ck_duty_shift_capacity CHECK (capacity BETWEEN 1 AND 50),
    CONSTRAINT ck_duty_shift_version CHECK (row_version >= 0),

    CONSTRAINT ck_duty_shift_time CHECK (ends_at > starts_at),
    CONSTRAINT ck_duty_shift_status CHECK (status_code IN ('OPEN', 'COMPLETED', 'CANCELLED')),

    INDEX idx_duty_shift_queue (club_id, status_code, starts_at, ends_at, duty_shift_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS duty_assignment (
    duty_assignment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    duty_shift_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_duty_assignment_scope UNIQUE (duty_assignment_id, duty_shift_id, club_id),
    CONSTRAINT fk_duty_assignment_shift FOREIGN KEY (duty_shift_id, club_id) REFERENCES duty_shift (duty_shift_id, club_id),

    CONSTRAINT fk_duty_assignment_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_duty_assignment_status CHECK (status_code IN ('ACTIVE', 'RELEASED', 'COMPLETED')),

    INDEX idx_duty_assignment_roster (duty_shift_id, status_code, club_profile_id),
    INDEX idx_duty_assignment_person (club_id, club_profile_id, status_code, duty_shift_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS duty_request (
    duty_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    duty_shift_id BIGINT NOT NULL,
    kind VARCHAR(20) NOT NULL,
    status_code VARCHAR(30) NOT NULL,
    from_assignment_id BIGINT NULL,
    requester_club_profile_id BIGINT NOT NULL,
    requester_name VARCHAR(100) NOT NULL,
    candidate_club_profile_id BIGINT NULL,
    candidate_name VARCHAR(100) NOT NULL DEFAULT '',
    note VARCHAR(1000) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_duty_request_scope UNIQUE (duty_request_id, duty_shift_id, club_id),
    CONSTRAINT fk_duty_request_shift FOREIGN KEY (duty_shift_id, club_id) REFERENCES duty_shift (duty_shift_id, club_id),

    CONSTRAINT fk_duty_request_assignment FOREIGN KEY (from_assignment_id, duty_shift_id, club_id) REFERENCES duty_assignment (duty_assignment_id, duty_shift_id, club_id),
    CONSTRAINT fk_duty_request_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_duty_request_candidate FOREIGN KEY (candidate_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_duty_request_kind CHECK (
        (
            kind = 'JOIN'
            AND from_assignment_id IS NULL
            AND candidate_club_profile_id IS NOT NULL
            AND candidate_club_profile_id = requester_club_profile_id
        )
        OR (
            kind = 'REPLACEMENT'
            AND from_assignment_id IS NOT NULL
            AND (
                candidate_club_profile_id IS NULL
                OR candidate_club_profile_id <> requester_club_profile_id
            )
        )
    ),
    CONSTRAINT ck_duty_request_status CHECK (status_code IN ('OPEN', 'REVIEW_PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),

    CONSTRAINT ck_duty_request_candidate CHECK (
        (
            status_code <> 'OPEN'
            OR (
                kind = 'REPLACEMENT'
                AND candidate_club_profile_id IS NULL
            )
        )
        AND (
            status_code NOT IN ('REVIEW_PENDING', 'APPROVED', 'REJECTED')
            OR candidate_club_profile_id IS NOT NULL
        )
    ),
    INDEX idx_duty_request_queue (club_id, status_code, candidate_club_profile_id, duty_shift_id),
    INDEX idx_duty_request_shift (duty_shift_id, status_code, duty_request_id),
    INDEX idx_duty_request_candidate (duty_shift_id, candidate_club_profile_id, status_code),
    INDEX idx_duty_request_requester (duty_shift_id, requester_club_profile_id, duty_request_id),
    INDEX idx_duty_request_replacement (from_assignment_id, status_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS duty_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    duty_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    duty_shift_id BIGINT NOT NULL,
    duty_request_id BIGINT NULL,
    duty_assignment_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(30) NOT NULL,
    to_status_code VARCHAR(30) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    requester_club_profile_id BIGINT NULL,
    candidate_club_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    subject_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_duty_event_club UNIQUE (duty_event_id, club_id),
    CONSTRAINT fk_duty_event_shift FOREIGN KEY (duty_shift_id, club_id) REFERENCES duty_shift (duty_shift_id, club_id),

    CONSTRAINT fk_duty_event_request FOREIGN KEY (duty_request_id, duty_shift_id, club_id) REFERENCES duty_request (duty_request_id, duty_shift_id, club_id),
    CONSTRAINT fk_duty_event_assignment FOREIGN KEY (duty_assignment_id, duty_shift_id, club_id) REFERENCES duty_assignment (duty_assignment_id, duty_shift_id, club_id),

    CONSTRAINT fk_duty_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_duty_event_requester FOREIGN KEY (requester_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_duty_event_candidate FOREIGN KEY (candidate_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_duty_event_version CHECK (row_version >= 0),

    CONSTRAINT ck_duty_event_action CHECK (
        action_code IN (
            'CREATE',
            'UPDATE',
            'APPLY',
            'REQUEST_REPLACEMENT',
            'OFFER_REPLACEMENT',
            'WITHDRAW_OFFER',
            'APPROVE',
            'REJECT',
            'CANCEL_REQUEST',
            'UNASSIGN',
            'COMPLETE_SHIFT',
            'CANCEL_SHIFT',
            'COMPLETE_ASSIGNMENT',
            'RELEASE_ASSIGNMENT'
        )
    ),
    INDEX idx_duty_event_history (duty_shift_id, duty_event_id),
    INDEX idx_duty_event_actor (duty_shift_id, actor_club_profile_id, duty_event_id),
    INDEX idx_duty_event_requester (duty_shift_id, requester_club_profile_id, duty_event_id),
    INDEX idx_duty_event_candidate (duty_shift_id, candidate_club_profile_id, duty_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS duty_operation (
    duty_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    duty_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_duty_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_duty_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_duty_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_duty_operation_event FOREIGN KEY (duty_event_id, club_id) REFERENCES duty_event (duty_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive CARPOOL schema. Preserve all four tables when rolling back the application.
-- Apply to the intended SEMO schema only; existing activation, grants, private data and historical rows remain intact.
CREATE TABLE IF NOT EXISTS carpool_ride (
    carpool_ride_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    driver_club_profile_id BIGINT NOT NULL,
    driver_name VARCHAR(100) NOT NULL,
    title VARCHAR(120) NOT NULL,
    origin_area VARCHAR(120) NOT NULL,
    destination_area VARCHAR(120) NOT NULL,
    instructions VARCHAR(1000) NOT NULL,
    meeting_details VARCHAR(2000) NOT NULL,
    departs_at DATETIME(6) NOT NULL,
    arrives_at DATETIME(6) NOT NULL,
    passenger_seats INT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_carpool_ride_club UNIQUE (carpool_ride_id, club_id),
    CONSTRAINT fk_carpool_ride_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_carpool_ride_driver FOREIGN KEY (driver_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_carpool_ride_seats CHECK (passenger_seats BETWEEN 1 AND 8),

    CONSTRAINT ck_carpool_ride_version CHECK (row_version >= 0),
    CONSTRAINT ck_carpool_ride_time CHECK (arrives_at > departs_at),

    CONSTRAINT ck_carpool_ride_status CHECK (status_code IN ('OPEN', 'COMPLETED', 'CANCELLED')),

    INDEX idx_carpool_ride_queue (club_id, status_code, departs_at, arrives_at, carpool_ride_id),
    INDEX idx_carpool_ride_driver (club_id, driver_club_profile_id, status_code, departs_at, arrives_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS carpool_request (
    carpool_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    carpool_ride_id BIGINT NOT NULL,
    rider_club_profile_id BIGINT NOT NULL,
    rider_name VARCHAR(100) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_carpool_request_scope UNIQUE (carpool_request_id, carpool_ride_id, club_id),
    CONSTRAINT fk_carpool_request_ride FOREIGN KEY (carpool_ride_id, club_id) REFERENCES carpool_ride (carpool_ride_id, club_id),

    CONSTRAINT fk_carpool_request_rider FOREIGN KEY (rider_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_carpool_request_status CHECK (status_code IN ('REQUESTED', 'APPROVED', 'REJECTED', 'CANCELLED', 'COMPLETED')),

    INDEX idx_carpool_request_queue (club_id, status_code, carpool_ride_id),
    INDEX idx_carpool_request_ride (carpool_ride_id, status_code, carpool_request_id),
    INDEX idx_carpool_request_rider (carpool_ride_id, rider_club_profile_id, status_code),
    INDEX idx_carpool_request_person (club_id, rider_club_profile_id, status_code, carpool_ride_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS carpool_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    carpool_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    carpool_ride_id BIGINT NOT NULL,
    carpool_request_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(20) NOT NULL,
    to_status_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    subject_club_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    subject_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_carpool_event_club UNIQUE (carpool_event_id, club_id),
    CONSTRAINT fk_carpool_event_ride FOREIGN KEY (carpool_ride_id, club_id) REFERENCES carpool_ride (carpool_ride_id, club_id),

    CONSTRAINT fk_carpool_event_request FOREIGN KEY (carpool_request_id, carpool_ride_id, club_id) REFERENCES carpool_request (carpool_request_id, carpool_ride_id, club_id),
    CONSTRAINT fk_carpool_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_carpool_event_subject FOREIGN KEY (subject_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_carpool_event_version CHECK (row_version >= 0),

    CONSTRAINT ck_carpool_event_action CHECK (
        action_code IN (
            'CREATE',
            'UPDATE',
            'APPLY',
            'APPROVE',
            'REJECT',
            'CANCEL_REQUEST',
            'CANCEL_RIDE',
            'COMPLETE_RIDE',
            'COMPLETE_REQUEST'
        )
    ),
    INDEX idx_carpool_event_history (carpool_ride_id, carpool_event_id),
    INDEX idx_carpool_event_actor (carpool_ride_id, actor_club_profile_id, carpool_event_id),
    INDEX idx_carpool_event_subject (carpool_ride_id, subject_club_profile_id, carpool_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS carpool_operation (
    carpool_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    carpool_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_carpool_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_carpool_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_carpool_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_carpool_operation_event FOREIGN KEY (carpool_event_id, club_id) REFERENCES carpool_event (carpool_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive MENTORING schema. Keep all five tables when rolling back application code.
-- Apply only to the intended SEMO schema; activation, grants, reserved pairs and historical records are preserved.
CREATE TABLE IF NOT EXISTS mentoring_program (
    mentoring_program_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    pair_capacity INT NOT NULL,
    mentor_capacity INT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_mentoring_program_club UNIQUE (mentoring_program_id, club_id),
    CONSTRAINT fk_mentoring_program_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT ck_mentoring_program_capacity CHECK (
        pair_capacity BETWEEN 1 AND 100
        AND mentor_capacity BETWEEN 1 AND 10
        AND mentor_capacity <= pair_capacity
    ),
    CONSTRAINT ck_mentoring_program_version CHECK (row_version >= 0),

    CONSTRAINT ck_mentoring_program_status CHECK (status_code IN ('OPEN', 'CLOSED')),

    INDEX idx_mentoring_program_feed (club_id, status_code, mentoring_program_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS mentoring_enrollment (
    mentoring_enrollment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    mentoring_program_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    role_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_mentoring_enrollment_scope UNIQUE (mentoring_enrollment_id, mentoring_program_id, club_id),
    CONSTRAINT fk_mentoring_enrollment_program FOREIGN KEY (mentoring_program_id, club_id) REFERENCES mentoring_program (mentoring_program_id, club_id),

    CONSTRAINT fk_mentoring_enrollment_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_mentoring_enrollment_role CHECK (role_code IN ('MENTOR', 'MENTEE')),

    CONSTRAINT ck_mentoring_enrollment_status CHECK (status_code IN ('ENROLLED', 'WITHDRAWN')),

    INDEX idx_mentoring_enrollment_person (club_id, club_profile_id, status_code, mentoring_program_id),
    INDEX idx_mentoring_enrollment_candidates (mentoring_program_id, status_code, role_code, mentoring_enrollment_id),
    INDEX idx_mentoring_enrollment_history (mentoring_program_id, club_profile_id, mentoring_enrollment_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS mentoring_match (
    mentoring_match_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    mentoring_program_id BIGINT NOT NULL,
    mentor_enrollment_id BIGINT NOT NULL,
    mentee_enrollment_id BIGINT NOT NULL,
    mentor_club_profile_id BIGINT NOT NULL,
    mentee_club_profile_id BIGINT NOT NULL,
    mentor_name VARCHAR(100) NOT NULL,
    mentee_name VARCHAR(100) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    mentor_accepted BOOLEAN NOT NULL DEFAULT FALSE,
    mentee_accepted BOOLEAN NOT NULL DEFAULT FALSE,
    response_due_date DATE NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_mentoring_match_scope UNIQUE (mentoring_match_id, mentoring_program_id, club_id),
    CONSTRAINT fk_mentoring_match_program FOREIGN KEY (mentoring_program_id, club_id) REFERENCES mentoring_program (mentoring_program_id, club_id),

    CONSTRAINT fk_mentoring_match_mentor FOREIGN KEY (mentor_enrollment_id, mentoring_program_id, club_id) REFERENCES mentoring_enrollment (mentoring_enrollment_id, mentoring_program_id, club_id),
    CONSTRAINT fk_mentoring_match_mentee FOREIGN KEY (mentee_enrollment_id, mentoring_program_id, club_id) REFERENCES mentoring_enrollment (mentoring_enrollment_id, mentoring_program_id, club_id),

    CONSTRAINT fk_mentoring_match_mentor_profile FOREIGN KEY (mentor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_mentoring_match_mentee_profile FOREIGN KEY (mentee_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_mentoring_match_parties CHECK (
        mentor_enrollment_id <> mentee_enrollment_id
        AND mentor_club_profile_id <> mentee_club_profile_id
    ),
    CONSTRAINT ck_mentoring_match_status CHECK (
        status_code IN ('PROPOSED', 'ACTIVE', 'DECLINED', 'CANCELLED', 'EXPIRED', 'ENDED')
    ),
    CONSTRAINT ck_mentoring_match_acceptance CHECK (
        (
            status_code IN ('ACTIVE', 'ENDED')
            AND mentor_accepted = TRUE
            AND mentee_accepted = TRUE
        )
        OR (
            status_code NOT IN ('ACTIVE', 'ENDED')
            AND (
                mentor_accepted = FALSE
                OR mentee_accepted = FALSE
            )
        )
    ),
    INDEX idx_mentoring_match_queue (club_id, status_code, response_due_date, mentoring_program_id),
    INDEX idx_mentoring_match_program (mentoring_program_id, status_code, mentoring_match_id),
    INDEX idx_mentoring_match_mentor (mentor_enrollment_id, status_code),
    INDEX idx_mentoring_match_mentee (mentee_enrollment_id, status_code),
    INDEX idx_mentoring_match_mentor_history (mentoring_program_id, mentor_club_profile_id, mentoring_match_id),
    INDEX idx_mentoring_match_mentee_history (mentoring_program_id, mentee_club_profile_id, mentoring_match_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS mentoring_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    mentoring_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    mentoring_program_id BIGINT NOT NULL,
    mentoring_enrollment_id BIGINT NULL,
    mentoring_match_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(20) NOT NULL,
    to_status_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    enrollment_club_profile_id BIGINT NULL,
    mentor_club_profile_id BIGINT NULL,
    mentee_club_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    mentor_name VARCHAR(100) NOT NULL DEFAULT '',
    mentee_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_mentoring_event_club UNIQUE (mentoring_event_id, club_id),
    CONSTRAINT fk_mentoring_event_program FOREIGN KEY (mentoring_program_id, club_id) REFERENCES mentoring_program (mentoring_program_id, club_id),

    CONSTRAINT fk_mentoring_event_enrollment FOREIGN KEY (mentoring_enrollment_id, mentoring_program_id, club_id) REFERENCES mentoring_enrollment (mentoring_enrollment_id, mentoring_program_id, club_id),
    CONSTRAINT fk_mentoring_event_match FOREIGN KEY (mentoring_match_id, mentoring_program_id, club_id) REFERENCES mentoring_match (mentoring_match_id, mentoring_program_id, club_id),

    CONSTRAINT fk_mentoring_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_mentoring_event_enrolled FOREIGN KEY (enrollment_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_mentoring_event_mentor FOREIGN KEY (mentor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_mentoring_event_mentee FOREIGN KEY (mentee_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_mentoring_event_version CHECK (row_version >= 0),
    CONSTRAINT ck_mentoring_event_action CHECK (
        action_code IN (
            'CREATE',
            'UPDATE',
            'ENROLL_MENTOR',
            'ENROLL_MENTEE',
            'WITHDRAW',
            'PROPOSE_MATCH',
            'ACCEPT_MATCH',
            'DECLINE_MATCH',
            'CANCEL_MATCH',
            'EXPIRE_MATCH',
            'END_MATCH',
            'CLOSE_PROGRAM'
        )
    ),
    INDEX idx_mentoring_event_history (mentoring_program_id, mentoring_event_id),
    INDEX idx_mentoring_event_enrolled (mentoring_program_id, enrollment_club_profile_id, mentoring_event_id),
    INDEX idx_mentoring_event_mentor (mentoring_program_id, mentor_club_profile_id, mentoring_event_id),
    INDEX idx_mentoring_event_mentee (mentoring_program_id, mentee_club_profile_id, mentoring_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS mentoring_operation (
    mentoring_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    mentoring_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_mentoring_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_mentoring_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_mentoring_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_mentoring_operation_event FOREIGN KEY (mentoring_event_id, club_id) REFERENCES mentoring_event (mentoring_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive MEMBERSHIP_BENEFIT schema. Keep all four tables when rolling back application code.
-- Apply only to the intended SEMO schema; existing activation, grants, quotas and immutable use/correction records are preserved.
CREATE TABLE IF NOT EXISTS membership_benefit (
    membership_benefit_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    redemption_instructions VARCHAR(2000) NOT NULL,
    starts_on DATE NOT NULL,
    ends_on DATE NOT NULL,
    total_quantity INT NOT NULL,
    per_member_limit INT NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_membership_benefit_club UNIQUE (membership_benefit_id, club_id),
    CONSTRAINT fk_membership_benefit_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT ck_membership_benefit_limits CHECK (
        total_quantity BETWEEN 1 AND 1000000
        AND per_member_limit BETWEEN 1 AND 100
        AND per_member_limit <= total_quantity
    ),
    CONSTRAINT ck_membership_benefit_version CHECK (row_version >= 0),

    CONSTRAINT ck_membership_benefit_dates CHECK (ends_on >= starts_on),
    CONSTRAINT ck_membership_benefit_status CHECK (status_code IN ('ACTIVE', 'PAUSED', 'CLOSED')),

    INDEX idx_membership_benefit_feed (club_id, status_code, ends_on, membership_benefit_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS benefit_issuance (
    benefit_issuance_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    membership_benefit_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL DEFAULT '',
    note VARCHAR(1000) NOT NULL DEFAULT '',
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_benefit_issuance_scope UNIQUE (benefit_issuance_id, membership_benefit_id, club_id),
    CONSTRAINT fk_benefit_issuance_benefit FOREIGN KEY (membership_benefit_id, club_id) REFERENCES membership_benefit (membership_benefit_id, club_id),

    CONSTRAINT fk_benefit_issuance_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_benefit_issuance_status CHECK (status_code IN ('ISSUED', 'REDEEMED', 'CANCELLED', 'EXPIRED')),

    INDEX idx_benefit_issuance_person (club_id, club_profile_id, status_code, membership_benefit_id),
    INDEX idx_benefit_issuance_quota (membership_benefit_id, status_code, club_profile_id),
    INDEX idx_benefit_issuance_history (membership_benefit_id, club_profile_id, benefit_issuance_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS benefit_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    benefit_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    membership_benefit_id BIGINT NOT NULL,
    benefit_issuance_id BIGINT NULL,
    source_event_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(20) NOT NULL,
    to_status_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL DEFAULT '',
    actor_club_profile_id BIGINT NOT NULL,
    beneficiary_club_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    member_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_benefit_event_club UNIQUE (benefit_event_id, club_id),
    CONSTRAINT uk_benefit_event_source UNIQUE (benefit_event_id, benefit_issuance_id, membership_benefit_id, club_id),

    CONSTRAINT fk_benefit_event_benefit FOREIGN KEY (membership_benefit_id, club_id) REFERENCES membership_benefit (membership_benefit_id, club_id),
    CONSTRAINT fk_benefit_event_issuance FOREIGN KEY (benefit_issuance_id, membership_benefit_id, club_id) REFERENCES benefit_issuance (benefit_issuance_id, membership_benefit_id, club_id),

    CONSTRAINT fk_benefit_event_source FOREIGN KEY (source_event_id, benefit_issuance_id, membership_benefit_id, club_id)
        REFERENCES benefit_event (benefit_event_id, benefit_issuance_id, membership_benefit_id, club_id),
    CONSTRAINT fk_benefit_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_benefit_event_beneficiary FOREIGN KEY (beneficiary_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_benefit_event_version CHECK (row_version >= 0),

    CONSTRAINT ck_benefit_event_action CHECK (
        action_code IN (
            'CREATE',
            'UPDATE',
            'ISSUE',
            'REDEEM',
            'CANCEL_ISSUANCE',
            'REVERSE_REDEMPTION',
            'PAUSE_ISSUANCE',
            'RESUME_ISSUANCE',
            'EXPIRE_ISSUANCE',
            'EXPIRE_ISSUANCES',
            'CLOSE_BENEFIT'
        )
    ),
    CONSTRAINT ck_benefit_event_source CHECK (
        (
            action_code = 'REVERSE_REDEMPTION'
            AND source_event_id IS NOT NULL
            AND benefit_issuance_id IS NOT NULL
        )
        OR (
            action_code <> 'REVERSE_REDEMPTION'
            AND source_event_id IS NULL
        )
    ),
    INDEX idx_benefit_event_history (membership_benefit_id, benefit_event_id),
    INDEX idx_benefit_event_beneficiary (membership_benefit_id, beneficiary_club_profile_id, benefit_event_id),
    INDEX idx_benefit_event_redemption (benefit_issuance_id, action_code, benefit_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS benefit_operation (
    benefit_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    benefit_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_benefit_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_benefit_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_benefit_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_benefit_operation_event FOREIGN KEY (benefit_event_id, club_id) REFERENCES benefit_event (benefit_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive SPONSORSHIP schema. Keep all four tables when rolling back application code.
-- Apply only to the intended SEMO schema; activation, grants, renewal links and immutable proof/resolution records are preserved.
CREATE TABLE IF NOT EXISTS sponsorship_agreement (
    sponsorship_agreement_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    partner_name VARCHAR(100) NOT NULL,
    title VARCHAR(120) NOT NULL,
    public_summary VARCHAR(2000) NOT NULL,
    terms VARCHAR(2000) NOT NULL,
    starts_on DATE NOT NULL,
    ends_on DATE NOT NULL,
    scope_code VARCHAR(30) NOT NULL,
    exclusive_flag BOOLEAN NOT NULL DEFAULT FALSE,
    status_code VARCHAR(20) NOT NULL,
    previous_agreement_id BIGINT NULL,
    terminated_on DATE NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_sponsorship_agreement_club UNIQUE (sponsorship_agreement_id, club_id),
    CONSTRAINT fk_sponsorship_agreement_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_sponsorship_agreement_previous FOREIGN KEY (previous_agreement_id, club_id) REFERENCES sponsorship_agreement (sponsorship_agreement_id, club_id),
    CONSTRAINT ck_sponsorship_agreement_version CHECK (row_version >= 0),

    CONSTRAINT ck_sponsorship_agreement_dates CHECK (ends_on >= starts_on),
    CONSTRAINT ck_sponsorship_agreement_scope CHECK (
        scope_code IN (
            'EQUIPMENT',
            'APPAREL',
            'FOOD_BEVERAGE',
            'VENUE',
            'TRAINING',
            'MEDIA',
            'TRANSPORT',
            'OTHER'
        )
    ),
    CONSTRAINT ck_sponsorship_agreement_status CHECK (status_code IN ('DRAFT', 'ACTIVE', 'CLOSED', 'CANCELLED', 'TERMINATED')),

    CONSTRAINT ck_sponsorship_agreement_termination CHECK (
        (
            status_code = 'TERMINATED'
            AND terminated_on IS NOT NULL
        )
        OR (
            status_code <> 'TERMINATED'
            AND terminated_on IS NULL
        )
    ),
    INDEX idx_sponsorship_agreement_feed (club_id, status_code, sponsorship_agreement_id),
    INDEX idx_sponsorship_agreement_exclusive (club_id, status_code, scope_code, starts_on, ends_on)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sponsorship_obligation (
    sponsorship_obligation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    sponsorship_agreement_id BIGINT NOT NULL,
    party_code VARCHAR(20) NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    due_on DATE NOT NULL,
    assignee_profile_id BIGINT NOT NULL,
    assignee_name VARCHAR(100) NOT NULL DEFAULT '',
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_sponsorship_obligation_scope UNIQUE (sponsorship_obligation_id, sponsorship_agreement_id, club_id),
    CONSTRAINT fk_sponsorship_obligation_agreement FOREIGN KEY (sponsorship_agreement_id, club_id) REFERENCES sponsorship_agreement (sponsorship_agreement_id, club_id),

    CONSTRAINT fk_sponsorship_obligation_assignee FOREIGN KEY (assignee_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_sponsorship_obligation_party CHECK (party_code IN ('CLUB', 'PARTNER')),

    CONSTRAINT ck_sponsorship_obligation_status CHECK (
        status_code IN ('OPEN', 'SUBMITTED', 'RETURNED', 'VERIFIED', 'UNFULFILLED', 'CANCELLED')
    ),
    INDEX idx_sponsorship_obligation_queue (club_id, status_code, due_on, sponsorship_agreement_id),
    INDEX idx_sponsorship_obligation_assignee (club_id, assignee_profile_id, status_code, due_on),
    INDEX idx_sponsorship_obligation_history (sponsorship_agreement_id, assignee_profile_id, sponsorship_obligation_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sponsorship_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    sponsorship_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    sponsorship_agreement_id BIGINT NOT NULL,
    sponsorship_obligation_id BIGINT NULL,
    source_event_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(20) NOT NULL,
    to_status_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL DEFAULT '',
    evidence_text VARCHAR(2000) NULL,
    evidence_url VARCHAR(2000) NULL,
    actor_club_profile_id BIGINT NOT NULL,
    assignee_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    assignee_name VARCHAR(100) NOT NULL DEFAULT '',
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_sponsorship_event_club UNIQUE (sponsorship_event_id, club_id),
    CONSTRAINT uk_sponsorship_event_source UNIQUE (
        sponsorship_event_id,
        sponsorship_obligation_id,
        sponsorship_agreement_id,
        club_id
    ),
    CONSTRAINT fk_sponsorship_event_agreement FOREIGN KEY (sponsorship_agreement_id, club_id) REFERENCES sponsorship_agreement (sponsorship_agreement_id, club_id),

    CONSTRAINT fk_sponsorship_event_obligation FOREIGN KEY (sponsorship_obligation_id, sponsorship_agreement_id, club_id)
        REFERENCES sponsorship_obligation (sponsorship_obligation_id, sponsorship_agreement_id, club_id),
    CONSTRAINT fk_sponsorship_event_source FOREIGN KEY (source_event_id, sponsorship_obligation_id, sponsorship_agreement_id, club_id)
        REFERENCES sponsorship_event (
        sponsorship_event_id,
        sponsorship_obligation_id,
        sponsorship_agreement_id,
        club_id
    ),
    CONSTRAINT fk_sponsorship_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_sponsorship_event_assignee FOREIGN KEY (assignee_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_sponsorship_event_version CHECK (row_version >= 0),

    CONSTRAINT ck_sponsorship_event_action CHECK (
        action_code IN (
            'CREATE',
            'UPDATE',
            'ADD_OBLIGATION',
            'UPDATE_OBLIGATION',
            'ACTIVATE',
            'CANCEL_AGREEMENT',
            'TERMINATE_AGREEMENT',
            'CLOSE_AGREEMENT',
            'REMOVE_OBLIGATION',
            'CANCEL_OBLIGATION',
            'SUBMIT_PROOF',
            'VERIFY_PROOF',
            'RETURN_PROOF',
            'MARK_UNFULFILLED',
            'REOPEN_OBLIGATION',
            'REASSIGN'
        )
    ),
    CONSTRAINT ck_sponsorship_event_source CHECK (
        (
            action_code IN ('VERIFY_PROOF', 'RETURN_PROOF', 'REOPEN_OBLIGATION')
            AND source_event_id IS NOT NULL
            AND sponsorship_obligation_id IS NOT NULL
        )
        OR (
            action_code NOT IN ('VERIFY_PROOF', 'RETURN_PROOF', 'REOPEN_OBLIGATION')
            AND source_event_id IS NULL
        )
    ),
    CONSTRAINT ck_sponsorship_event_proof CHECK (
        (
            action_code = 'SUBMIT_PROOF'
            AND evidence_text IS NOT NULL
            AND sponsorship_obligation_id IS NOT NULL
        )
        OR (
            action_code <> 'SUBMIT_PROOF'
            AND evidence_text IS NULL
            AND evidence_url IS NULL
        )
    ),
    INDEX idx_sponsorship_event_history (sponsorship_agreement_id, sponsorship_event_id),
    INDEX idx_sponsorship_event_obligation (sponsorship_obligation_id, action_code, sponsorship_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS sponsorship_operation (
    sponsorship_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    sponsorship_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_sponsorship_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_sponsorship_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_sponsorship_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_sponsorship_operation_event FOREIGN KEY (sponsorship_event_id, club_id) REFERENCES sponsorship_event (sponsorship_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive VOLUNTEER_HOURS schema; apply only to the intended SEMO schema.
-- Reapplying preserves claims, immutable proof/credit/reversal events and UUID results.
-- Keep all three tables on application rollback. Do not delete recognized or revoked history.
CREATE TABLE IF NOT EXISTS volunteer_time_claim (
    volunteer_time_claim_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    activity_title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    break_minutes INT NOT NULL,
    recorded_minutes INT NOT NULL,
    evidence_text VARCHAR(2000) NOT NULL,
    evidence_url VARCHAR(2000) NULL,
    status_code VARCHAR(20) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    previous_claim_id BIGINT NULL,
    submitted_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_volunteer_claim_club UNIQUE (volunteer_time_claim_id, club_id),
    CONSTRAINT fk_volunteer_claim_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_volunteer_claim_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_volunteer_claim_previous FOREIGN KEY (previous_claim_id, club_id) REFERENCES volunteer_time_claim (volunteer_time_claim_id, club_id),

    CONSTRAINT ck_volunteer_claim_status CHECK (
        status_code IN ('DRAFT', 'SUBMITTED', 'RETURNED', 'APPROVED', 'WITHDRAWN', 'REVOKED')
    ),
    CONSTRAINT ck_volunteer_claim_version CHECK (row_version >= 0),

    CONSTRAINT ck_volunteer_claim_time CHECK (
        starts_at < ends_at
        AND recorded_minutes BETWEEN 1 AND 1440
        AND break_minutes BETWEEN 0 AND 1439
        AND recorded_minutes + break_minutes <= 1440
    ),
    CONSTRAINT ck_volunteer_claim_submission CHECK (
        status_code NOT IN ('SUBMITTED', 'RETURNED', 'APPROVED', 'REVOKED')
        OR submitted_at IS NOT NULL
    ),
    INDEX idx_volunteer_claim_feed (club_id, status_code, volunteer_time_claim_id),
    INDEX idx_volunteer_claim_owner (club_id, club_profile_id, status_code, volunteer_time_claim_id),
    INDEX idx_volunteer_claim_overlap (club_id, club_profile_id, status_code, starts_at, ends_at),
    INDEX idx_volunteer_claim_review (club_id, status_code, submitted_at, club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS volunteer_time_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    volunteer_time_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    volunteer_time_claim_id BIGINT NOT NULL,
    source_event_id BIGINT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    activity_title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    break_minutes INT NOT NULL,
    recorded_minutes INT NOT NULL,
    evidence_text VARCHAR(2000) NOT NULL,
    evidence_url VARCHAR(2000) NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(20) NOT NULL,
    to_status_code VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    credit_delta_minutes INT NOT NULL DEFAULT 0,
    credited_minutes_after INT NOT NULL DEFAULT 0,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_volunteer_event_club UNIQUE (volunteer_time_event_id, club_id),
    CONSTRAINT uk_volunteer_event_source UNIQUE (volunteer_time_event_id, volunteer_time_claim_id, club_id),

    CONSTRAINT fk_volunteer_event_claim FOREIGN KEY (volunteer_time_claim_id, club_id) REFERENCES volunteer_time_claim (volunteer_time_claim_id, club_id),
    CONSTRAINT fk_volunteer_event_source FOREIGN KEY (source_event_id, volunteer_time_claim_id, club_id) REFERENCES volunteer_time_event (volunteer_time_event_id, volunteer_time_claim_id, club_id),

    CONSTRAINT fk_volunteer_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_volunteer_event_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_volunteer_event_version CHECK (row_version >= 0),
    CONSTRAINT ck_volunteer_event_time CHECK (
        starts_at < ends_at
        AND recorded_minutes BETWEEN 1 AND 1440
        AND break_minutes BETWEEN 0 AND 1439
        AND recorded_minutes + break_minutes <= 1440
    ),
    CONSTRAINT ck_volunteer_event_action CHECK (
        action_code IN ('CREATE', 'UPDATE', 'SUBMIT', 'WITHDRAW', 'APPROVE', 'RETURN', 'REVOKE')
    ),
    CONSTRAINT ck_volunteer_event_source CHECK (
        (
            action_code IN ('APPROVE', 'RETURN', 'REVOKE')
            AND source_event_id IS NOT NULL
        )
        OR (
            action_code IN ('CREATE', 'UPDATE', 'SUBMIT', 'WITHDRAW')
            AND source_event_id IS NULL
        )
    ),
    CONSTRAINT ck_volunteer_event_status CHECK (
        to_status_code IN ('DRAFT', 'SUBMITTED', 'RETURNED', 'APPROVED', 'WITHDRAWN', 'REVOKED')
        AND from_status_code IN ('', 'DRAFT', 'SUBMITTED', 'RETURNED', 'APPROVED')
    ),
    CONSTRAINT ck_volunteer_event_credit CHECK (
        (
            action_code = 'APPROVE'
            AND credit_delta_minutes = recorded_minutes
            AND credited_minutes_after = recorded_minutes
            AND from_status_code = 'SUBMITTED'
            AND to_status_code = 'APPROVED'
        )
        OR (
            action_code = 'REVOKE'
            AND credit_delta_minutes = - recorded_minutes
            AND credited_minutes_after = 0
            AND from_status_code = 'APPROVED'
            AND to_status_code = 'REVOKED'
        )
        OR (
            action_code NOT IN ('APPROVE', 'REVOKE')
            AND credit_delta_minutes = 0
            AND credited_minutes_after = 0
        )
    ),
    INDEX idx_volunteer_event_history (volunteer_time_claim_id, volunteer_time_event_id),
    INDEX idx_volunteer_event_latest (volunteer_time_claim_id, action_code, volunteer_time_event_id),
    INDEX idx_volunteer_event_credit (club_id, club_profile_id, volunteer_time_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS volunteer_time_operation (
    volunteer_time_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    volunteer_time_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_volunteer_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_volunteer_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_volunteer_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_volunteer_operation_event FOREIGN KEY (volunteer_time_event_id, club_id) REFERENCES volunteer_time_event (volunteer_time_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive LOCKER_ALLOCATION schema. Reapply safely without changing existing assignments or activation.
-- On application rollback preserve all four tables, offers, immutable term/return history and UUID results.
CREATE TABLE IF NOT EXISTS locker_resource (
    locker_resource_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    resource_label VARCHAR(80) NOT NULL,
    location VARCHAR(200) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    pickup_instructions VARCHAR(2000) NOT NULL,
    active BOOLEAN NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_locker_resource_club UNIQUE (locker_resource_id, club_id),
    CONSTRAINT uk_locker_resource_label UNIQUE (club_id, resource_label),

    CONSTRAINT fk_locker_resource_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT ck_locker_resource_version CHECK (row_version >= 0),

    INDEX idx_locker_resource_feed (club_id, active, locker_resource_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS locker_allocation (
    locker_allocation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    claimant_club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    request_note VARCHAR(1000) NOT NULL,
    queued_at DATETIME(6) NOT NULL,
    status_code VARCHAR(30) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    locker_resource_id BIGINT NULL,
    resource_label VARCHAR(80) NOT NULL DEFAULT '',
    location VARCHAR(200) NOT NULL DEFAULT '',
    pickup_instructions VARCHAR(2000) NOT NULL DEFAULT '',
    offer_due_at DATETIME(6) NULL,
    proposed_ends_on DATE NULL,
    assigned_at DATETIME(6) NULL,
    ends_on DATE NULL,
    requested_ends_on DATE NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_locker_allocation_club UNIQUE (locker_allocation_id, club_id),
    CONSTRAINT fk_locker_allocation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_locker_allocation_resource FOREIGN KEY (locker_resource_id, club_id) REFERENCES locker_resource (locker_resource_id, club_id),
    CONSTRAINT fk_locker_allocation_claimant FOREIGN KEY (claimant_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_locker_allocation_version CHECK (row_version >= 0),
    CONSTRAINT ck_locker_allocation_status CHECK (
        status_code IN (
            'WAITING',
            'OFFERED',
            'ASSIGNED',
            'RENEWAL_PENDING',
            'RETURN_PENDING',
            'CLOSED',
            'CANCELLED',
            'REJECTED',
            'OFFER_EXPIRED'
        )
    ),
    CONSTRAINT ck_locker_allocation_waiting CHECK (
        status_code <> 'WAITING'
        OR (
            locker_resource_id IS NULL
            AND offer_due_at IS NULL
            AND proposed_ends_on IS NULL
            AND assigned_at IS NULL
            AND ends_on IS NULL
        )
    ),
    CONSTRAINT ck_locker_allocation_offer CHECK (
        status_code NOT IN (
            'OFFERED',
            'OFFER_EXPIRED',
            'ASSIGNED',
            'RENEWAL_PENDING',
            'RETURN_PENDING',
            'CLOSED'
        )
        OR (
            locker_resource_id IS NOT NULL
            AND offer_due_at IS NOT NULL
            AND proposed_ends_on IS NOT NULL
        )
    ),
    CONSTRAINT ck_locker_allocation_assigned CHECK (
        status_code NOT IN ('ASSIGNED', 'RENEWAL_PENDING', 'RETURN_PENDING', 'CLOSED')
        OR (
            assigned_at IS NOT NULL
            AND ends_on IS NOT NULL
        )
    ),
    CONSTRAINT ck_locker_allocation_renewal CHECK (
        (
            status_code = 'RENEWAL_PENDING'
            AND requested_ends_on IS NOT NULL
            AND requested_ends_on > ends_on
        )
        OR (
            status_code <> 'RENEWAL_PENDING'
            AND requested_ends_on IS NULL
        )
    ),
    INDEX idx_locker_allocation_fifo (club_id, status_code, queued_at, locker_allocation_id),
    INDEX idx_locker_allocation_owner (club_id, claimant_club_profile_id, status_code),
    INDEX idx_locker_allocation_holder (club_id, locker_resource_id, status_code),
    INDEX idx_locker_allocation_offer_due (club_id, status_code, offer_due_at),
    INDEX idx_locker_allocation_term_due (club_id, status_code, ends_on)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS locker_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    locker_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    locker_allocation_id BIGINT NULL,
    locker_resource_id BIGINT NULL,
    source_event_id BIGINT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    claimant_club_profile_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(30) NOT NULL,
    to_status_code VARCHAR(30) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    resource_label VARCHAR(80) NOT NULL,
    location VARCHAR(200) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    pickup_instructions VARCHAR(2000) NOT NULL,
    resource_active BOOLEAN NULL,
    resource_version INT NULL,
    queued_at DATETIME(6) NULL,
    offer_due_at DATETIME(6) NULL,
    proposed_ends_on DATE NULL,
    assigned_at DATETIME(6) NULL,
    before_ends_on DATE NULL,
    after_ends_on DATE NULL,
    before_requested_ends_on DATE NULL,
    after_requested_ends_on DATE NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_locker_event_club UNIQUE (locker_event_id, club_id),
    CONSTRAINT uk_locker_event_source UNIQUE (locker_event_id, locker_allocation_id, club_id),

    CONSTRAINT fk_locker_event_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_locker_event_allocation FOREIGN KEY (locker_allocation_id, club_id) REFERENCES locker_allocation (locker_allocation_id, club_id),

    CONSTRAINT fk_locker_event_resource FOREIGN KEY (locker_resource_id, club_id) REFERENCES locker_resource (locker_resource_id, club_id),
    CONSTRAINT fk_locker_event_source FOREIGN KEY (source_event_id, locker_allocation_id, club_id) REFERENCES locker_event (locker_event_id, locker_allocation_id, club_id),

    CONSTRAINT fk_locker_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_locker_event_claimant FOREIGN KEY (claimant_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_locker_event_version CHECK (
        row_version >= 0
        AND (
            resource_version IS NULL
            OR resource_version >= 0
        )
    ),
    CONSTRAINT ck_locker_event_action CHECK (
        action_code IN (
            'CREATE_RESOURCE',
            'UPDATE_RESOURCE',
            'REQUEST',
            'OFFER',
            'CANCEL_REQUEST',
            'REJECT_REQUEST',
            'ACCEPT',
            'DECLINE',
            'CANCEL_OFFER',
            'EXPIRE_OFFER',
            'REQUEST_RENEWAL',
            'APPROVE_RENEWAL',
            'REJECT_RENEWAL',
            'REQUEST_RETURN',
            'CONFIRM_EMPTY'
        )
    ),
    CONSTRAINT ck_locker_event_scope CHECK (
        (
            action_code IN ('CREATE_RESOURCE', 'UPDATE_RESOURCE')
            AND locker_allocation_id IS NULL
            AND claimant_club_profile_id IS NULL
            AND locker_resource_id IS NOT NULL
            AND source_event_id IS NULL
        )
        OR (
            action_code = 'REQUEST'
            AND locker_allocation_id IS NOT NULL
            AND claimant_club_profile_id IS NOT NULL
            AND locker_resource_id IS NULL
            AND source_event_id IS NULL
        )
        OR (
            action_code NOT IN ('CREATE_RESOURCE', 'UPDATE_RESOURCE', 'REQUEST')
            AND locker_allocation_id IS NOT NULL
            AND claimant_club_profile_id IS NOT NULL
            AND source_event_id IS NOT NULL
        )
    ),
    INDEX idx_locker_event_history (locker_allocation_id, locker_event_id),
    INDEX idx_locker_event_resource (locker_resource_id, locker_event_id),
    INDEX idx_locker_event_latest (locker_allocation_id, action_code, locker_event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS locker_operation (
    locker_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    locker_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_locker_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_locker_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_locker_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_locker_operation_event FOREIGN KEY (locker_event_id, club_id) REFERENCES locker_event (locker_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive ACTIVITY_QUALIFICATION schema. Reapplication never rewrites criteria, evidence or recognition history.
-- Rollback preserves these five tables and UUID outcomes; feature activation is controlled separately.
CREATE TABLE IF NOT EXISTS qualification_type (
    qualification_type_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    accepting_applications BOOLEAN NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    current_revision_number INT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_qualification_type_club UNIQUE (qualification_type_id, club_id),
    CONSTRAINT uk_qualification_type_title UNIQUE (club_id, title),

    CONSTRAINT fk_qualification_type_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT ck_qualification_type_version CHECK (
        row_version >= 0
        AND current_revision_number >= 1
    ),
    INDEX idx_qualification_type_feed (club_id, accepting_applications, qualification_type_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qualification_criterion (
    qualification_criterion_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    qualification_type_id BIGINT NOT NULL,
    revision_number INT NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    criteria_text VARCHAR(4000) NOT NULL,
    validity_days INT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_qualification_criterion_scope UNIQUE (qualification_criterion_id, qualification_type_id, club_id),
    CONSTRAINT uk_qualification_criterion_revision UNIQUE (qualification_type_id, revision_number),

    CONSTRAINT fk_qualification_criterion_type FOREIGN KEY (qualification_type_id, club_id) REFERENCES qualification_type (qualification_type_id, club_id),
    CONSTRAINT fk_qualification_criterion_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_qualification_criterion_revision CHECK (revision_number >= 1),
    CONSTRAINT ck_qualification_criterion_days CHECK (
        validity_days IS NULL
        OR validity_days BETWEEN 1 AND 3660
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qualification_claim (
    qualification_claim_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    qualification_type_id BIGINT NOT NULL,
    qualification_criterion_id BIGINT NOT NULL,
    claimant_club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    previous_claim_id BIGINT NULL,
    application_kind VARCHAR(30) NOT NULL,
    completed_on DATE NOT NULL,
    evidence_text VARCHAR(2000) NOT NULL,
    evidence_url VARCHAR(2000) NULL,
    status_code VARCHAR(30) NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    submitted_at DATETIME(6) NULL,
    recognized_at DATETIME(6) NULL,
    valid_from DATE NULL,
    valid_until DATE NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_qualification_claim_scope UNIQUE (qualification_claim_id, qualification_type_id, club_id),
    CONSTRAINT uk_qualification_claim_owner UNIQUE (
        qualification_claim_id,
        qualification_type_id,
        club_id,
        claimant_club_profile_id
    ),
    CONSTRAINT fk_qualification_claim_type FOREIGN KEY (qualification_type_id, club_id) REFERENCES qualification_type (qualification_type_id, club_id),

    CONSTRAINT fk_qualification_claim_criterion FOREIGN KEY (qualification_criterion_id, qualification_type_id, club_id)
        REFERENCES qualification_criterion (qualification_criterion_id, qualification_type_id, club_id),
    CONSTRAINT fk_qualification_claim_profile FOREIGN KEY (claimant_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_qualification_claim_previous FOREIGN KEY (previous_claim_id, qualification_type_id, club_id, claimant_club_profile_id)
        REFERENCES qualification_claim (
        qualification_claim_id,
        qualification_type_id,
        club_id,
        claimant_club_profile_id
    ),
    CONSTRAINT ck_qualification_claim_version CHECK (row_version >= 0),

    CONSTRAINT ck_qualification_claim_status CHECK (
        status_code IN (
            'DRAFT',
            'SUBMITTED',
            'RETURNED',
            'APPROVED',
            'WITHDRAWN',
            'REVOKED',
            'SUPERSEDED'
        )
    ),
    CONSTRAINT ck_qualification_claim_kind CHECK (
        (
            application_kind = 'NEW'
            AND previous_claim_id IS NULL
        )
        OR (
            application_kind IN ('RENEWAL', 'REAPPLICATION')
            AND previous_claim_id IS NOT NULL
        )
    ),
    CONSTRAINT ck_qualification_claim_term CHECK (
        (
            status_code IN ('APPROVED', 'REVOKED', 'SUPERSEDED')
            AND recognized_at IS NOT NULL
            AND valid_from IS NOT NULL
            AND (
                valid_until IS NULL
                OR valid_until >= valid_from
            )
        )
        OR (
            status_code NOT IN ('APPROVED', 'REVOKED', 'SUPERSEDED')
            AND recognized_at IS NULL
            AND valid_from IS NULL
            AND valid_until IS NULL
        )
    ),
    CONSTRAINT ck_qualification_claim_submitted CHECK (
        status_code NOT IN ('SUBMITTED', 'RETURNED', 'APPROVED', 'REVOKED', 'SUPERSEDED')
        OR submitted_at IS NOT NULL
    ),
    INDEX idx_qualification_claim_owner (club_id, qualification_type_id, claimant_club_profile_id, status_code),
    INDEX idx_qualification_claim_queue (club_id, status_code, submitted_at, qualification_claim_id),
    INDEX idx_qualification_claim_expiry (club_id, claimant_club_profile_id, status_code, valid_until)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qualification_event (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    qualification_event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    qualification_type_id BIGINT NOT NULL,
    qualification_claim_id BIGINT NULL,
    qualification_criterion_id BIGINT NOT NULL,
    criterion_revision_number INT NOT NULL,
    source_event_id BIGINT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    claimant_club_profile_id BIGINT NULL,
    action_code VARCHAR(30) NOT NULL,
    from_status_code VARCHAR(30) NOT NULL,
    to_status_code VARCHAR(30) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    criteria_text VARCHAR(4000) NOT NULL,
    validity_days INT NULL,
    previous_claim_id BIGINT NULL,
    application_kind VARCHAR(30) NULL,
    completed_on DATE NULL,
    evidence_text VARCHAR(2000) NOT NULL,
    evidence_url VARCHAR(2000) NULL,
    recognized_at DATETIME(6) NULL,
    valid_from DATE NULL,
    valid_until DATE NULL,
    row_version INT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_qualification_event_club UNIQUE (qualification_event_id, club_id),
    CONSTRAINT uk_qualification_event_source UNIQUE (qualification_event_id, qualification_claim_id, qualification_type_id, club_id),

    CONSTRAINT fk_qualification_event_type FOREIGN KEY (qualification_type_id, club_id) REFERENCES qualification_type (qualification_type_id, club_id),
    CONSTRAINT fk_qualification_event_criterion FOREIGN KEY (qualification_criterion_id, qualification_type_id, club_id)
        REFERENCES qualification_criterion (qualification_criterion_id, qualification_type_id, club_id),

    CONSTRAINT fk_qualification_event_claim FOREIGN KEY (qualification_claim_id, qualification_type_id, club_id) REFERENCES qualification_claim (qualification_claim_id, qualification_type_id, club_id),
    CONSTRAINT fk_qualification_event_source FOREIGN KEY (source_event_id, qualification_claim_id, qualification_type_id, club_id)
        REFERENCES qualification_event (qualification_event_id, qualification_claim_id, qualification_type_id, club_id),

    CONSTRAINT fk_qualification_event_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_qualification_event_claimant FOREIGN KEY (claimant_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_qualification_event_previous FOREIGN KEY (previous_claim_id, qualification_type_id, club_id, claimant_club_profile_id)
        REFERENCES qualification_claim (
        qualification_claim_id,
        qualification_type_id,
        club_id,
        claimant_club_profile_id
    ),
    CONSTRAINT ck_qualification_event_version CHECK (
        row_version >= 0
        AND criterion_revision_number >= 1
    ),
    CONSTRAINT ck_qualification_event_days CHECK (
        validity_days IS NULL
        OR validity_days BETWEEN 1 AND 3660
    ),
    CONSTRAINT ck_qualification_event_action CHECK (
        action_code IN (
            'CREATE_TYPE',
            'UPDATE_TYPE',
            'CREATE_CLAIM',
            'UPDATE_CLAIM',
            'SUBMIT',
            'WITHDRAW',
            'APPROVE',
            'RETURN',
            'REVOKE',
            'SUPERSEDE'
        )
    ),
    CONSTRAINT ck_qualification_event_scope CHECK (
        (
            action_code IN ('CREATE_TYPE', 'UPDATE_TYPE')
            AND qualification_claim_id IS NULL
            AND claimant_club_profile_id IS NULL
            AND source_event_id IS NULL
        )
        OR (
            action_code NOT IN ('CREATE_TYPE', 'UPDATE_TYPE')
            AND qualification_claim_id IS NOT NULL
            AND claimant_club_profile_id IS NOT NULL
        )
    ),
    CONSTRAINT ck_qualification_event_source CHECK (
        (
            action_code IN ('APPROVE', 'RETURN', 'REVOKE', 'SUPERSEDE')
            AND source_event_id IS NOT NULL
        )
        OR (
            action_code NOT IN ('APPROVE', 'RETURN', 'REVOKE', 'SUPERSEDE')
            AND source_event_id IS NULL
        )
    ),
    INDEX idx_qualification_event_history (qualification_claim_id, action_code, qualification_event_id),
    INDEX idx_qualification_event_head (
        club_id,
        qualification_type_id,
        claimant_club_profile_id,
        action_code,
        qualification_event_id
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qualification_operation (
    qualification_operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    operation_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_club_profile_id BIGINT NOT NULL,
    qualification_event_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_qualification_operation_key UNIQUE (club_id, operation_key),
    CONSTRAINT fk_qualification_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_qualification_operation_actor FOREIGN KEY (actor_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_qualification_operation_event FOREIGN KEY (qualification_event_id, club_id) REFERENCES qualification_event (qualification_event_id, club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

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

-- Presentation receipts are separate from immutable badge ownership.
CREATE TABLE IF NOT EXISTS personal_badge_receipt (
    personal_achievement_id BIGINT NOT NULL PRIMARY KEY,
    viewed_at DATETIME(6) NOT NULL,

    CONSTRAINT fk_personal_badge_receipt_award FOREIGN KEY (personal_achievement_id) REFERENCES personal_achievement (personal_achievement_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Explicit public profile badge selection. Safe to repeat; no existing trophies or consent are copied.
CREATE TABLE IF NOT EXISTS personal_profile_badge (
    personal_profile_badge_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    profile_id BIGINT NOT NULL,
    display_order INT NOT NULL,
    challenge_id VARCHAR(60) NOT NULL,

    CONSTRAINT uk_profile_badge_slot UNIQUE (profile_id, display_order),
    CONSTRAINT uk_profile_badge_challenge UNIQUE (profile_id, challenge_id),

    CONSTRAINT ck_profile_badge_slot CHECK (display_order BETWEEN 0 AND 2),
    CONSTRAINT fk_profile_badge_achievement FOREIGN KEY (profile_id, challenge_id) REFERENCES personal_achievement (profile_id, challenge_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS club_handover_history (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    club_handover_history_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_handover_note_id BIGINT NOT NULL,
    club_position_id BIGINT NULL,
    assigned_club_profile_id BIGINT NULL,
    from_term_id BIGINT NULL,
    to_term_id BIGINT NULL,
    references_json TEXT NULL,
    revision BIGINT NOT NULL,
    action_code VARCHAR(30) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    position_name VARCHAR(200) NULL,
    assigned_name VARCHAR(200) NULL,
    actor_club_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(200) NOT NULL,
    reason VARCHAR(1000) NULL,
    due_at DATETIME NULL,
    recorded_at DATETIME NOT NULL,
    INDEX idx_handover_history_note (club_id, club_handover_note_id, club_handover_history_id),

    CONSTRAINT fk_handover_history_note FOREIGN KEY (club_handover_note_id) REFERENCES club_handover_note (club_handover_note_id),
    CONSTRAINT fk_handover_history_club FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS profile_push_subscription (
    profile_push_subscription_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    profile_id BIGINT NOT NULL,
    endpoint_hash VARCHAR(64) NOT NULL UNIQUE,
    endpoint VARCHAR(2000) NOT NULL,
    p256dh VARCHAR(200) NOT NULL,
    auth_key VARCHAR(100) NOT NULL,
    last_notification_id BIGINT NOT NULL,
    quiet_start INT NOT NULL,
    quiet_end INT NOT NULL,
    timezone VARCHAR(80) NOT NULL,
    next_attempt_at DATETIME NOT NULL,
    INDEX idx_push_pending (next_attempt_at, profile_push_subscription_id),

    CONSTRAINT fk_push_profile FOREIGN KEY (profile_id) REFERENCES profile_user (profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS profile_push_receipt (
    profile_push_receipt_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    subscription_id BIGINT NOT NULL,
    notification_id BIGINT NOT NULL,
    UNIQUE KEY uk_push_receipt (subscription_id, notification_id),

    CONSTRAINT fk_push_receipt_subscription FOREIGN KEY (subscription_id) REFERENCES profile_push_subscription (profile_push_subscription_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS club_position_activity (
    actor_mode VARCHAR(10) NULL COMMENT 'USER/ADMIN; NULL means historical mode unknown',
    club_position_activity_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    club_position_id BIGINT NOT NULL,
    assignment_history_id BIGINT NULL,
    actor_club_profile_id BIGINT NULL,
    actor_name VARCHAR(100) NOT NULL,
    position_name VARCHAR(100) NOT NULL,
    feature_key VARCHAR(50) NOT NULL,
    action_code VARCHAR(100) NOT NULL,
    subject VARCHAR(100) NOT NULL,
    detail_text VARCHAR(500) NOT NULL,
    resource_type VARCHAR(30) NULL,
    resource_id BIGINT NULL,
    resource_version INT NULL,
    todo_item_id BIGINT NULL,
    occurred_at DATETIME(6) NOT NULL,
    INDEX idx_position_activity_feed (club_id, club_position_id, club_position_activity_id),

    CONSTRAINT fk_position_activity_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_position_activity_position FOREIGN KEY (club_position_id) REFERENCES club_position (club_position_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive club bylaws schema. Run in the intended SEMO schema; existing data is preserved.
CREATE TABLE IF NOT EXISTS club_rule (
    rule_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    draft_title VARCHAR(200) NOT NULL,
    draft_content LONGTEXT NOT NULL,
    draft_reason VARCHAR(1000) NOT NULL,
    draft_effective_date DATE NOT NULL,
    draft_acknowledgement_required BOOLEAN NOT NULL,
    draft_pending BOOLEAN NOT NULL,
    last_version INT NOT NULL DEFAULT 0,
    archived_at DATETIME(6) NULL,
    archive_reason VARCHAR(1000) NULL,
    updated_by_club_profile_id BIGINT NOT NULL,
    action_at DATETIME(6) NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_club_rule_request UNIQUE (club_id, request_key),
    CONSTRAINT uk_club_rule_scope UNIQUE (rule_id, club_id),

    CONSTRAINT fk_club_rule_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_club_rule_actor FOREIGN KEY (updated_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_club_rule_list (club_id, archived_at, rule_id),

    CONSTRAINT ck_club_rule_version CHECK (
        last_version >= 0
        AND revision >= 0
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS club_rule_version (
    rule_version_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    rule_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    version_number INT NOT NULL,
    title VARCHAR(200) NOT NULL,
    content LONGTEXT NOT NULL,
    change_reason VARCHAR(1000) NOT NULL,
    effective_date DATE NOT NULL,
    acknowledgement_required BOOLEAN NOT NULL,
    published_by_club_profile_id BIGINT NOT NULL,
    publisher_name VARCHAR(100) NOT NULL,
    cancelled_at DATETIME(6) NULL,
    cancel_reason VARCHAR(1000) NULL,
    cancelled_by_club_profile_id BIGINT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_club_rule_version UNIQUE (rule_id, version_number),
    CONSTRAINT uk_club_rule_version_scope UNIQUE (rule_version_id, club_id),

    CONSTRAINT fk_club_rule_version_rule FOREIGN KEY (rule_id, club_id) REFERENCES club_rule (rule_id, club_id),
    CONSTRAINT fk_club_rule_version_actor FOREIGN KEY (published_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_club_rule_cancel_actor FOREIGN KEY (cancelled_by_club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_club_rule_version_date (club_id, effective_date, rule_id),

    CONSTRAINT ck_club_rule_version_number CHECK (version_number > 0),
    CONSTRAINT ck_club_rule_cancel CHECK (
        (
            cancelled_at IS NULL
            AND cancel_reason IS NULL
            AND cancelled_by_club_profile_id IS NULL
        )
        OR (
            cancelled_at IS NOT NULL
            AND cancel_reason IS NOT NULL
            AND cancelled_by_club_profile_id IS NOT NULL
        )
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS club_rule_acknowledgement (
    acknowledgement_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    rule_version_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    acknowledged_at DATETIME(6) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_club_rule_ack UNIQUE (rule_version_id, club_profile_id),
    CONSTRAINT fk_club_rule_ack_version FOREIGN KEY (rule_version_id, club_id) REFERENCES club_rule_version (rule_version_id, club_id),

    CONSTRAINT fk_club_rule_ack_profile FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_club_rule_ack_member (club_id, club_profile_id, rule_version_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive course schema. Preserve existing club data.
CREATE TABLE IF NOT EXISTS course_cohort (
    cohort_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(160) NOT NULL,
    cohort_label VARCHAR(80) NOT NULL,
    description TEXT NOT NULL,
    status_code VARCHAR(24) NOT NULL,
    capacity INT NOT NULL,
    tuition_amount DECIMAL(15, 2) NOT NULL DEFAULT 0,
    tuition_instructions VARCHAR(2000) NOT NULL DEFAULT '',
    attendance_percent INT NOT NULL DEFAULT 0, -- 기존 필수 컬럼 호환용, 수료 판단에 사용하지 않음
    recruitment_open BOOLEAN NOT NULL DEFAULT FALSE,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_course_cohort_scope UNIQUE (cohort_id, club_id),
    CONSTRAINT fk_course_cohort_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    INDEX idx_course_cohort_list (club_id, status_code, cohort_id),

    CONSTRAINT ck_course_cohort_limits CHECK (
        capacity BETWEEN 1 AND 200
        AND attendance_percent BETWEEN 0 AND 100
        AND tuition_amount >= 0
        AND revision >= 0
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS course_instructor (
    instructor_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    cohort_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    introduction VARCHAR(1000) NOT NULL,
    public_contact_text VARCHAR(200) NOT NULL DEFAULT '',
    contact_text VARCHAR(200) NOT NULL,
    bank_name VARCHAR(100) NOT NULL,
    account_number VARCHAR(100) NOT NULL,
    account_holder VARCHAR(100) NOT NULL,
    assigned_at DATETIME(6) NOT NULL,
    ended_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_course_instructor_scope UNIQUE (instructor_id, club_id),
    CONSTRAINT fk_course_instructor_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_course_instructor_cohort FOREIGN KEY (cohort_id, club_id) REFERENCES course_cohort (cohort_id, club_id),
    CONSTRAINT fk_course_instructor_club_profile_id FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT uk_course_instructor_parent UNIQUE (instructor_id, cohort_id, club_id),

    INDEX idx_course_instructor_lookup (club_profile_id, ended_at, cohort_id),
    INDEX idx_course_instructor_list (club_id, cohort_id, instructor_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS course_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    cohort_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    action_code VARCHAR(40) NOT NULL,
    subject_id BIGINT NULL,
    detail_text VARCHAR(2000) NOT NULL,
    private_event BOOLEAN NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_course_event_scope UNIQUE (event_id, club_id),
    CONSTRAINT fk_course_event_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_course_event_cohort FOREIGN KEY (cohort_id, club_id) REFERENCES course_cohort (cohort_id, club_id),
    CONSTRAINT fk_course_event_actor_profile_id FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_course_event_list (club_id, cohort_id, event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS course_operation (
    operation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    cohort_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    CONSTRAINT uk_course_operation_0 UNIQUE (club_id, request_key),
    CONSTRAINT uk_course_operation_scope UNIQUE (operation_id, club_id),

    CONSTRAINT fk_course_operation_club FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_course_operation_cohort FOREIGN KEY (cohort_id, club_id) REFERENCES course_cohort (cohort_id, club_id),

    CONSTRAINT fk_course_operation_actor_profile_id FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_course_operation_list (club_id, cohort_id, operation_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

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

-- Additive guest participation records. Existing membership is unchanged.
CREATE TABLE IF NOT EXISTS guest_setting (
    club_id BIGINT PRIMARY KEY,
    max_visits INT NOT NULL,
    member_invites BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS guest_session (
    session_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    deadline_at DATETIME(6) NOT NULL,
    capacity INT NOT NULL,
    location_summary VARCHAR(200) NOT NULL,
    meeting_guide VARCHAR(2000) NOT NULL,
    preparation VARCHAR(2000) NOT NULL,
    fee_guide VARCHAR(1000) NOT NULL,
    public_recruitment BOOLEAN NOT NULL,
    status_code VARCHAR(24) NOT NULL,
    revision BIGINT NOT NULL,
    next_waitlist_order BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_guest_session_request (club_id, request_key),
    INDEX ix_guest_session_dates (club_id, status_code, starts_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS guest_application (
    application_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    session_id BIGINT NULL,
    event_id BIGINT NULL,
    event_title VARCHAR(200) NULL,
    request_key VARCHAR(36) NULL,
    starts_at DATETIME(6) NULL,
    ends_at DATETIME(6) NULL,
    meeting_guide VARCHAR(2000) NULL,
    profile_id BIGINT NULL,
    guest_contact VARCHAR(100) NULL,
    display_name VARCHAR(100) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    status_code VARCHAR(24) NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    inviter_profile_id BIGINT NULL,
    submitted_by_profile_id BIGINT NULL,
    submitted_by_name VARCHAR(100) NULL,
    review_reason VARCHAR(1000) NOT NULL,
    waitlist_order BIGINT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_guest_request_key (club_id, request_key),
    UNIQUE KEY uk_guest_application_person (session_id, profile_id),
    INDEX ix_guest_application_owner (profile_id, application_id),
    INDEX ix_guest_application_queue (club_id, session_id, status_code, waitlist_order),

    CONSTRAINT fk_guest_application_session FOREIGN KEY (session_id) REFERENCES guest_session (session_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS guest_invite (
    invite_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    session_id BIGINT NOT NULL,
    inviter_profile_id BIGINT NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    claimed_profile_id BIGINT NULL,
    revoked BOOLEAN NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_guest_invite_token (token_hash),
    INDEX ix_guest_invite_member (club_id, inviter_profile_id, session_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS guest_audit (
    audit_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    session_id BIGINT NULL,
    application_id BIGINT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    action_code VARCHAR(40) NOT NULL,
    detail VARCHAR(3000) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX ix_guest_audit_session (club_id, session_id, audit_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Shared exchange with independently confirmed participating clubs.
CREATE TABLE IF NOT EXISTS club_exchange (
    exchange_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    location_label VARCHAR(200) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    cancel_reason VARCHAR(1000) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_club_exchange_request (club_id, request_key),
    INDEX ix_club_exchange_discovery (status_code, starts_at, exchange_id),
    INDEX ix_club_exchange_host (club_id, exchange_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS exchange_participation (
    participation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    exchange_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    direction VARCHAR(20) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    reply VARCHAR(1000) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_exchange_participation_club (exchange_id, club_id),
    INDEX ix_exchange_participation_club (club_id, status_code, exchange_id),

    CONSTRAINT fk_exchange_participation_event FOREIGN KEY (exchange_id) REFERENCES club_exchange (exchange_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS exchange_audit (
    audit_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    exchange_id BIGINT NOT NULL,
    club_id BIGINT NOT NULL,
    participation_id BIGINT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    action_code VARCHAR(30) NOT NULL,
    detail VARCHAR(1000) NOT NULL,
    create_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    update_date DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX ix_exchange_audit_event (exchange_id, audit_id),

    CONSTRAINT fk_exchange_audit_event FOREIGN KEY (exchange_id) REFERENCES club_exchange (exchange_id),
    CONSTRAINT fk_exchange_audit_participation FOREIGN KEY (participation_id) REFERENCES exchange_participation (participation_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Independent member marketplace; no payment or finance records.
CREATE TABLE IF NOT EXISTS market_item (
    item_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    seller_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    category_code VARCHAR(20) NOT NULL,
    trade_type VARCHAR(10) NOT NULL,
    price BIGINT NOT NULL,
    condition_label VARCHAR(200) NOT NULL,
    area_label VARCHAR(200) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    hidden TINYINT(1) NOT NULL,
    moderation_reason VARCHAR(1000) NOT NULL,
    reserved_application_id BIGINT NULL,
    content_version BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_market_item UNIQUE (club_id, request_key),
    CONSTRAINT fk_market_item_club_id FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_market_item_seller_profile_id FOREIGN KEY (seller_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_market_item_list (club_id, hidden, status_code, item_id),
    INDEX idx_market_item_seller (club_id, seller_profile_id, item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS market_item_version (
    version_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    item_id BIGINT NOT NULL,
    content_version BIGINT NOT NULL,
    title VARCHAR(160) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    category_code VARCHAR(20) NOT NULL,
    trade_type VARCHAR(10) NOT NULL,
    price BIGINT NOT NULL,
    condition_label VARCHAR(200) NOT NULL,
    area_label VARCHAR(200) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_market_item_version UNIQUE (item_id, content_version),
    CONSTRAINT fk_market_item_version_item_id FOREIGN KEY (item_id) REFERENCES market_item (item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS market_application (
    application_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    applicant_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    contact_hint VARCHAR(200) NOT NULL,
    status_code VARCHAR(24) NOT NULL,
    accepted_version BIGINT NOT NULL,
    reservation_note VARCHAR(1000) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_market_application UNIQUE (item_id, applicant_profile_id),
    CONSTRAINT fk_market_application_club_id FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_market_application_item_id FOREIGN KEY (item_id) REFERENCES market_item (item_id),
    CONSTRAINT fk_market_application_applicant_profile_id FOREIGN KEY (applicant_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_market_application_mine (club_id, applicant_profile_id, status_code, application_id),
    INDEX idx_market_application_queue (item_id, status_code, application_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS market_audit (
    audit_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    item_id BIGINT NOT NULL,
    application_id BIGINT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    action_code VARCHAR(32) NOT NULL,
    detail VARCHAR(1500) NOT NULL,
    content_version BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_market_audit_item_id FOREIGN KEY (item_id) REFERENCES market_item (item_id),
    CONSTRAINT fk_market_audit_application_id FOREIGN KEY (application_id) REFERENCES market_application (application_id),

    INDEX idx_market_audit_history (item_id, application_id, audit_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS market_report (
    report_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    item_id BIGINT NOT NULL,
    reporter_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    category_code VARCHAR(20) NOT NULL,
    reason VARCHAR(1500) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    resolution VARCHAR(1500) NOT NULL,
    reviewer_name VARCHAR(100) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_market_report UNIQUE (club_id, reporter_profile_id, request_key),
    CONSTRAINT fk_market_report_item_id FOREIGN KEY (item_id) REFERENCES market_item (item_id),

    CONSTRAINT fk_market_report_club_id FOREIGN KEY (club_id) REFERENCES club (club_id),
    CONSTRAINT fk_market_report_reporter_profile_id FOREIGN KEY (reporter_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_market_report_queue (club_id, status_code, report_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS market_policy (
    club_id BIGINT PRIMARY KEY,
    rules_text VARCHAR(3000) NOT NULL,
    posting_enabled TINYINT(1) NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_market_policy_club_id FOREIGN KEY (club_id) REFERENCES club (club_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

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

-- Additive independent surveys. Apply only to the intended SEMO schema. Existing data and activation are preserved.
CREATE TABLE IF NOT EXISTS survey_form (
    survey_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    status_code VARCHAR(10) NOT NULL,
    created_by_club_profile_id BIGINT NOT NULL,
    published_at DATETIME(6) NULL,
    closed_at DATETIME(6) NULL,
    deleted BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_survey_request UNIQUE (club_id, request_key),
    CONSTRAINT fk_survey_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_survey_actor FOREIGN KEY (created_by_club_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_survey_status CHECK (status_code IN ('DRAFT', 'OPEN', 'CLOSED')),

    INDEX idx_survey_list (club_id, deleted, status_code, survey_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS survey_question (
    question_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    survey_id BIGINT NOT NULL,
    type_code VARCHAR(10) NOT NULL,
    prompt VARCHAR(500) NOT NULL,
    required BOOLEAN NOT NULL,
    sort_order INT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_survey_question FOREIGN KEY (survey_id) REFERENCES survey_form (survey_id),
    CONSTRAINT uk_survey_question_order UNIQUE (survey_id, sort_order),

    CONSTRAINT ck_survey_question_type CHECK (type_code IN ('SINGLE', 'MULTIPLE', 'TEXT', 'RATING'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS survey_option (
    option_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_id BIGINT NOT NULL,
    label VARCHAR(200) NOT NULL,
    sort_order INT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_survey_option FOREIGN KEY (question_id) REFERENCES survey_question (question_id),
    CONSTRAINT uk_survey_option_order UNIQUE (question_id, sort_order)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS survey_response (
    response_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    survey_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    member_name VARCHAR(100) NOT NULL,
    revision BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_survey_response FOREIGN KEY (survey_id) REFERENCES survey_form (survey_id),
    CONSTRAINT fk_survey_respondent FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT uk_survey_respondent UNIQUE (survey_id, club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS survey_answer (
    answer_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    response_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    text_value VARCHAR(2000) NULL,
    rating_value INT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_survey_answer_response FOREIGN KEY (response_id) REFERENCES survey_response (response_id),
    CONSTRAINT fk_survey_answer_question FOREIGN KEY (question_id) REFERENCES survey_question (question_id),

    CONSTRAINT uk_survey_answer UNIQUE (response_id, question_id),

    INDEX idx_survey_answer_question (question_id, answer_id),

    CONSTRAINT ck_survey_rating CHECK (
        rating_value IS NULL
        OR rating_value BETWEEN 1 AND 5
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS survey_answer_choice (
    choice_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    response_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    option_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_survey_choice_response FOREIGN KEY (response_id) REFERENCES survey_response (response_id),
    CONSTRAINT fk_survey_choice_question FOREIGN KEY (question_id) REFERENCES survey_question (question_id),

    CONSTRAINT fk_survey_choice_option FOREIGN KEY (option_id) REFERENCES survey_option (option_id),
    CONSTRAINT uk_survey_choice UNIQUE (response_id, question_id, option_id),

    INDEX idx_survey_choice_option (question_id, option_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive member Q&A. Run only in the intended SEMO schema. Existing data and activations are preserved.
CREATE TABLE IF NOT EXISTS qa_question (
    question_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    author_profile_id BIGINT NOT NULL,
    author_name VARCHAR(100) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body VARCHAR(5000) NOT NULL,
    status_code VARCHAR(12) NOT NULL,
    accepted_answer_id BIGINT NULL,
    discussion_started BOOLEAN NOT NULL,
    hidden BOOLEAN NOT NULL,
    moderation_reason VARCHAR(1000) NOT NULL,
    deleted BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_qa_question_request UNIQUE (club_id, author_profile_id, request_key),
    CONSTRAINT fk_qa_question_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_qa_question_author FOREIGN KEY (author_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_qa_question_status CHECK (status_code IN ('OPEN', 'RESOLVED')),

    CONSTRAINT ck_qa_question_acceptance CHECK (
        accepted_answer_id IS NULL
        OR status_code = 'RESOLVED'
    ),
    INDEX idx_qa_question_list (club_id, deleted, hidden, status_code, question_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qa_answer (
    answer_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_id BIGINT NOT NULL,
    author_profile_id BIGINT NOT NULL,
    author_name VARCHAR(100) NOT NULL,
    body VARCHAR(5000) NOT NULL,
    accepted_once BOOLEAN NOT NULL,
    hidden BOOLEAN NOT NULL,
    moderation_reason VARCHAR(1000) NOT NULL,
    deleted BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_qa_answer_question FOREIGN KEY (question_id) REFERENCES qa_question (question_id),
    CONSTRAINT fk_qa_answer_author FOREIGN KEY (author_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_qa_answer_list (question_id, deleted, hidden, answer_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS qa_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    question_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    answer_id BIGINT NULL,
    note VARCHAR(3000) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_qa_event_question FOREIGN KEY (question_id) REFERENCES qa_question (question_id),
    CONSTRAINT fk_qa_event_actor FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_qa_event_answer FOREIGN KEY (answer_id) REFERENCES qa_answer (answer_id),
    CONSTRAINT uk_qa_event_request UNIQUE (question_id, request_key),

    INDEX idx_qa_event_list (question_id, event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Independent free raffle: additive schema only. No payments or benefits required.
CREATE TABLE IF NOT EXISTS raffle_campaign (
    raffle_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    prize_description VARCHAR(3000) NOT NULL,
    rules VARCHAR(3000) NOT NULL,
    winner_count INT NOT NULL,
    status_code VARCHAR(12) NOT NULL,
    revision BIGINT NOT NULL,
    created_by_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    published_at DATETIME(6) NULL,
    closed_at DATETIME(6) NULL,
    deleted BOOLEAN NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_raffle_campaign_request UNIQUE (club_id, request_key),
    CONSTRAINT fk_raffle_campaign_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_raffle_campaign_author FOREIGN KEY (created_by_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_raffle_status CHECK (status_code IN ('DRAFT', 'OPEN', 'CLOSED', 'DRAWN', 'CANCELLED')),

    CONSTRAINT ck_raffle_winners CHECK (winner_count BETWEEN 1 AND 100),

    INDEX idx_raffle_campaign_list (club_id, deleted, status_code, raffle_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS raffle_entry (
    entry_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    raffle_id BIGINT NOT NULL,
    club_profile_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    entered BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_raffle_entry_member UNIQUE (raffle_id, club_profile_id),
    CONSTRAINT fk_raffle_entry_campaign FOREIGN KEY (raffle_id) REFERENCES raffle_campaign (raffle_id),

    CONSTRAINT fk_raffle_entry_member FOREIGN KEY (club_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_raffle_entry_pool (raffle_id, entered, entry_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS raffle_round (
    round_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    raffle_id BIGINT NOT NULL,
    round_number INT NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    eligible_count INT NOT NULL,
    selected_count INT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_raffle_round_number UNIQUE (raffle_id, round_number),
    CONSTRAINT fk_raffle_round_campaign FOREIGN KEY (raffle_id) REFERENCES raffle_campaign (raffle_id),

    CONSTRAINT fk_raffle_round_actor FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_raffle_round_counts CHECK (
        eligible_count >= selected_count
        AND selected_count > 0
    )
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS raffle_selection (
    selection_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    raffle_id BIGINT NOT NULL,
    round_id BIGINT NOT NULL,
    entry_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    slot_number INT NOT NULL,
    current_winner BOOLEAN NOT NULL,
    replaces_selection_id BIGINT NULL,
    confirmed_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_raffle_selection_entry UNIQUE (raffle_id, entry_id),
    CONSTRAINT fk_raffle_selection_campaign FOREIGN KEY (raffle_id) REFERENCES raffle_campaign (raffle_id),

    CONSTRAINT fk_raffle_selection_round FOREIGN KEY (round_id) REFERENCES raffle_round (round_id),
    CONSTRAINT fk_raffle_selection_entry FOREIGN KEY (entry_id) REFERENCES raffle_entry (entry_id),

    CONSTRAINT fk_raffle_selection_previous FOREIGN KEY (replaces_selection_id) REFERENCES raffle_selection (selection_id),

    INDEX idx_raffle_selection_current (raffle_id, current_winner, slot_number)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS raffle_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    raffle_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_raffle_event_request UNIQUE (raffle_id, request_key),
    CONSTRAINT fk_raffle_event_campaign FOREIGN KEY (raffle_id) REFERENCES raffle_campaign (raffle_id),

    CONSTRAINT fk_raffle_event_actor FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Independent random wheel. Additive schema; no existing records or activations changed.
CREATE TABLE IF NOT EXISTS wheel_record (
    wheel_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    candidates_json TEXT NOT NULL,
    status_code VARCHAR(12) NOT NULL,
    revision BIGINT NOT NULL,
    spin_count BIGINT NOT NULL,
    created_by_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_wheel_record_request UNIQUE (club_id, request_key),
    CONSTRAINT fk_wheel_record_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_wheel_record_author FOREIGN KEY (created_by_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_wheel_status CHECK (status_code IN ('ACTIVE', 'ARCHIVED')),

    CONSTRAINT ck_wheel_counts CHECK (
        revision >= 0
        AND spin_count >= 0
    ),
    INDEX idx_wheel_record_list (club_id, status_code, wheel_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS wheel_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    wheel_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(12) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    title VARCHAR(100) NOT NULL,
    candidates_json TEXT NOT NULL,
    wheel_revision BIGINT NOT NULL,
    spin_number BIGINT NULL,
    selected_index INT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_wheel_event_request UNIQUE (wheel_id, request_key),
    CONSTRAINT uk_wheel_event_number UNIQUE (wheel_id, spin_number),

    CONSTRAINT fk_wheel_event_record FOREIGN KEY (wheel_id) REFERENCES wheel_record (wheel_id),
    CONSTRAINT fk_wheel_event_actor FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_wheel_event_type CHECK (event_type IN ('CREATE', 'EDIT', 'ARCHIVE', 'RESTORE', 'SPIN')),
    CONSTRAINT ck_wheel_event_result CHECK (
        (
            event_type = 'SPIN'
            AND spin_number IS NOT NULL
            AND spin_number > 0
            AND selected_index IS NOT NULL
            AND selected_index BETWEEN 0 AND 29
        )
        OR (
            event_type <> 'SPIN'
            AND spin_number IS NULL
            AND selected_index IS NULL
        )
    ),
    INDEX idx_wheel_event_history (wheel_id, event_type, event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Existing attendance and poll extensions; no catalog or activation changes.
CREATE TABLE IF NOT EXISTS schedule_attendance_qr (
    event_id BIGINT PRIMARY KEY,
    token_hash VARCHAR(64) NOT NULL,
    issuer_profile_id BIGINT NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_attendance_qr_event FOREIGN KEY (event_id) REFERENCES club_schedule_event (event_id) ON DELETE CASCADE,
    CONSTRAINT fk_attendance_qr_issuer FOREIGN KEY (issuer_profile_id) REFERENCES club_profile (club_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS schedule_vote_reminder (
    vote_id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL,
    minutes_before INT NOT NULL,
    revision BIGINT NOT NULL,
    dispatch_deadline DATETIME(6) NULL,
    after_profile_id BIGINT NOT NULL,
    completed_at DATETIME(6) NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT fk_vote_reminder_vote FOREIGN KEY (vote_id) REFERENCES club_schedule_vote (vote_id) ON DELETE CASCADE,
    CONSTRAINT ck_vote_reminder_lead CHECK (minutes_before IN (10, 60, 1440)),

    INDEX idx_vote_reminder_enabled (enabled, vote_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Additive only. Apply in the intended SEMO schema; preserves existing data and activations.
CREATE TABLE IF NOT EXISTS help_request (
    help_request_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    author_profile_id BIGINT NOT NULL,
    author_name VARCHAR(100) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body VARCHAR(5000) NOT NULL,
    location VARCHAR(200) NOT NULL,
    help_date DATE NULL,
    status_code VARCHAR(30) NOT NULL,
    selected_offer_id BIGINT NULL,
    offers_started BOOLEAN NOT NULL,
    revision BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_help_request_create UNIQUE (club_id, author_profile_id, request_key),
    CONSTRAINT fk_help_request_club FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_help_request_author FOREIGN KEY (author_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_help_request_status CHECK (
        status_code IN (
            'OPEN',
            'MATCHED',
            'IN_PROGRESS',
            'COMPLETION_REQUESTED',
            'COMPLETED',
            'CANCELLED'
        )
    ),
    CONSTRAINT ck_help_request_selection CHECK (
        (
            status_code = 'OPEN'
            AND selected_offer_id IS NULL
        )
        OR status_code = 'CANCELLED'
        OR (
            status_code IN ('MATCHED', 'IN_PROGRESS', 'COMPLETION_REQUESTED', 'COMPLETED')
            AND selected_offer_id IS NOT NULL
        )
    ),
    INDEX idx_help_request_list (club_id, status_code, help_request_id),
    INDEX idx_help_request_date (club_id, help_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS help_offer (
    offer_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    help_request_id BIGINT NOT NULL,
    author_profile_id BIGINT NOT NULL,
    author_name VARCHAR(100) NOT NULL,
    body VARCHAR(2000) NOT NULL,
    status_code VARCHAR(20) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_help_offer_member UNIQUE (help_request_id, author_profile_id),
    CONSTRAINT fk_help_offer_request FOREIGN KEY (help_request_id) REFERENCES help_request (help_request_id),

    CONSTRAINT fk_help_offer_author FOREIGN KEY (author_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_help_offer_status CHECK (status_code IN ('APPLIED', 'SELECTED', 'WITHDRAWN')),

    INDEX idx_help_offer_list (help_request_id, offer_id),
    INDEX idx_help_offer_member (author_profile_id, status_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS help_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    help_request_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    offer_id BIGINT NULL,
    note VARCHAR(2000) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_help_event_request UNIQUE (help_request_id, request_key),
    CONSTRAINT fk_help_event_request FOREIGN KEY (help_request_id) REFERENCES help_request (help_request_id),

    CONSTRAINT fk_help_event_actor FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_help_event_offer FOREIGN KEY (offer_id) REFERENCES help_offer (offer_id),

    INDEX idx_help_event_list (help_request_id, event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Independent secret friend. Additive schema only; activations and existing grants are preserved.
CREATE TABLE IF NOT EXISTS manitto_campaign (
    manitto_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    club_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(3000) NOT NULL,
    status_code VARCHAR(12) NOT NULL,
    revision BIGINT NOT NULL,
    created_by_profile_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_manitto_campaign_0 UNIQUE (club_id, request_key),
    CONSTRAINT fk_manitto_campaign_club_id FOREIGN KEY (club_id) REFERENCES club (club_id),

    CONSTRAINT fk_manitto_campaign_created_by_profile_id FOREIGN KEY (created_by_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_manitto_status CHECK (status_code IN ('OPEN', 'CLOSED', 'ASSIGNED', 'ENDED', 'REVEALED', 'CANCELLED')),

    CONSTRAINT ck_manitto_revision CHECK (revision >= 0),

    INDEX idx_manitto_list (club_id, status_code, manitto_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS manitto_participant (
    participant_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    manitto_id BIGINT NOT NULL,
    profile_id BIGINT NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    active TINYINT(1) NOT NULL,
    target_profile_id BIGINT NULL,
    confirmed TINYINT(1) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_manitto_participant_0 UNIQUE (manitto_id, profile_id),
    CONSTRAINT uk_manitto_participant_1 UNIQUE (manitto_id, target_profile_id),

    CONSTRAINT fk_manitto_participant_manitto_id FOREIGN KEY (manitto_id) REFERENCES manitto_campaign (manitto_id),
    CONSTRAINT fk_manitto_participant_profile_id FOREIGN KEY (profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT fk_manitto_participant_target_profile_id FOREIGN KEY (target_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT ck_manitto_not_self CHECK (
        target_profile_id IS NULL
        OR target_profile_id <> profile_id
    ),
    INDEX idx_manitto_participants (manitto_id, active, participant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS manitto_exclusion (
    exclusion_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    manitto_id BIGINT NOT NULL,
    first_profile_id BIGINT NOT NULL,
    second_profile_id BIGINT NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_manitto_exclusion_0 UNIQUE (manitto_id, first_profile_id, second_profile_id),
    CONSTRAINT fk_manitto_exclusion_manitto_id FOREIGN KEY (manitto_id) REFERENCES manitto_campaign (manitto_id),

    CONSTRAINT fk_manitto_exclusion_first_profile_id FOREIGN KEY (first_profile_id) REFERENCES club_profile (club_profile_id),
    CONSTRAINT fk_manitto_exclusion_second_profile_id FOREIGN KEY (second_profile_id) REFERENCES club_profile (club_profile_id),

    CONSTRAINT ck_manitto_pair CHECK (first_profile_id < second_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS manitto_event (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    manitto_id BIGINT NOT NULL,
    actor_profile_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL,
    event_type VARCHAR(20) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    create_date DATETIME(6) NOT NULL,
    update_date DATETIME(6) NOT NULL,

    CONSTRAINT uk_manitto_event_0 UNIQUE (manitto_id, request_key),
    CONSTRAINT fk_manitto_event_manitto_id FOREIGN KEY (manitto_id) REFERENCES manitto_campaign (manitto_id),

    CONSTRAINT fk_manitto_event_actor_profile_id FOREIGN KEY (actor_profile_id) REFERENCES club_profile (club_profile_id),

    INDEX idx_manitto_history (manitto_id, event_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
