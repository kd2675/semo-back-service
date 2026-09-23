-- Run after semo_courses_apply.sql. Existing club activation and grants remain unchanged.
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
    'TRAINING_COURSE',
    '강의·레슨 안내',
    '강의·레슨 소개와 강사 정보·연락처·선택적인 비용 안내를 제공합니다.',
    'school',
    'USER_AND_ADMIN',
    1,
    290,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'TRAINING_COURSE'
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
    'COURSE_VIEW',
    'TRAINING_COURSE',
    '소개 관리 조회',
    '강의·레슨 소개와 공개 상태를 조회합니다.',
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
            permission_key = 'COURSE_VIEW'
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
    'COURSE_MANAGE',
    'TRAINING_COURSE',
    '소개 편집·공개',
    '강사 배정과 소개 편집·공개·숨김을 관리합니다.',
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
            permission_key = 'COURSE_MANAGE'
    );

-- 시간표 제거 후 이미 등록된 기능/권한 안내도 현재 계약에 맞춘다.
UPDATE feature_catalog
SET
    display_name = '강의·레슨 안내',
    description = '강의·레슨 소개와 강사 정보·연락처·선택적인 비용 안내를 제공합니다.'
WHERE
    feature_key = 'TRAINING_COURSE';

UPDATE feature_permission_catalog
SET
    description = '강의·레슨 소개와 공개 상태를 조회합니다.'
WHERE
    permission_key = 'COURSE_VIEW'
    AND feature_key = 'TRAINING_COURSE';

UPDATE feature_permission_catalog
SET
    display_name = '소개 관리 조회'
WHERE
    permission_key = 'COURSE_VIEW'
    AND feature_key = 'TRAINING_COURSE';

UPDATE feature_permission_catalog
SET
    display_name = '소개 편집·공개',
    description = '강사 배정과 소개 편집·공개·숨김을 관리합니다.'
WHERE
    permission_key = 'COURSE_MANAGE'
    AND feature_key = 'TRAINING_COURSE';

UPDATE feature_permission_catalog
SET
    active = 0
WHERE
    permission_key = 'COURSE_PAYMENT_MANAGE'
    AND feature_key = 'TRAINING_COURSE';
