-- Guest visits start disabled and never grant membership automatically.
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
    'GUEST_VISIT',
    '게스트 참여',
    '앱 사용자·미사용자의 게스트 신청을 검토하고 승인합니다.',
    'person_add',
    'USER_AND_ADMIN',
    1,
    320,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'GUEST_VISIT'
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
    'GUEST_VIEW',
    'GUEST_VISIT',
    '체험 신청 조회',
    '게스트 신청과 승인 결과를 조회합니다.',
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
            permission_key = 'GUEST_VIEW'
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
    'GUEST_MANAGE',
    'GUEST_VISIT',
    '체험 운영',
    '게스트 신청 승인·거절과 신청 정책을 관리합니다.',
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
            permission_key = 'GUEST_MANAGE'
    );
