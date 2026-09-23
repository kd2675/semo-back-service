-- New feature is initially OFF; existing grants and activation are unchanged.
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
    'ACTIVITY_ALBUM',
    '활동 앨범',
    '사진을 함께 모으고 대표 사진·공개 검토·삭제 요청을 관리합니다.',
    'photo_library',
    'USER_AND_ADMIN',
    1,
    310,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'ACTIVITY_ALBUM'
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
    'ALBUM_VIEW',
    'ACTIVITY_ALBUM',
    '앨범 운영 조회',
    '공개 검토와 삭제 요청 상태를 확인합니다.',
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
            permission_key = 'ALBUM_VIEW'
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
    'ALBUM_MANAGE',
    'ACTIVITY_ALBUM',
    '앨범 공개·검토',
    '앨범과 대표 사진·공개 검토·삭제 요청을 처리합니다.',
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
            permission_key = 'ALBUM_MANAGE'
    );
