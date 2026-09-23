-- Catalog only: default OFF, no existing activation or delegated grant changes.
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
    'HELP_REQUEST',
    '일회성 도움 요청',
    '필요한 도움을 요청하고 회원 지원자를 선택해 완료를 확인합니다.',
    'volunteer_activism',
    'USER_AND_ADMIN',
    1,
    390,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'HELP_REQUEST'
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
    'HELP_VIEW',
    'HELP_REQUEST',
    '도움 요청 조회',
    '요청과 지원 및 처리 이력을 조회합니다.',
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
            permission_key = 'HELP_VIEW'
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
    'HELP_MANAGE',
    'HELP_REQUEST',
    '도움 요청 운영',
    '사유를 남겨 진행 중인 도움 요청을 운영 취소합니다.',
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
            permission_key = 'HELP_MANAGE'
    );
