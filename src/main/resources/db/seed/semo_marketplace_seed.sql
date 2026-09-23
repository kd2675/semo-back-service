-- Optional marketplace starts OFF. No existing activation or position grant is changed.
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
    'MEMBER_MARKET',
    '회원 나눔·중고 장터',
    '회원 개인 물품의 나눔·거래 신청과 예약·전달을 관리합니다.',
    'storefront',
    'USER_AND_ADMIN',
    1,
    340,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'MEMBER_MARKET'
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
    'MARKET_VIEW',
    'MEMBER_MARKET',
    '장터 운영 조회',
    '신고와 거래 처리 기록을 조회합니다.',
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
            permission_key = 'MARKET_VIEW'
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
    'MARKET_MANAGE',
    'MEMBER_MARKET',
    '장터 운영',
    '게시 기준과 신고·공개 제한을 관리합니다.',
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
            permission_key = 'MARKET_MANAGE'
    );
