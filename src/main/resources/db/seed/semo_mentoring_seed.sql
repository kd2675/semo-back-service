-- Run after semo_mentoring_apply.sql in the intended SEMO schema.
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
    'MENTORING',
    '멘토링',
    '참여 등록과 양쪽 동의를 거친 매칭·관계 종료를 관리합니다.',
    'diversity_3',
    'USER_AND_ADMIN',
    1,
    220,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'MENTORING'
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
    'MENTORING_VIEW',
    'MENTORING',
    '멘토링 조회',
    '참여 등록과 매칭·수락·종료 이력을 조회합니다.',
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
            permission_key = 'MENTORING_VIEW'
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
    'MENTORING_MANAGE',
    'MENTORING',
    '멘토링 관리',
    '프로그램과 매칭 제안·기한 만료·관계 종료를 관리합니다. 수락은 각 당사자가 직접 합니다.',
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
            permission_key = 'MENTORING_MANAGE'
    );
