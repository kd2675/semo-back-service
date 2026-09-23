-- Default OFF. Catalog only; no automatic activation or position grants.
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
    'MANITTO',
    '마니또·비밀 친구',
    '참가 회원 모두에게 비밀 친구를 배정하고 종료 후 공개합니다.',
    'diversity_1',
    'USER_AND_ADMIN',
    1,
    400,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'MANITTO'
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
    'MANITTO_VIEW',
    'MANITTO',
    '마니또 조회',
    '모집과 참가 현황을 조회합니다.',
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
            permission_key = 'MANITTO_VIEW'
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
    'MANITTO_MANAGE',
    'MANITTO',
    '마니또 운영',
    '모집·제외 조건·비공개 배정·종료·공개를 운영합니다.',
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
            permission_key = 'MANITTO_MANAGE'
    );
