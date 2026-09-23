-- SEMO global seed
-- Safe to run multiple times.
USE SEMO;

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
    'JOIN_REQUEST',
    '가입 신청',
    '가입 승인제 클럽에서 신청 대기열을 검토하고 승인 또는 반려합니다.',
    'group_add',
    'ADMIN_ONLY',
    1,
    10,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'JOIN_REQUEST'
    );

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
    'NOTICE',
    '게시판 공지',
    '대표 게시판에서 공지를 작성하고 공유 범위를 관리합니다.',
    'campaign',
    'USER_AND_ADMIN',
    1,
    20,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'NOTICE'
    );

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
    'ATTENDANCE',
    '일정 참석',
    '일정 기능과 함께 참가 응답과 실제 참석 현황을 관리합니다.',
    'fact_check',
    'USER_AND_ADMIN',
    1,
    45,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'ATTENDANCE'
    );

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
    'POLL',
    '투표',
    '대표 캘린더에서 투표를 작성하고 응답 결과를 관리합니다.',
    'poll',
    'USER_AND_ADMIN',
    1,
    40,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'POLL'
    );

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
    'SCHEDULE_MANAGE',
    '일정',
    '대표 캘린더에서 일정을 작성하고 참가 응답을 관리합니다.',
    'edit_calendar',
    'USER_AND_ADMIN',
    1,
    30,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'SCHEDULE_MANAGE'
    );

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
    'TOURNAMENT_RECORD',
    '대회 운영',
    '대회 등록, 승인과 참가자를 독립적으로 운영하며 재정 기능을 켜면 참가비 납부를 연결합니다.',
    'emoji_events',
    'USER_AND_ADMIN',
    1,
    50,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'TOURNAMENT_RECORD'
    );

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
    'BRACKET',
    '대진표 초안',
    '참가자를 직접 입력해 대진표를 만들고, 대회 기능을 켜면 승인 참가자를 불러옵니다.',
    'account_tree',
    'USER_AND_ADMIN',
    1,
    51,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'BRACKET'
    );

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
    'FINANCE',
    '회비·정산',
    '회비 수납, 멤버 요청, 승인 지출과 지출 원장을 분리해 관리합니다.',
    'payments',
    'USER_AND_ADMIN',
    1,
    60,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'FINANCE'
    );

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
    'ROLE_MANAGEMENT',
    '직책·권한',
    'OWNER와 ADMIN이 업무 직책을 만들고 일반 회원에게 필요한 기능 권한만 위임합니다.',
    'manage_accounts',
    'ADMIN_ONLY',
    1,
    100,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'ROLE_MANAGEMENT'
    );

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
    'MEMBER_DIRECTORY',
    '멤버·조직',
    '멤버가 공개한 프로필과 직책을 조회하며 최근 활동은 기본 비공개로 보호합니다.',
    'group_search',
    'USER_AND_ADMIN',
    1,
    80,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'MEMBER_DIRECTORY'
    );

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
    'FEEDBACK',
    '피드백',
    '비공개로 건의와 불편 신고를 접수하고 운영 답변을 확인합니다.',
    'forum',
    'USER_AND_ADMIN',
    1,
    90,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'FEEDBACK'
    );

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
    'TODO',
    '할 일',
    '담당자와 지원 가능 업무를 명확하게 관리하고 완료 상태를 추적합니다.',
    'assignment',
    'USER_AND_ADMIN',
    1,
    70,
    NOW(),
    NOW()
FROM
    dual
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'TODO'
    );

-- Keep existing installations aligned with the current product navigation contract.
UPDATE feature_catalog
SET
    display_name = '가입 신청',
    description = '가입 승인제 클럽에서 신청 대기열을 검토하고 승인 또는 반려합니다.',
    navigation_scope = 'ADMIN_ONLY',
    sort_order = 10,
    update_date = NOW()
WHERE
    feature_key = 'JOIN_REQUEST';

UPDATE feature_catalog
SET
    display_name = '게시판 공지',
    description = '대표 게시판에서 공지를 작성하고 공유 범위를 관리합니다.',
    sort_order = 20,
    update_date = NOW()
WHERE
    feature_key = 'NOTICE';

UPDATE feature_catalog
SET
    display_name = '일정',
    description = '대표 캘린더에서 일정을 작성하고 참가 응답을 관리합니다.',
    sort_order = 30,
    update_date = NOW()
WHERE
    feature_key = 'SCHEDULE_MANAGE';

UPDATE feature_catalog
SET
    display_name = '투표',
    description = '대표 캘린더에서 투표를 작성하고 응답 결과를 관리합니다.',
    sort_order = 40,
    update_date = NOW()
WHERE
    feature_key = 'POLL';

UPDATE feature_catalog
SET
    display_name = '일정 참석',
    description = '일정 기능과 함께 참가 응답과 실제 참석 현황을 관리합니다.',
    sort_order = 45,
    update_date = NOW()
WHERE
    feature_key = 'ATTENDANCE';

UPDATE feature_catalog
SET
    display_name = '대회 운영',
    description = '대회 등록, 승인과 참가자를 독립적으로 운영하며 재정 기능을 켜면 참가비 납부를 연결합니다.',
    sort_order = 50,
    update_date = NOW()
WHERE
    feature_key = 'TOURNAMENT_RECORD';

UPDATE feature_catalog
SET
    display_name = '대진표 초안',
    description = '참가자를 직접 입력해 대진표를 만들고, 대회 기능을 켜면 승인 참가자를 불러옵니다.',
    sort_order = 51,
    update_date = NOW()
WHERE
    feature_key = 'BRACKET';

