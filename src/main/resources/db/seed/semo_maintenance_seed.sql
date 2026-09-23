-- Run after semo_maintenance_apply.sql in the intended SEMO schema.
USE SEMO;

-- Facility inspection and repair. Existing activation and delegated grants are unchanged.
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
    'FACILITY_MAINTENANCE',
    '시설 점검·수리',
    '시설의 점검 기한·고장 조치·복구 확인을 관리합니다.',
    'construction',
    'USER_AND_ADMIN',
    1,
    190,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'FACILITY_MAINTENANCE'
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
    'MAINTENANCE_VIEW',
    'FACILITY_MAINTENANCE',
    '시설 점검 운영 조회',
    '시설 점검과 고장·조치·확인 이력을 조회합니다.',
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
            permission_key = 'MAINTENANCE_VIEW'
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
    'MAINTENANCE_MANAGE',
    'FACILITY_MAINTENANCE',
    '시설 점검 운영 관리',
    '시설 점검·담당 배정·복구 확인과 재작업을 관리합니다.',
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
            permission_key = 'MAINTENANCE_MANAGE'
    );
