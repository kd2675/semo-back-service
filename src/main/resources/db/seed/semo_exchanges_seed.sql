-- New feature starts disabled. Enabling it never grants another club access to internal data.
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
    'CLUB_EXCHANGE',
    '모임 간 교류',
    '날짜·시간을 정해 교류를 모집하고 여러 모임의 참여를 확정합니다.',
    'handshake',
    'USER_AND_ADMIN',
    1,
    330,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'CLUB_EXCHANGE'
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
    'EXCHANGE_VIEW',
    'CLUB_EXCHANGE',
    '교류 운영 조회',
    '우리 모임의 교류 신청·제안과 처리 이력을 조회합니다.',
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
            permission_key = 'EXCHANGE_VIEW'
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
    'EXCHANGE_MANAGE',
    'CLUB_EXCHANGE',
    '교류 운영',
    '모임을 대표해 교류를 작성하고 신청·제안·승인합니다.',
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
            permission_key = 'EXCHANGE_MANAGE'
    );