UPDATE feature_catalog
SET
    display_name = '회비·정산',
    description = '회비 수납, 멤버 요청, 승인 지출과 지출 원장을 분리해 관리합니다.',
    sort_order = 60,
    update_date = NOW()
WHERE
    feature_key = 'FINANCE';

UPDATE feature_catalog
SET
    sort_order = 70,
    update_date = NOW()
WHERE
    feature_key = 'TODO';

UPDATE feature_catalog
SET
    display_name = '멤버·조직',
    description = '멤버가 공개한 프로필과 직책을 조회하며 최근 활동은 기본 비공개로 보호합니다.',
    sort_order = 80,
    update_date = NOW()
WHERE
    feature_key = 'MEMBER_DIRECTORY';

UPDATE feature_catalog
SET
    description = '비공개로 건의와 불편 신고를 접수하고 운영 답변을 확인합니다.',
    sort_order = 90,
    update_date = NOW()
WHERE
    feature_key = 'FEEDBACK';

UPDATE feature_catalog
SET
    display_name = '직책·권한',
    description = 'OWNER와 ADMIN이 업무 직책을 만들고 일반 회원에게 필요한 기능 권한만 위임합니다.',
    navigation_scope = 'ADMIN_ONLY',
    sort_order = 100,
    update_date = NOW()
WHERE
    feature_key = 'ROLE_MANAGEMENT';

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
    'NOTICE_CREATE',
    'NOTICE',
    '공지 작성',
    '공지 콘텐츠를 새로 작성합니다.',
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
            permission_key = 'NOTICE_CREATE'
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
    'NOTICE_UPDATE_SELF',
    'NOTICE',
    '공지 수정',
    '본인이 작성한 공지를 수정합니다.',
    'SELF',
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
            permission_key = 'NOTICE_UPDATE_SELF'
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
    'NOTICE_DELETE_SELF',
    'NOTICE',
    '공지 삭제',
    '본인이 작성한 공지를 삭제합니다.',
    'SELF',
    1,
    30,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'NOTICE_DELETE_SELF'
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
    'POLL_CREATE',
    'POLL',
    '투표 작성',
    '투표를 새로 생성합니다.',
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
            permission_key = 'POLL_CREATE'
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
    'POLL_UPDATE_SELF',
    'POLL',
    '투표 수정',
    '본인이 작성한 투표를 수정합니다.',
    'SELF',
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
            permission_key = 'POLL_UPDATE_SELF'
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
    'POLL_DELETE_SELF',
    'POLL',
    '투표 삭제',
    '본인이 작성한 투표를 삭제합니다.',
    'SELF',
    1,
    30,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'POLL_DELETE_SELF'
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
    'SCHEDULE_CREATE',
    'SCHEDULE_MANAGE',
    '일정 작성',
    '일정을 새로 생성합니다.',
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
            permission_key = 'SCHEDULE_CREATE'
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
    'SCHEDULE_UPDATE_SELF',
    'SCHEDULE_MANAGE',
    '일정 수정',
    '본인이 작성한 일정을 수정합니다.',
    'SELF',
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
            permission_key = 'SCHEDULE_UPDATE_SELF'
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
    'SCHEDULE_DELETE_SELF',
    'SCHEDULE_MANAGE',
    '일정 삭제',
    '본인이 작성한 일정을 삭제합니다.',
    'SELF',
    1,
    30,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'SCHEDULE_DELETE_SELF'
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
    'ATTENDANCE_MANAGE',
    'ATTENDANCE',
    '일정 출석 관리',
    '일정별 실제 출석 상태와 확인 메모를 관리합니다.',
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
            permission_key = 'ATTENDANCE_MANAGE'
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
    'TOURNAMENT_RECORD_CREATE',
    'TOURNAMENT_RECORD',
    '대회 작성',
    '대회를 새로 생성합니다.',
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
            permission_key = 'TOURNAMENT_RECORD_CREATE'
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
    'TOURNAMENT_RECORD_UPDATE_SELF',
    'TOURNAMENT_RECORD',
    '대회 수정',
    '본인이 작성한 대회를 수정합니다.',
    'SELF',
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
            permission_key = 'TOURNAMENT_RECORD_UPDATE_SELF'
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
    'TOURNAMENT_RECORD_PIN',
    'TOURNAMENT_RECORD',
    '대회 고정',
    '대회를 게시판 상단에 고정합니다.',
    'SELF',
    1,
    30,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'TOURNAMENT_RECORD_PIN'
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
    'TOURNAMENT_RECORD_REVIEW',
    'TOURNAMENT_RECORD',
    '대회 승인 검토',
    '작성된 대회를 승인 또는 거절합니다.',
    'CLUB',
    1,
    40,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'TOURNAMENT_RECORD_REVIEW'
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
    'TOURNAMENT_RECORD_DELETE_ANY',
    'TOURNAMENT_RECORD',
    '대회 삭제',
    '운영자 화면에서 대회를 삭제합니다.',
    'CLUB',
    1,
    50,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'TOURNAMENT_RECORD_DELETE_ANY'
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
    'BRACKET_CREATE',
    'BRACKET',
    '대진표 작성',
    '대진표 초안을 새로 생성합니다.',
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
            permission_key = 'BRACKET_CREATE'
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
    'BRACKET_UPDATE_SELF',
    'BRACKET',
    '대진표 수정',
    '본인이 작성한 대진표 초안을 수정합니다.',
    'SELF',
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
            permission_key = 'BRACKET_UPDATE_SELF'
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
    'BRACKET_REVIEW',
    'BRACKET',
    '대진표 승인',
    '제출된 대진표를 승인 또는 반려합니다.',
    'CLUB',
    1,
    30,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'BRACKET_REVIEW'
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
    'BRACKET_DELETE_ANY',
    'BRACKET',
    '대진표 삭제',
    '운영자 화면에서 대진표를 삭제합니다.',
    'CLUB',
    1,
    40,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'BRACKET_DELETE_ANY'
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
    'FINANCE_VIEW',
    'FINANCE',
    '재정 조회',
    '재정 운영 화면과 납부 현황을 조회합니다.',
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
            permission_key = 'FINANCE_VIEW'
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
    'FINANCE_ISSUE',
    'FINANCE',
    '레거시 재정 발행',
    '세분화된 재정 권한으로 이관된 비활성 호환 권한입니다.',
    'CLUB',
    0,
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
            permission_key = 'FINANCE_ISSUE'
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
    'FINANCE_MARK_PAID',
    'FINANCE',
    '레거시 납부 처리',
    'FINANCE_PAYMENT_UPDATE로 이관된 비활성 호환 권한입니다.',
    'CLUB',
    0,
    30,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'FINANCE_MARK_PAID'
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
    'FINANCE_MARK_WAIVED',
    'FINANCE',
    '레거시 면제 처리',
    'FINANCE_PAYMENT_UPDATE로 이관된 비활성 호환 권한입니다.',
    'CLUB',
    0,
    40,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'FINANCE_MARK_WAIVED'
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
    'FINANCE_BILLING_ISSUE',
    'FINANCE',
    '청구 발행',
    '회비와 분담금 청구를 생성하고 대상 멤버에게 발행합니다.',
    'CLUB',
    1,
    21,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'FINANCE_BILLING_ISSUE'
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
    'FINANCE_REQUEST_REVIEW',
    'FINANCE',
    '정산 요청 검토',
    '멤버가 제출한 선지출·환불·정산 요청을 승인하거나 반려합니다.',
    'CLUB',
    1,
    22,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'FINANCE_REQUEST_REVIEW'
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
    'FINANCE_EXPENSE_CREATE',
    'FINANCE',
    '지출 입력 및 정정',
    '지출을 입력하고 증빙과 정정·취소 이력을 관리합니다.',
    'CLUB',
    1,
    23,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'FINANCE_EXPENSE_CREATE'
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
    'FINANCE_PAYMENT_UPDATE',
    'FINANCE',
    '수납 상태 변경',
    '납부 상태와 결제 수단을 변경합니다.',
    'CLUB',
    1,
    31,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'FINANCE_PAYMENT_UPDATE'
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
    'FINANCE_EXPORT',
    'FINANCE',
    '재정 내보내기',
    '기간별 청구·수납·지출 내역을 CSV로 내보냅니다.',
    'CLUB',
    1,
    50,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'FINANCE_EXPORT'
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
    'FINANCE_PERIOD_CLOSE',
    'FINANCE',
    '예산 및 기간 마감',
    '예산을 관리하고 월·시즌 재정 기간을 마감합니다.',
    'CLUB',
    1,
    60,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'FINANCE_PERIOD_CLOSE'
    );

