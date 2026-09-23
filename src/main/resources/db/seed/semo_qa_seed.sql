-- Independent member Q&A; no activation or existing grant updates.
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
    'MEMBER_QA',
    '회원 Q&A',
    '회원끼리 질문과 답변을 나누고 해결 방법을 모읍니다.',
    'question_answer',
    'USER_AND_ADMIN',
    1,
    360,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'MEMBER_QA'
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
    'QA_VIEW',
    'MEMBER_QA',
    'Q&A 조회',
    '질문과 답변의 운영 현황을 조회합니다.',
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
            permission_key = 'QA_VIEW'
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
    'QA_MANAGE',
    'MEMBER_QA',
    'Q&A 운영',
    '부적절한 질문과 답변을 숨기거나 복원합니다.',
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
            permission_key = 'QA_MANAGE'
    );
