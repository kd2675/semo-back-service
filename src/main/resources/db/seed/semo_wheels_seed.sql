-- Random wheel catalog only. Default OFF; preserves existing activations and grants.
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
    'RANDOM_WHEEL',
    '돌림판',
    '장소나 메뉴 등 직접 입력한 후보 중 하나를 무작위로 고릅니다.',
    'casino',
    'USER_AND_ADMIN',
    1,
    380,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'RANDOM_WHEEL'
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
    'WHEEL_VIEW',
    'RANDOM_WHEEL',
    '돌림판 조회',
    '모임 돌림판과 선택 결과를 조회합니다.',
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
            permission_key = 'WHEEL_VIEW'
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
    'WHEEL_MANAGE',
    'RANDOM_WHEEL',
    '돌림판 관리',
    '모임 돌림판 후보를 수정하고 보관하거나 복원합니다.',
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
            permission_key = 'WHEEL_MANAGE'
    );
