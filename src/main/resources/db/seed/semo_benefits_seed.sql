-- Run after semo_benefits_apply.sql in the intended SEMO schema.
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
    'MEMBERSHIP_BENEFIT',
    '회원 혜택',
    '기간·회원별 한도에 따른 혜택 발급·사용·정정을 관리합니다.',
    'redeem',
    'USER_AND_ADMIN',
    1,
    230,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'MEMBERSHIP_BENEFIT'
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
    'BENEFIT_VIEW',
    'MEMBERSHIP_BENEFIT',
    '회원 혜택 조회',
    '혜택별 발급·사용과 정정 이력을 조회합니다.',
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
            permission_key = 'BENEFIT_VIEW'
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
    'BENEFIT_MANAGE',
    'MEMBERSHIP_BENEFIT',
    '회원 혜택 관리',
    '혜택 조건과 사용 확인·정정·취소·만료를 관리합니다.',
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
            permission_key = 'BENEFIT_MANAGE'
    );
