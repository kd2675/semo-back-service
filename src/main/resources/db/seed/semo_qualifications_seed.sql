-- Run after semo_qualifications_apply.sql in the intended SEMO schema.
USE SEMO;

-- Optional feature. Preserve existing activations, grants and recognition history.
INSERT INTO
    feature_catalog (
        feature_key,
        display_name,
        description,
        icon_name,
        navigation_scope,
        active,
        sort_order,
        create_date,
        update_date
    )
SELECT
    'ACTIVITY_QUALIFICATION',
    '활동 자격·수료',
    '모임 내 인정 기준과 증빙 심사·유효기간·갱신 이력을 관리합니다.',
    'workspace_premium',
    'USER_AND_ADMIN',
    1,
    270,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'ACTIVITY_QUALIFICATION'
    );

INSERT INTO
    feature_permission_catalog (
        permission_key,
        feature_key,
        display_name,
        description,
        ownership_scope,
        active,
        sort_order,
        create_date,
        update_date
    )
SELECT
    'QUALIFICATION_VIEW',
    'ACTIVITY_QUALIFICATION',
    '활동 자격 조회',
    '활동 자격 신청과 인정·갱신·취소 이력을 조회합니다.',
    'CLUB',
    1,
    10,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'QUALIFICATION_VIEW'
    );

INSERT INTO
    feature_permission_catalog (
        permission_key,
        feature_key,
        display_name,
        description,
        ownership_scope,
        active,
        sort_order,
        create_date,
        update_date
    )
SELECT
    'QUALIFICATION_MANAGE',
    'ACTIVITY_QUALIFICATION',
    '활동 자격 심사',
    '모임의 인정 기준을 관리하고 다른 회원의 신청 심사·갱신·인정 취소를 처리합니다.',
    'CLUB',
    1,
    20,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'QUALIFICATION_MANAGE'
    );
