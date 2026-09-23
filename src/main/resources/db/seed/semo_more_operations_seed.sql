-- Run after the three new-domain apply SQL files. Safe to rerun.
USE SEMO;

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
