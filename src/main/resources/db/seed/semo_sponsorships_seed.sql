-- Run after semo_sponsorships_apply.sql in the intended SEMO schema.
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
    'SPONSORSHIP',
    '후원·협력',
    '협력 기간·배타 조건과 양쪽 제공 항목의 증빙·이행을 관리합니다.',
    'handshake',
    'USER_AND_ADMIN',
    1,
    240,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'SPONSORSHIP'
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
    'SPONSORSHIP_VIEW',
    'SPONSORSHIP',
    '후원·협력 조회',
    '협력 조건과 제공 항목·증빙·이행 이력을 조회합니다.',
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
            permission_key = 'SPONSORSHIP_VIEW'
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
    'SPONSORSHIP_MANAGE',
    'SPONSORSHIP',
    '후원·협력 관리',
    '협력 기간·배타 조건·담당 배정·증빙 검토·종료·갱신을 관리합니다.',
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
            permission_key = 'SPONSORSHIP_MANAGE'
    );
