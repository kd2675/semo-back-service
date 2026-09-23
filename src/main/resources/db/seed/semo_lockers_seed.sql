-- Run after semo_lockers_apply.sql in the intended SEMO schema.
USE SEMO;

-- Optional feature. Preserve existing activations, grants and records.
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
    'LOCKER_ALLOCATION',
    '사물함 배정',
    '사물함의 대기 순서·사용 기간과 갱신·비움 확인을 관리합니다.',
    'door_sliding',
    'USER_AND_ADMIN',
    1,
    260,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'LOCKER_ALLOCATION'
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
    'LOCKER_VIEW',
    'LOCKER_ALLOCATION',
    '사물함 조회',
    '사물함 대기 순서와 배정·갱신·반환 이력을 조회합니다.',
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
            permission_key = 'LOCKER_VIEW'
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
    'LOCKER_MANAGE',
    'LOCKER_ALLOCATION',
    '사물함 배정 관리',
    '사물함과 대기열을 관리하고 배정 제안·갱신·비움 확인을 처리합니다.',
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
            permission_key = 'LOCKER_MANAGE'
    );
