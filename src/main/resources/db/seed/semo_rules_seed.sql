-- Run after semo_rules_apply.sql. Initial OFF; preserve existing activations and grants.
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
    'CLUB_RULES',
    '모임 회칙',
    '회원 자격·회비·임원·운영 수칙의 시행본과 개정 이력·회원 확인을 관리합니다.',
    'gavel',
    'USER_AND_ADMIN',
    1,
    280,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'CLUB_RULES'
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
    'RULE_VIEW',
    'CLUB_RULES',
    '회칙 운영 조회',
    '회칙 초안과 발행 이력·회원 확인 현황을 조회합니다.',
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
            permission_key = 'RULE_VIEW'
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
    'RULE_MANAGE',
    'CLUB_RULES',
    '회칙 운영 관리',
    '회칙을 제정·개정하고 시행 예고를 취소하거나 적용을 종료합니다.',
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
            permission_key = 'RULE_MANAGE'
    );
