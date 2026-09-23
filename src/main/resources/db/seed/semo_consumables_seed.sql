-- Run after semo_consumables_apply.sql in the intended SEMO schema.
USE SEMO;

-- Consumable stock feature. Existing club activation and delegated grants are unchanged.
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
    'CONSUMABLE_STOCK',
    '소모품 재고',
    '소모품의 입고·실사·지급과 부족 재고를 관리합니다.',
    'inventory',
    'USER_AND_ADMIN',
    1,
    180,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'CONSUMABLE_STOCK'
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
    'CONSUMABLE_VIEW',
    'CONSUMABLE_STOCK',
    '소모품 재고 운영 조회',
    '소모품과 지급 신청·입출고 원장을 조회합니다.',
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
            permission_key = 'CONSUMABLE_VIEW'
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
    'CONSUMABLE_MANAGE',
    'CONSUMABLE_STOCK',
    '소모품 재고 운영 관리',
    '소모품을 등록하고 입고·실사·지급을 처리합니다.',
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
            permission_key = 'CONSUMABLE_MANAGE'
    );
