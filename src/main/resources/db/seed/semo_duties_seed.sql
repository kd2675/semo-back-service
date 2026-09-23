-- Run after semo_duties_apply.sql in the intended SEMO schema.
USE SEMO;

-- Shift duty is optional. Preserve all existing activation and delegated grants.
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
    'SHIFT_DUTY',
    '교대·당번',
    '교대 공석과 대체 동의·배정 승인·마감을 관리합니다.',
    'calendar_clock',
    'USER_AND_ADMIN',
    1,
    200,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'SHIFT_DUTY'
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
    'DUTY_VIEW',
    'SHIFT_DUTY',
    '교대·당번 조회',
    '교대별 배정과 신청·대체 동의·처리 이력을 조회합니다.',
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
            permission_key = 'DUTY_VIEW'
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
    'DUTY_MANAGE',
    'SHIFT_DUTY',
    '교대·당번 관리',
    '교대 공석 신청·대체 배정을 승인하고 운영을 마감합니다.',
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
            permission_key = 'DUTY_MANAGE'
    );