-- 기존 광범위 재정 권한을 세분 권한으로 보존 이관한 뒤 더 이상 신규 직책에 노출하지 않습니다.
INSERT INTO
    club_position_permission (club_position_id, permission_key, create_date, update_date)
SELECT
    legacy.club_position_id,
    replacement.permission_key,
    NOW(),
    NOW()
FROM
    club_position_permission legacy
    CROSS JOIN (
        SELECT
            'FINANCE_BILLING_ISSUE' AS permission_key
        UNION ALL
        SELECT
            'FINANCE_REQUEST_REVIEW'
        UNION ALL
        SELECT
            'FINANCE_EXPENSE_CREATE'
    ) replacement
WHERE
    legacy.permission_key = 'FINANCE_ISSUE'
    AND NOT EXISTS (
        SELECT
            1
        FROM
            club_position_permission current_permission
        WHERE
            current_permission.club_position_id = legacy.club_position_id
            AND current_permission.permission_key = replacement.permission_key
    );

INSERT INTO
    club_position_permission (club_position_id, permission_key, create_date, update_date)
SELECT DISTINCT
    legacy.club_position_id,
    'FINANCE_PAYMENT_UPDATE',
    NOW(),
    NOW()
FROM
    club_position_permission legacy
WHERE
    legacy.permission_key IN ('FINANCE_MARK_PAID', 'FINANCE_MARK_WAIVED')
    AND NOT EXISTS (
        SELECT
            1
        FROM
            club_position_permission current_permission
        WHERE
            current_permission.club_position_id = legacy.club_position_id
            AND current_permission.permission_key = 'FINANCE_PAYMENT_UPDATE'
    );

UPDATE feature_permission_catalog
SET
    active = 0,
    description = CASE permission_key
        WHEN 'FINANCE_ISSUE' THEN '세분화된 재정 권한으로 이관된 비활성 호환 권한입니다.'
        ELSE 'FINANCE_PAYMENT_UPDATE로 이관된 비활성 호환 권한입니다.'
    END,
    update_date = NOW()
