-- Run after semo_volunteer_hours_apply.sql in the intended SEMO schema.
USE SEMO;

-- Optional feature. Preserve existing activations, grants and records.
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
    'VOLUNTEER_HOURS',
    '봉사시간 확인',
    '활동 시간과 증빙을 신청하고 인정·보완·정정 이력을 관리합니다.',
    'volunteer_activism',
    'USER_AND_ADMIN',
    1,
    250,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'VOLUNTEER_HOURS'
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
    'VOLUNTEER_VIEW',
    'VOLUNTEER_HOURS',
    '봉사시간 조회',
    '모임의 활동 시간 신청·증빙·인정과 정정 이력을 조회합니다.',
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
            permission_key = 'VOLUNTEER_VIEW'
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
    'VOLUNTEER_MANAGE',
    'VOLUNTEER_HOURS',
    '봉사시간 확인',
    '다른 회원의 시간 신청을 확인·보완 요청하고 잘못된 인정을 취소합니다.',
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
            permission_key = 'VOLUNTEER_MANAGE'
    );
