-- Free raffle catalog only; existing activations and grants are preserved.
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
    'FREE_RAFFLE',
    '무료 추첨',
    '응모한 회원을 대상으로 경품을 추첨하고 이력을 확인합니다.',
    'redeem',
    'USER_AND_ADMIN',
    1,
    370,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'FREE_RAFFLE'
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
    'RAFFLE_VIEW',
    'FREE_RAFFLE',
    '추첨 조회',
    '응모 및 추첨 운영 현황을 조회합니다.',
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
            permission_key = 'RAFFLE_VIEW'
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
    'RAFFLE_MANAGE',
    'FREE_RAFFLE',
    '추첨 운영',
    '무료 응모 모집과 추첨 및 재추첨을 운영합니다.',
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
            permission_key = 'RAFFLE_MANAGE'
    );