WHERE
    permission_key IN ('FINANCE_ISSUE', 'FINANCE_MARK_PAID', 'FINANCE_MARK_WAIVED');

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
    'TODO_VIEW',
    'TODO',
    '할 일 조회',
    '할 일 운영 화면과 담당 현황을 조회합니다.',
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
            permission_key = 'TODO_VIEW'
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
    'TODO_CREATE',
    'TODO',
    '할 일 생성',
    '새 할 일을 등록하고 기본 정보를 수정합니다.',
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
            permission_key = 'TODO_CREATE'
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
    'TODO_ASSIGN',
    'TODO',
    '할 일 배정',
    '담당자를 지정하거나 지원 가능 업무로 전환합니다.',
    'CLUB',
    1,
    30,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'TODO_ASSIGN'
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
    'TODO_MANAGE_STATUS',
    'TODO',
    '할 일 상태 관리',
    '진행중, 완료, 취소 등 상태를 운영합니다.',
    'CLUB',
    1,
    40,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'TODO_MANAGE_STATUS'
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
    'TODO_DELETE_ANY',
    'TODO',
    '할 일 삭제',
    '등록된 할 일과 관련 신청 데이터를 삭제합니다.',
    'CLUB',
    1,
    50,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'TODO_DELETE_ANY'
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
    'ROLE_MANAGEMENT_VIEW',
    'ROLE_MANAGEMENT',
    '직책 조회',
    '거버넌스 권한은 OWNER와 ADMIN에게만 부여됩니다.',
    'CLUB',
    0,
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
            permission_key = 'ROLE_MANAGEMENT_VIEW'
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
    'ROLE_MANAGEMENT_CREATE',
    'ROLE_MANAGEMENT',
    '직책 생성',
    '거버넌스 권한은 OWNER와 ADMIN에게만 부여됩니다.',
    'CLUB',
    0,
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
            permission_key = 'ROLE_MANAGEMENT_CREATE'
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
    'ROLE_MANAGEMENT_UPDATE',
    'ROLE_MANAGEMENT',
    '직책 수정',
    '거버넌스 권한은 OWNER와 ADMIN에게만 부여됩니다.',
    'CLUB',
    0,
    30,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'ROLE_MANAGEMENT_UPDATE'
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
    'ROLE_MANAGEMENT_DELETE',
    'ROLE_MANAGEMENT',
    '직책 사용 종료',
    '거버넌스 권한은 OWNER와 ADMIN에게만 부여됩니다.',
    'CLUB',
    0,
    40,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'ROLE_MANAGEMENT_DELETE'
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
    'ROLE_MANAGEMENT_ASSIGN',
    'ROLE_MANAGEMENT',
    '직책 할당',
    '거버넌스 권한은 OWNER와 ADMIN에게만 부여됩니다.',
    'CLUB',
    0,
    50,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_permission_catalog
        WHERE
            permission_key = 'ROLE_MANAGEMENT_ASSIGN'
    );

-- 직책 구성 자체를 다시 직책으로 위임하면 사용자가 자신의 권한을 증폭시킬 수 있습니다.
-- 거버넌스는 클럽 접근 등급(OWNER/ADMIN)으로만 관리하고 기존 위임 데이터는 정리합니다.
DELETE FROM club_position_permission
WHERE
    permission_key IN (
        'ROLE_MANAGEMENT_VIEW',
        'ROLE_MANAGEMENT_CREATE',
        'ROLE_MANAGEMENT_UPDATE',
        'ROLE_MANAGEMENT_DELETE',
        'ROLE_MANAGEMENT_ASSIGN'
    );

UPDATE feature_permission_catalog
SET
    active = 0,
    description = '거버넌스 권한은 OWNER와 ADMIN에게만 부여됩니다.',
    update_date = NOW()
WHERE
    permission_key IN (
        'ROLE_MANAGEMENT_VIEW',
        'ROLE_MANAGEMENT_CREATE',
        'ROLE_MANAGEMENT_UPDATE',
        'ROLE_MANAGEMENT_DELETE',
        'ROLE_MANAGEMENT_ASSIGN'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'BOARD_NOTICE',
    'Board Notice',
    'Latest announcements from your board.',
    'forum',
    NULL,
    'USER_HOME',
    2,
    1,
    10,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'BOARD_NOTICE'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'BOARD_STRIP',
    'Board Strip',
    'Compact strip of the latest board notices.',
    'vertical_distribute',
    NULL,
    'USER_HOME',
    1,
    2,
    12,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'BOARD_STRIP'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'SCHEDULE_OVERVIEW',
    'Schedule Overview',
    'Upcoming schedules and next events.',
    'calendar_month',
    NULL,
    'USER_HOME',
    1,
    1,
    20,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'SCHEDULE_OVERVIEW'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'SCHEDULE_INSIGHT',
    'Schedule Insight',
    'Upcoming and pending schedule metrics.',
    'schedule',
    NULL,
    'USER_HOME',
    1,
    1,
    22,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'SCHEDULE_INSIGHT'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'POLL_STATUS',
    'Poll Status',
    'Latest ongoing poll for your club.',
    'poll',
    'POLL',
    'USER_HOME',
    1,
    1,
    25,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'POLL_STATUS'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'POLL_PULSE',
    'Poll Pulse',
    'Waiting, ongoing, and closed poll counts.',
    'stacked_bar_chart',
    'POLL',
    'USER_HOME',
    1,
    1,
    27,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'POLL_PULSE'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'PROFILE_SUMMARY',
    'My Profile',
    'Quick access to your club profile.',
    'person',
    NULL,
    'USER_HOME',
    1,
    1,
    30,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'PROFILE_SUMMARY'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'TOURNAMENT_RECORD_LATEST',
    'Tournament Center',
    'Featured tournament and my closest tournament.',
    'emoji_events',
    'TOURNAMENT_RECORD',
    'USER_HOME',
    2,
    1,
    35,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'TOURNAMENT_RECORD_LATEST'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'TOURNAMENT_RECORD_MINE',
    'My Tournaments',
    'My tournament pipeline and participation counts.',
    'sports_score',
    'TOURNAMENT_RECORD',
    'USER_HOME',
    1,
    1,
    36,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'TOURNAMENT_RECORD_MINE'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'BRACKET_LATEST',
    'Bracket Board',
    'Approved brackets and my latest draft.',
    'account_tree',
    'BRACKET',
    'USER_HOME',
    1,
    1,
    37,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'BRACKET_LATEST'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'ATTENDANCE_STATUS',
    '다음 일정 출석',
    '다가오는 일정의 참석 응답과 실제 출석 상태를 확인합니다.',
    'fact_check',
    'ATTENDANCE',
    'USER_HOME',
    1,
    1,
    40,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'ATTENDANCE_STATUS'
    );

