-- Run after semo_carpool_apply.sql in the intended SEMO schema.
USE SEMO;

-- Carpool is optional. Preserve all existing activation and delegated grants.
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
    'CARPOOL',
    '카풀',
    '이동별 좌석과 운전자 승인·승차 취소를 관리합니다.',
    'directions_car',
    'USER_AND_ADMIN',
    1,
    210,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'CARPOOL'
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
    'CARPOOL_VIEW',
    'CARPOOL',
    '카풀 조회',
    '이동별 좌석과 승차 신청·처리 이력을 조회합니다. 상세 집결 정보는 승인 당사자에게만 공개됩니다.',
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
            permission_key = 'CARPOOL_VIEW'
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
    'CARPOOL_MANAGE',
    'CARPOOL',
    '카풀 관리',
    '승차 신청을 반려하거나 이동을 취소합니다. 승차 승인은 해당 운전자가 직접 처리합니다.',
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
            permission_key = 'CARPOOL_MANAGE'
    );