UPDATE dashboard_widget_catalog
SET
    active = 0,
    update_date = NOW()
WHERE
    widget_key = 'ATTENDANCE_STATUS';

UPDATE dashboard_widget_catalog
SET
    display_name = 'Bracket Draft',
    description = 'Approved bracket drafts and my latest pending draft.',
    update_date = NOW()
WHERE
    widget_key = 'BRACKET_LATEST';

UPDATE feature_permission_catalog
SET
    display_name = '할 일 보관',
    description = '업무와 신청 이력을 보존한 채 운영 목록에서 보관합니다.',
    update_date = NOW()
WHERE
    permission_key = 'TODO_DELETE_ANY';

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'ATTENDANCE_RECENT',
    '최근 일정 출석',
    '최근 일정별 참석 예정 인원과 실제 출석률을 확인합니다.',
    'event_note',
    'ATTENDANCE',
    'USER_HOME',
    1,
    1,
    41,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'ATTENDANCE_RECENT'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'FINANCE_STATUS',
    'Finance Status',
    'My pending finance items and latest payment status.',
    'payments',
    'FINANCE',
    'USER_HOME',
    1,
    1,
    42,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'FINANCE_STATUS'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'FINANCE_LEDGER',
    'Finance Ledger',
    'Pending and completed finance summary.',
    'account_balance_wallet',
    'FINANCE',
    'USER_HOME',
    1,
    1,
    44,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'FINANCE_LEDGER'
    );

-- ------------------------------------------------------------
-- Optional example: enable attendance for specific clubs.
-- Uncomment and adjust club ids only when you intentionally want
-- to turn the feature on outside the admin UI.
-- ------------------------------------------------------------
-- INSERT INTO feature_activation (
--     club_id,
--     feature_key,
--     enabled,
--     enabled_by_club_profile_id,
--     enabled_at,
--     create_date,
--     update_date
-- )
-- SELECT
--     c.club_id,
--     'ATTENDANCE',
--     1,
--     cp.club_profile_id,
--     NOW(),
--     NOW(),
--     NOW()
-- FROM club c
-- JOIN club_member cm
--   ON cm.club_id = c.club_id
--  AND cm.role_code = 'OWNER'
--  AND cm.membership_status = 'ACTIVE'
-- JOIN club_profile cp
--   ON cp.club_member_id = cm.club_member_id
-- WHERE c.club_id IN (1)
--   AND NOT EXISTS (
--       SELECT 1
--       FROM feature_activation fa
--       WHERE fa.club_id = c.club_id
--         AND fa.feature_key = 'ATTENDANCE'
--   );
-- ------------------------------------------------------------
-- Operating term and handover center
-- ------------------------------------------------------------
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
    'HANDOVER',
    '인수인계 센터',
    '직책·권한과 함께 운영 임기, 집행부 구성과 다음 담당자 메모를 관리합니다.',
    'move_up',
    'USER_AND_ADMIN',
    1,
    110,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'HANDOVER'
    );

UPDATE feature_catalog
SET
    display_name = '인수인계 센터',
    description = '직책·권한과 함께 운영 임기, 집행부 구성과 다음 담당자 메모를 관리합니다.',
    icon_name = 'move_up',
    navigation_scope = 'USER_AND_ADMIN',
    active = 1,
    sort_order = 110,
    update_date = NOW()
WHERE
    feature_key = 'HANDOVER';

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
    'HANDOVER_VIEW',
    'HANDOVER',
    '인수인계 조회',
    '운영 임기, 집행부, 업무 큐와 인수인계 메모를 조회합니다.',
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
            permission_key = 'HANDOVER_VIEW'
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
    'HANDOVER_MANAGE',
    'HANDOVER',
    '인수인계 관리',
    '운영 임기와 집행부 구성을 관리하고 인수인계 메모를 작성합니다.',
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
            permission_key = 'HANDOVER_MANAGE'
    );

-- ------------------------------------------------------------
-- Meeting minutes and decision log
-- ------------------------------------------------------------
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
    'DECISION_LOG',
    '회의록·결정',
    '회의 배경과 결정 이유, 참여자, 관련 운영 항목과 후속 업무를 기록합니다.',
    'gavel',
    'USER_AND_ADMIN',
    1,
    90,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'DECISION_LOG'
    );

UPDATE feature_catalog
SET
    display_name = '회의록·결정',
    description = '회의 배경과 결정 이유, 참여자, 관련 운영 항목과 후속 업무를 기록합니다.',
    icon_name = 'gavel',
    navigation_scope = 'USER_AND_ADMIN',
    active = 1,
    sort_order = 90,
    update_date = NOW()
WHERE
    feature_key = 'DECISION_LOG';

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
    'DECISION_VIEW',
    'DECISION_LOG',
    '운영 결정 조회',
    '운영진 공개 회의록, 결정 초안과 검토 일정을 조회합니다.',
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
            permission_key = 'DECISION_VIEW'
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
    'DECISION_MANAGE',
    'DECISION_LOG',
    '운영 결정 관리',
    '회의록과 결정 초안을 작성하고 확정, 대체, 보관합니다.',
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
            permission_key = 'DECISION_MANAGE'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'DECISION_LATEST',
    '최근 운영 결정',
    '최근 확정된 회의록과 운영 결정을 확인합니다.',
    'gavel',
    'DECISION_LOG',
    'USER_HOME',
    1,
    1,
    48,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'DECISION_LATEST'
    );

-- More operational features (2026-09-08). Existing activations and position grants are unchanged.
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
    'EQUIPMENT_RENTAL',
    '공용물품 대여',
    '공용 물품을 신청하고 인도·반납과 연체를 관리합니다.',
    'inventory_2',
    'USER_AND_ADMIN',
    1,
    130,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'EQUIPMENT_RENTAL'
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
    'EQUIPMENT_VIEW',
    'EQUIPMENT_RENTAL',
    '공용물품 대여 운영 조회',
    '공용물품 대여 운영 목록과 처리 현황을 조회합니다.',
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
            permission_key = 'EQUIPMENT_VIEW'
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
    'EQUIPMENT_MANAGE',
    'EQUIPMENT_RENTAL',
    '공용물품 대여 운영 관리',
    '공용물품 대여 등록과 검토, 상태 변경을 처리합니다.',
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
            permission_key = 'EQUIPMENT_MANAGE'
    );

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
    'SPACE_RESERVATION',
    '공간 예약',
    '코트·연습실 등 공간의 사용 시간을 신청하고 중복 없이 예약합니다.',
    'meeting_room',
    'USER_AND_ADMIN',
    1,
    140,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'SPACE_RESERVATION'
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
    'RESERVATION_VIEW',
    'SPACE_RESERVATION',
    '공간 예약 운영 조회',
    '공간 예약 운영 목록과 처리 현황을 조회합니다.',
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
            permission_key = 'RESERVATION_VIEW'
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
    'RESERVATION_MANAGE',
    'SPACE_RESERVATION',
    '공간 예약 운영 관리',
    '공간 예약 등록과 검토, 상태 변경을 처리합니다.',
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
            permission_key = 'RESERVATION_MANAGE'
    );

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
    'DOCUMENT_LIBRARY',
    '문서 자료실',
    '회칙·양식·매뉴얼의 게시본과 변경 버전을 보관합니다.',
    'library_books',
    'USER_AND_ADMIN',
    1,
    150,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'DOCUMENT_LIBRARY'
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
    'DOCUMENT_VIEW',
    'DOCUMENT_LIBRARY',
    '문서 자료실 운영 조회',
    '문서 자료실 운영 목록과 처리 현황을 조회합니다.',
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
            permission_key = 'DOCUMENT_VIEW'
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
    'DOCUMENT_MANAGE',
    'DOCUMENT_LIBRARY',
    '문서 자료실 운영 관리',
    '문서 자료실 등록과 검토, 상태 변경을 처리합니다.',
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
            permission_key = 'DOCUMENT_MANAGE'
    );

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
    'GROUP_BUY',
    '공동구매',
    '옵션별 수량을 모집하고 신청 마감과 배부를 관리합니다.',
    'shopping_bag',
    'USER_AND_ADMIN',
    1,
    160,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'GROUP_BUY'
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
    'GROUP_BUY_VIEW',
    'GROUP_BUY',
    '공동구매 운영 조회',
    '공동구매 운영 목록과 처리 현황을 조회합니다.',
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
            permission_key = 'GROUP_BUY_VIEW'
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
    'GROUP_BUY_MANAGE',
    'GROUP_BUY',
    '공동구매 운영 관리',
    '공동구매 등록과 검토, 상태 변경을 처리합니다.',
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
            permission_key = 'GROUP_BUY_MANAGE'
    );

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
    'LOST_FOUND',
    '분실물 찾기',
    '습득물과 비공개 소유 확인 신청, 반환 결과를 기록합니다.',
    'travel_explore',
    'USER_AND_ADMIN',
    1,
    170,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'LOST_FOUND'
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
    'LOST_FOUND_VIEW',
    'LOST_FOUND',
    '분실물 찾기 운영 조회',
    '분실물 찾기 운영 목록과 처리 현황을 조회합니다.',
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
            permission_key = 'LOST_FOUND_VIEW'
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
    'LOST_FOUND_MANAGE',
    'LOST_FOUND',
    '분실물 찾기 운영 관리',
    '분실물 찾기 등록과 검토, 상태 변경을 처리합니다.',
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
            permission_key = 'LOST_FOUND_MANAGE'
    );

-- Opt-in personal progress widgets. The document library stays in More favorites.
INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'EQUIPMENT_STATUS',
    '내 대여 현황',
    '대여 신청과 반납할 물품, 연체 상태를 확인합니다.',
    'inventory_2',
    'EQUIPMENT_RENTAL',
    'USER_HOME',
    1,
    1,
    130,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'EQUIPMENT_STATUS'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'RESERVATION_STATUS',
    '내 공간 예약',
    '내 예약 신청과 사용 예정·완료 대기 상태를 확인합니다.',
    'meeting_room',
    'SPACE_RESERVATION',
    'USER_HOME',
    1,
    1,
    140,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'RESERVATION_STATUS'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'GROUP_BUY_STATUS',
    '내 공동구매',
    '신청한 공동구매와 수령할 주문 상태를 확인합니다.',
    'shopping_bag',
    'GROUP_BUY',
    'USER_HOME',
    1,
    1,
    150,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'GROUP_BUY_STATUS'
    );

INSERT INTO
    dashboard_widget_catalog (
        widget_key,
        display_name,
        description,
        icon_name,
        required_feature_key,
        default_visibility_scope,
        default_column_span,
        default_row_span,
        default_sort_order,
        active,
        create_date,
        update_date
    )
SELECT
    'LOST_FOUND_STATUS',
    '내 분실물 신청',
    '소유 확인 신청과 반환 대기 상태를 확인합니다.',
    'travel_explore',
    'LOST_FOUND',
    'USER_HOME',
    1,
    1,
    160,
    1,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            dashboard_widget_catalog
        WHERE
            widget_key = 'LOST_FOUND_STATUS'
    );

-- Consumable stock feature. Existing club activation and delegated grants are unchanged.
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
    'CONSUMABLE_STOCK',
    '소모품 재고',
    '소모품의 입고·실사·지급과 부족 재고를 관리합니다.',
    'inventory',
    'USER_AND_ADMIN',
    1,
    180,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'CONSUMABLE_STOCK'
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
    'CONSUMABLE_VIEW',
    'CONSUMABLE_STOCK',
    '소모품 재고 운영 조회',
    '소모품과 지급 신청·입출고 원장을 조회합니다.',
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
            permission_key = 'CONSUMABLE_VIEW'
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
    'CONSUMABLE_MANAGE',
    'CONSUMABLE_STOCK',
    '소모품 재고 운영 관리',
    '소모품을 등록하고 입고·실사·지급을 처리합니다.',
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
            permission_key = 'CONSUMABLE_MANAGE'
    );

-- Facility inspection and repair. Existing activation and delegated grants are unchanged.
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
    'FACILITY_MAINTENANCE',
    '시설 점검·수리',
    '시설의 점검 기한·고장 조치·복구 확인을 관리합니다.',
    'construction',
    'USER_AND_ADMIN',
    1,
    190,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'FACILITY_MAINTENANCE'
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
    'MAINTENANCE_VIEW',
    'FACILITY_MAINTENANCE',
    '시설 점검 운영 조회',
    '시설 점검과 고장·조치·확인 이력을 조회합니다.',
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
            permission_key = 'MAINTENANCE_VIEW'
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
    'MAINTENANCE_MANAGE',
    'FACILITY_MAINTENANCE',
    '시설 점검 운영 관리',
    '시설 점검·담당 배정·복구 확인과 재작업을 관리합니다.',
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
            permission_key = 'MAINTENANCE_MANAGE'
    );

-- Run after semo_duties_apply.sql in the intended SEMO schema.
USE SEMO;

-- Shift duty is optional. Preserve all existing activation and delegated grants.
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
    'SHIFT_DUTY',
    '교대·당번',
    '교대 공석과 대체 동의·배정 승인·마감을 관리합니다.',
    'calendar_clock',
    'USER_AND_ADMIN',
    1,
    200,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'SHIFT_DUTY'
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
    'DUTY_VIEW',
    'SHIFT_DUTY',
    '교대·당번 조회',
    '교대별 배정과 신청·대체 동의·처리 이력을 조회합니다.',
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
            permission_key = 'DUTY_VIEW'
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
    'DUTY_MANAGE',
    'SHIFT_DUTY',
    '교대·당번 관리',
    '교대 공석 신청·대체 배정을 승인하고 운영을 마감합니다.',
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
            permission_key = 'DUTY_MANAGE'
    );

-- Run after semo_carpool_apply.sql in the intended SEMO schema.
USE SEMO;

-- Carpool is optional. Preserve all existing activation and delegated grants.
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
    'CARPOOL',
    '카풀',
    '이동별 좌석과 운전자 승인·승차 취소를 관리합니다.',
    'directions_car',
    'USER_AND_ADMIN',
    1,
    210,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'CARPOOL'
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
    'CARPOOL_VIEW',
    'CARPOOL',
    '카풀 조회',
    '이동별 좌석과 승차 신청·처리 이력을 조회합니다. 상세 집결 정보는 승인 당사자에게만 공개됩니다.',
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
            permission_key = 'CARPOOL_VIEW'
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
    'CARPOOL_MANAGE',
    'CARPOOL',
    '카풀 관리',
    '승차 신청을 반려하거나 이동을 취소합니다. 승차 승인은 해당 운전자가 직접 처리합니다.',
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
            permission_key = 'CARPOOL_MANAGE'
    );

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

-- Run after semo_benefits_apply.sql in the intended SEMO schema.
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
    'MEMBERSHIP_BENEFIT',
    '회원 혜택',
    '기간·회원별 한도에 따른 혜택 발급·사용·정정을 관리합니다.',
    'redeem',
    'USER_AND_ADMIN',
    1,
    230,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'MEMBERSHIP_BENEFIT'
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
    'BENEFIT_VIEW',
    'MEMBERSHIP_BENEFIT',
    '회원 혜택 조회',
    '혜택별 발급·사용과 정정 이력을 조회합니다.',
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
            permission_key = 'BENEFIT_VIEW'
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
    'BENEFIT_MANAGE',
    'MEMBERSHIP_BENEFIT',
    '회원 혜택 관리',
    '혜택 조건과 사용 확인·정정·취소·만료를 관리합니다.',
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
            permission_key = 'BENEFIT_MANAGE'
    );

-- Run after semo_sponsorships_apply.sql in the intended SEMO schema.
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
    'SPONSORSHIP',
    '후원·협력',
    '협력 기간·배타 조건과 양쪽 제공 항목의 증빙·이행을 관리합니다.',
    'handshake',
    'USER_AND_ADMIN',
    1,
    240,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'SPONSORSHIP'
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
    'SPONSORSHIP_VIEW',
    'SPONSORSHIP',
    '후원·협력 조회',
    '협력 조건과 제공 항목·증빙·이행 이력을 조회합니다.',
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
            permission_key = 'SPONSORSHIP_VIEW'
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
    'SPONSORSHIP_MANAGE',
    'SPONSORSHIP',
    '후원·협력 관리',
    '협력 기간·배타 조건·담당 배정·증빙 검토·종료·갱신을 관리합니다.',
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
            permission_key = 'SPONSORSHIP_MANAGE'
    );

-- Run after semo_volunteer_hours_apply.sql in the intended SEMO schema.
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
    'VOLUNTEER_HOURS',
    '봉사시간 확인',
    '활동 시간과 증빙을 신청하고 인정·보완·정정 이력을 관리합니다.',
    'volunteer_activism',
    'USER_AND_ADMIN',
    1,
    250,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'VOLUNTEER_HOURS'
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
    'VOLUNTEER_VIEW',
    'VOLUNTEER_HOURS',
    '봉사시간 조회',
    '모임의 활동 시간 신청·증빙·인정과 정정 이력을 조회합니다.',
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
            permission_key = 'VOLUNTEER_VIEW'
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
    'VOLUNTEER_MANAGE',
    'VOLUNTEER_HOURS',
    '봉사시간 확인',
    '다른 회원의 시간 신청을 확인·보완 요청하고 잘못된 인정을 취소합니다.',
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
            permission_key = 'VOLUNTEER_MANAGE'
    );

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

-- Run after semo_qualifications_apply.sql in the intended SEMO schema.
USE SEMO;

-- Optional feature. Preserve existing activations, grants and recognition history.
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
    'ACTIVITY_QUALIFICATION',
    '활동 자격·수료',
    '모임 내 인정 기준과 증빙 심사·유효기간·갱신 이력을 관리합니다.',
    'workspace_premium',
    'USER_AND_ADMIN',
    1,
    270,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'ACTIVITY_QUALIFICATION'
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
    'QUALIFICATION_VIEW',
    'ACTIVITY_QUALIFICATION',
    '활동 자격 조회',
    '활동 자격 신청과 인정·갱신·취소 이력을 조회합니다.',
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
            permission_key = 'QUALIFICATION_VIEW'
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
    'QUALIFICATION_MANAGE',
    'ACTIVITY_QUALIFICATION',
    '활동 자격 심사',
    '모임의 인정 기준을 관리하고 다른 회원의 신청 심사·갱신·인정 취소를 처리합니다.',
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
            permission_key = 'QUALIFICATION_MANAGE'
    );

-- Position activity and work are part of the member's ongoing role.
UPDATE feature_catalog
SET
    navigation_scope = 'USER_AND_ADMIN'
WHERE
    feature_key = 'ROLE_MANAGEMENT';

UPDATE feature_catalog
SET
    navigation_scope = 'ADMIN_ONLY'
WHERE
    feature_key = 'HANDOVER';

-- Run after semo_rules_apply.sql. Initial OFF; preserve existing activations and grants.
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
    'CLUB_RULES',
    '모임 회칙',
    '회원 자격·회비·임원·운영 수칙의 시행본과 개정 이력·회원 확인을 관리합니다.',
    'gavel',
    'USER_AND_ADMIN',
    1,
    280,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'CLUB_RULES'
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
    'RULE_VIEW',
    'CLUB_RULES',
    '회칙 운영 조회',
    '회칙 초안과 발행 이력·회원 확인 현황을 조회합니다.',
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
            permission_key = 'RULE_VIEW'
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
    'RULE_MANAGE',
    'CLUB_RULES',
    '회칙 운영 관리',
    '회칙을 제정·개정하고 시행 예고를 취소하거나 적용을 종료합니다.',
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
            permission_key = 'RULE_MANAGE'
    );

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

-- Optional marketplace starts OFF. No existing activation or position grant is changed.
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
    'MEMBER_MARKET',
    '회원 나눔·중고 장터',
    '회원 개인 물품의 나눔·거래 신청과 예약·전달을 관리합니다.',
    'storefront',
    'USER_AND_ADMIN',
    1,
    340,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'MEMBER_MARKET'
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
    'MARKET_VIEW',
    'MEMBER_MARKET',
    '장터 운영 조회',
    '신고와 거래 처리 기록을 조회합니다.',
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
            permission_key = 'MARKET_VIEW'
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
    'MARKET_MANAGE',
    'MEMBER_MARKET',
    '장터 운영',
    '게시 기준과 신고·공개 제한을 관리합니다.',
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
            permission_key = 'MARKET_MANAGE'
    );

-- Surveys are initially OFF. Existing club activations and grants are not modified.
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
    'SURVEY',
    '설문조사',
    '여러 질문으로 의견과 만족도를 수집합니다.',
    'assignment',
    'USER_AND_ADMIN',
    1,
    350,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'SURVEY'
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
    'SURVEY_VIEW',
    'SURVEY',
    '설문 조회',
    '설문 초안과 응답 결과를 조회합니다.',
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
            permission_key = 'SURVEY_VIEW'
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
    'SURVEY_MANAGE',
    'SURVEY',
    '설문 운영',
    '설문 작성·배포·마감을 처리합니다.',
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
            permission_key = 'SURVEY_MANAGE'
    );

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

-- Free raffle catalog only; existing activations and grants are preserved.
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
    'FREE_RAFFLE',
    '무료 추첨',
    '응모한 회원을 대상으로 경품을 추첨하고 이력을 확인합니다.',
    'redeem',
    'USER_AND_ADMIN',
    1,
    370,
    NOW(),
    NOW()
WHERE
    NOT EXISTS (
        SELECT
            1
        FROM
            feature_catalog
        WHERE
            feature_key = 'FREE_RAFFLE'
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
    'RAFFLE_VIEW',
    'FREE_RAFFLE',
    '추첨 조회',
    '응모 및 추첨 운영 현황을 조회합니다.',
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
            permission_key = 'RAFFLE_VIEW'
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
    'RAFFLE_MANAGE',
    'FREE_RAFFLE',
    '추첨 운영',
    '무료 응모 모집과 추첨 및 재추첨을 운영합니다.',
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
            permission_key = 'RAFFLE_MANAGE'
    );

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
