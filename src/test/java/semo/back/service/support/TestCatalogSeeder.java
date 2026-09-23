package semo.back.service.support;

import semo.back.service.database.pub.entity.DashboardWidgetCatalog;
import semo.back.service.database.pub.entity.FeatureCatalog;
import semo.back.service.database.pub.repository.DashboardWidgetCatalogRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;

import java.util.List;

public final class TestCatalogSeeder {
    private TestCatalogSeeder() {}

    /** Policy catalog for disposable role-management browser/HTTP journeys, including starter features. */
    public static void seedPositionPermissions(
            semo.back.service.database.pub.repository.FeaturePermissionCatalogRepository
                    repository) {
        List<String> permissions =
                List.of(
                        "NOTICE_CREATE|NOTICE|공지 작성|CLUB",
                        "NOTICE_UPDATE_SELF|NOTICE|본인 공지 수정|SELF",
                        "NOTICE_DELETE_SELF|NOTICE|본인 공지 삭제|SELF",
                        "FINANCE_VIEW|FINANCE|재정 조회|CLUB",
                        "FINANCE_BILLING_ISSUE|FINANCE|회비 청구|CLUB",
                        "FINANCE_EXPENSE_CREATE|FINANCE|지출 입력|CLUB",
                        "FINANCE_REQUEST_REVIEW|FINANCE|정산 승인|CLUB",
                        "FINANCE_PAYMENT_UPDATE|FINANCE|수납 상태 변경|CLUB",
                        "FINANCE_EXPORT|FINANCE|재정 내보내기|CLUB",
                        "FINANCE_PERIOD_CLOSE|FINANCE|기간 마감|CLUB",
                        "POLL_CREATE|POLL|투표 작성|CLUB",
                        "POLL_UPDATE_SELF|POLL|본인 투표 수정|SELF",
                        "POLL_DELETE_SELF|POLL|본인 투표 삭제|SELF",
                        "SCHEDULE_CREATE|SCHEDULE_MANAGE|일정 작성|CLUB",
                        "SCHEDULE_UPDATE_SELF|SCHEDULE_MANAGE|본인 일정 수정|SELF",
                        "SCHEDULE_DELETE_SELF|SCHEDULE_MANAGE|본인 일정 삭제|SELF",
                        "ATTENDANCE_MANAGE|ATTENDANCE|참석 관리|CLUB",
                        "TOURNAMENT_RECORD_CREATE|TOURNAMENT_RECORD|대회 작성|CLUB",
                        "TOURNAMENT_RECORD_UPDATE_SELF|TOURNAMENT_RECORD|본인 대회 수정|SELF",
                        "TOURNAMENT_RECORD_PIN|TOURNAMENT_RECORD|대회 고정|CLUB",
                        "TOURNAMENT_RECORD_REVIEW|TOURNAMENT_RECORD|대회 승인|CLUB",
                        "TOURNAMENT_RECORD_DELETE_ANY|TOURNAMENT_RECORD|대회 삭제|CLUB",
                        "BRACKET_CREATE|BRACKET|대진표 작성|CLUB",
                        "BRACKET_UPDATE_SELF|BRACKET|본인 대진표 수정|SELF",
                        "BRACKET_REVIEW|BRACKET|대진표 승인|CLUB",
                        "BRACKET_DELETE_ANY|BRACKET|대진표 삭제|CLUB",
                        "TODO_VIEW|TODO|할 일 조회|CLUB",
                        "TODO_CREATE|TODO|할 일 작성|CLUB",
                        "TODO_ASSIGN|TODO|할 일 배정|CLUB",
                        "TODO_MANAGE_STATUS|TODO|할 일 상태 관리|CLUB",
                        "TODO_DELETE_ANY|TODO|할 일 삭제|CLUB",
                        "HANDOVER_VIEW|HANDOVER|인수인계 조회|CLUB",
                        "HANDOVER_MANAGE|HANDOVER|인수인계 관리|CLUB",
                        "DECISION_VIEW|DECISION_LOG|결정 기록 조회|CLUB",
                        "DECISION_MANAGE|DECISION_LOG|결정 기록 관리|CLUB",
                        "DUTY_VIEW|SHIFT_DUTY|교대·당번 조회|CLUB",
                        "DUTY_MANAGE|SHIFT_DUTY|교대·당번 관리|CLUB",
                        "CARPOOL_VIEW|CARPOOL|카풀 조회|CLUB",
                        "CARPOOL_MANAGE|CARPOOL|카풀 관리|CLUB",
                        "MENTORING_VIEW|MENTORING|멘토링 조회|CLUB",
                        "MENTORING_MANAGE|MENTORING|멘토링 관리|CLUB",
                        "BENEFIT_VIEW|MEMBERSHIP_BENEFIT|회원 혜택 조회|CLUB",
                        "BENEFIT_MANAGE|MEMBERSHIP_BENEFIT|회원 혜택 관리|CLUB",
                        "SPONSORSHIP_VIEW|SPONSORSHIP|후원·협력 조회|CLUB",
                        "SPONSORSHIP_MANAGE|SPONSORSHIP|후원·협력 관리|CLUB",
                        "VOLUNTEER_VIEW|VOLUNTEER_HOURS|봉사시간 조회|CLUB",
                        "VOLUNTEER_MANAGE|VOLUNTEER_HOURS|봉사시간 확인|CLUB",
                        "LOCKER_VIEW|LOCKER_ALLOCATION|사물함 조회|CLUB",
                        "LOCKER_MANAGE|LOCKER_ALLOCATION|사물함 배정 관리|CLUB",
                        "QUALIFICATION_VIEW|ACTIVITY_QUALIFICATION|활동 자격 조회|CLUB",
                        "QUALIFICATION_MANAGE|ACTIVITY_QUALIFICATION|활동 자격 심사|CLUB",
                        "MAINTENANCE_VIEW|FACILITY_MAINTENANCE|시설 점검 운영 조회|CLUB",
                        "MAINTENANCE_MANAGE|FACILITY_MAINTENANCE|시설 점검 운영 관리|CLUB",
                        "CONSUMABLE_VIEW|CONSUMABLE_STOCK|소모품 재고 조회|CLUB",
                        "CONSUMABLE_MANAGE|CONSUMABLE_STOCK|소모품 재고 관리|CLUB",
                        "EQUIPMENT_VIEW|EQUIPMENT_RENTAL|공용물품 대여 조회|CLUB",
                        "EQUIPMENT_MANAGE|EQUIPMENT_RENTAL|공용물품 대여 관리|CLUB",
                        "RESERVATION_VIEW|SPACE_RESERVATION|공간 예약 조회|CLUB",
                        "RESERVATION_MANAGE|SPACE_RESERVATION|공간 예약 관리|CLUB",
                        "MARKET_VIEW|MEMBER_MARKET|장터 조회|CLUB",
                        "MARKET_MANAGE|MEMBER_MARKET|장터 운영|CLUB",
                        "EXCHANGE_VIEW|CLUB_EXCHANGE|교류 조회|CLUB",
                        "EXCHANGE_MANAGE|CLUB_EXCHANGE|교류 관리|CLUB",
                        "GUEST_VIEW|GUEST_VISIT|게스트 조회|CLUB",
                        "GUEST_MANAGE|GUEST_VISIT|게스트 운영|CLUB",
                        "ALBUM_VIEW|ACTIVITY_ALBUM|앨범 조회|CLUB",
                        "ALBUM_MANAGE|ACTIVITY_ALBUM|앨범 관리|CLUB",
                        "COURSE_VIEW|TRAINING_COURSE|소개 조회|CLUB",
                        "COURSE_MANAGE|TRAINING_COURSE|소개 편집·공개|CLUB",
                        "WHEEL_VIEW|RANDOM_WHEEL|돌림판 조회|CLUB",
                        "WHEEL_MANAGE|RANDOM_WHEEL|돌림판 운영|CLUB",
                        "RAFFLE_VIEW|FREE_RAFFLE|추첨 조회|CLUB",
                        "RAFFLE_MANAGE|FREE_RAFFLE|추첨 운영|CLUB",
                        "MANITTO_VIEW|MANITTO|마니또 조회|CLUB",
                        "MANITTO_MANAGE|MANITTO|마니또 운영|CLUB",
                        "HELP_VIEW|HELP_REQUEST|도움 요청 조회|CLUB",
                        "HELP_MANAGE|HELP_REQUEST|도움 요청 운영|CLUB",
                        "QA_VIEW|MEMBER_QA|Q&A 조회|CLUB",
                        "QA_MANAGE|MEMBER_QA|Q&A 운영|CLUB",
                        "SURVEY_VIEW|SURVEY|설문 조회|CLUB",
                        "SURVEY_MANAGE|SURVEY|설문 운영|CLUB",
                        "RULE_VIEW|CLUB_RULES|회칙 조회|CLUB",
                        "RULE_MANAGE|CLUB_RULES|회칙 관리|CLUB",
                        "DOCUMENT_VIEW|DOCUMENT_LIBRARY|문서 자료실 조회|CLUB",
                        "DOCUMENT_MANAGE|DOCUMENT_LIBRARY|문서 자료실 관리|CLUB",
                        "GROUP_BUY_VIEW|GROUP_BUY|공동구매 조회|CLUB",
                        "GROUP_BUY_MANAGE|GROUP_BUY|공동구매 관리|CLUB",
                        "LOST_FOUND_VIEW|LOST_FOUND|분실물 찾기 조회|CLUB",
                        "LOST_FOUND_MANAGE|LOST_FOUND|분실물 찾기 관리|CLUB");

        repository.saveAll(
                permissions.stream()
                        .map(
                                value -> {
                                    String[] parts = value.split("\\|");

                                    return semo.back.service.database.pub.entity
                                            .FeaturePermissionCatalog.builder()
                                            .permissionKey(parts[0])
                                            .featureKey(parts[1])
                                            .displayName(parts[2])
                                            .description(parts[2])
                                            .ownershipScope(parts[3])
                                            .active(true)
                                            .sortOrder(10)
                                            .build();
                                })
                        .toList());
    }

    public static void seedFeatureCatalogs(FeatureCatalogRepository featureCatalogRepository) {
        featureCatalogRepository.deleteAll();
        featureCatalogRepository.saveAll(
                List.of(
                        FeatureCatalog.builder()
                                .featureKey("MANITTO")
                                .displayName("마니또·비밀 친구")
                                .description("참가·비공개 짝 배정·종료·공개")
                                .iconName("diversity_1")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(400)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("HELP_REQUEST")
                                .displayName("일회성 도움 요청")
                                .description("회원끼리 일회성 도움 요청·지원·완료 확인")
                                .iconName("volunteer_activism")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(390)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("RANDOM_WHEEL")
                                .displayName("돌림판")
                                .description("여러 후보 중 무작위 선택")
                                .iconName("casino")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(380)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("FREE_RAFFLE")
                                .displayName("무료 추첨")
                                .description("회원 무료 응모와 경품 추첨")
                                .iconName("redeem")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(370)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("MEMBER_QA")
                                .displayName("회원 Q&A")
                                .description("회원끼리 질문과 답변을 나눕니다.")
                                .iconName("question_answer")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(360)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("SURVEY")
                                .displayName("설문조사")
                                .description("의견과 만족도 수집")
                                .iconName("assignment")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(350)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("MEMBER_MARKET")
                                .displayName("회원 나눔·중고 장터")
                                .description("개인 물품 신청·예약·전달")
                                .iconName("storefront")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(340)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("CLUB_EXCHANGE")
                                .displayName("모임 간 교류")
                                .description("다른 모임의 참가 신청·제안과 확정")
                                .iconName("handshake")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(330)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("GUEST_VISIT")
                                .displayName("게스트 참여")
                                .description("게스트 초대와 체험 신청")
                                .iconName("person_add")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(320)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("ACTIVITY_ALBUM")
                                .displayName("활동 앨범")
                                .description("공동 사진과 공개 검토")
                                .iconName("photo_library")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(310)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("TRAINING_COURSE")
                                .displayName("강의·레슨 안내")
                                .description("강의·레슨 소개와 강사 연락처 안내")
                                .iconName("school")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(290)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("CLUB_RULES")
                                .displayName("모임 회칙")
                                .description("회칙과 개정 이력")
                                .iconName("gavel")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(280)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("JOIN_REQUEST")
                                .displayName("가입 신청")
                                .description("가입 승인제 클럽에서 신청 대기열을 검토하고 승인 또는 반려합니다.")
                                .iconName("group_add")
                                .navigationScope("ADMIN_ONLY")
                                .active(true)
                                .sortOrder(10)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("ATTENDANCE")
                                .displayName("일정 참석")
                                .description("일정 기능과 함께 참가 응답과 실제 참석 현황을 관리합니다.")
                                .iconName("fact_check")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(45)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("NOTICE")
                                .displayName("게시판 공지")
                                .description("대표 게시판에서 공지를 작성하고 공유 범위를 관리합니다.")
                                .iconName("campaign")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(20)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("POLL")
                                .displayName("투표")
                                .description("대표 캘린더에서 투표를 작성하고 응답 결과를 관리합니다.")
                                .iconName("poll")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(40)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("SCHEDULE_MANAGE")
                                .displayName("일정")
                                .description("대표 캘린더에서 일정을 작성하고 참가 응답을 관리합니다.")
                                .iconName("edit_calendar")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(30)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("TOURNAMENT_RECORD")
                                .displayName("대회 운영")
                                .description("대회 등록, 승인과 참가자를 독립적으로 운영하며 재정 기능을 켜면 참가비 납부를 연결합니다.")
                                .iconName("emoji_events")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(50)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("BRACKET")
                                .displayName("대진표 초안")
                                .description("참가자를 직접 입력해 대진표를 만들고, 대회 기능을 켜면 승인 참가자를 불러옵니다.")
                                .iconName("account_tree")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(51)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("FINANCE")
                                .displayName("회비·정산")
                                .description("회비 수납, 멤버 요청, 승인 지출과 지출 원장을 분리해 관리합니다.")
                                .iconName("payments")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(60)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("MEMBER_DIRECTORY")
                                .displayName("멤버·조직")
                                .description("멤버가 공개한 프로필과 직책을 조회하며 최근 활동은 기본 비공개로 보호합니다.")
                                .iconName("group_search")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(80)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("FEEDBACK")
                                .displayName("피드백")
                                .description("비공개로 건의와 불편 신고를 접수하고 운영 답변을 확인합니다.")
                                .iconName("forum")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(90)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("TODO")
                                .displayName("할 일")
                                .description("담당자와 지원 가능 업무를 명확하게 관리하고 완료 상태를 추적합니다.")
                                .iconName("assignment")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(70)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("ROLE_MANAGEMENT")
                                .displayName("직책·권한")
                                .description("OWNER와 ADMIN이 업무 직책을 만들고 일반 회원에게 필요한 기능 권한만 위임합니다.")
                                .iconName("manage_accounts")
                                .navigationScope("ADMIN_ONLY")
                                .active(true)
                                .sortOrder(100)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("HANDOVER")
                                .displayName("인수인계")
                                .description("직책·권한과 함께 운영 임기, 집행부 구성과 다음 담당자 메모를 관리합니다.")
                                .iconName("handshake")
                                .navigationScope("ADMIN_ONLY")
                                .active(true)
                                .sortOrder(110)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("DECISION_LOG")
                                .displayName("결정 기록")
                                .description("회의와 주요 결정의 배경, 시행일, 관련 업무와 후속 조치를 기록합니다.")
                                .iconName("gavel")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(120)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("ACTIVITY_QUALIFICATION")
                                .displayName("활동 자격·수료")
                                .description("모임 내 인정 기준과 증빙 심사·유효기간·갱신 이력을 관리합니다.")
                                .iconName("workspace_premium")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(270)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("LOCKER_ALLOCATION")
                                .displayName("사물함 배정")
                                .description("사물함의 대기 순서·사용 기간과 갱신·비움 확인을 관리합니다.")
                                .iconName("door_sliding")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(260)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("VOLUNTEER_HOURS")
                                .displayName("봉사시간 확인")
                                .description("활동 시간과 증빙을 신청하고 인정·보완·정정 이력을 관리합니다.")
                                .iconName("volunteer_activism")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(250)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("SPONSORSHIP")
                                .displayName("후원·협력")
                                .description("협력 기간·배타 조건과 양쪽 제공 항목의 증빙·이행을 관리합니다.")
                                .iconName("handshake")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(240)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("MEMBERSHIP_BENEFIT")
                                .displayName("회원 혜택")
                                .description("기간·회원별 한도에 따른 혜택 발급·사용·정정을 관리합니다.")
                                .iconName("redeem")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(230)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("MENTORING")
                                .displayName("멘토링")
                                .description("참여 등록과 양쪽 동의를 거친 매칭·관계 종료를 관리합니다.")
                                .iconName("diversity_3")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(220)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("CARPOOL")
                                .displayName("카풀")
                                .description("이동별 좌석과 운전자 승인·승차 취소를 관리합니다.")
                                .iconName("directions_car")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(210)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("SHIFT_DUTY")
                                .displayName("교대·당번")
                                .description("교대 공석과 대체 동의·배정 승인·마감을 관리합니다.")
                                .iconName("calendar_clock")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(200)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("FACILITY_MAINTENANCE")
                                .displayName("시설 점검·수리")
                                .description("시설의 점검 기한·고장 조치·복구 확인을 관리합니다.")
                                .iconName("construction")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(190)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("CONSUMABLE_STOCK")
                                .displayName("소모품 재고")
                                .description("소모품의 입고·실사·지급과 부족 재고를 관리합니다.")
                                .iconName("inventory")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(180)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("EQUIPMENT_RENTAL")
                                .displayName("공용물품 대여")
                                .description("공용 물품을 신청하고 인도·반납과 연체를 관리합니다.")
                                .iconName("inventory_2")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(130)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("SPACE_RESERVATION")
                                .displayName("공간 예약")
                                .description("코트·연습실 등 공간의 사용 시간을 신청하고 중복 없이 예약합니다.")
                                .iconName("meeting_room")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(140)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("DOCUMENT_LIBRARY")
                                .displayName("문서 자료실")
                                .description("회칙·양식·매뉴얼의 게시본과 변경 버전을 보관합니다.")
                                .iconName("library_books")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(150)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("GROUP_BUY")
                                .displayName("공동구매")
                                .description("옵션별 수량을 모집하고 신청 마감과 배부를 관리합니다.")
                                .iconName("shopping_bag")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(160)
                                .build(),
                        FeatureCatalog.builder()
                                .featureKey("LOST_FOUND")
                                .displayName("분실물 찾기")
                                .description("습득물과 비공개 소유 확인 신청, 반환 결과를 기록합니다.")
                                .iconName("travel_explore")
                                .navigationScope("USER_AND_ADMIN")
                                .active(true)
                                .sortOrder(170)
                                .build()));
    }

    public static void seedDashboardWidgetCatalogs(
            DashboardWidgetCatalogRepository dashboardWidgetCatalogRepository) {
        dashboardWidgetCatalogRepository.deleteAll();
        dashboardWidgetCatalogRepository.saveAll(
                List.of(
                        DashboardWidgetCatalog.builder()
                                .widgetKey("BOARD_NOTICE")
                                .displayName("Board Notice")
                                .description("Latest announcements from your board.")
                                .iconName("forum")
                                .requiredFeatureKey(null)
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(2)
                                .defaultRowSpan(1)
                                .defaultSortOrder(10)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("BOARD_STRIP")
                                .displayName("Board Strip")
                                .description("Compact strip of the latest board notices.")
                                .iconName("vertical_distribute")
                                .requiredFeatureKey(null)
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(2)
                                .defaultSortOrder(12)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("SCHEDULE_OVERVIEW")
                                .displayName("Schedule Overview")
                                .description("Upcoming schedules and next events.")
                                .iconName("calendar_month")
                                .requiredFeatureKey(null)
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(20)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("SCHEDULE_INSIGHT")
                                .displayName("Schedule Insight")
                                .description("Upcoming and pending schedule metrics.")
                                .iconName("schedule")
                                .requiredFeatureKey(null)
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(22)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("POLL_STATUS")
                                .displayName("Poll Status")
                                .description("Latest ongoing poll for your club.")
                                .iconName("poll")
                                .requiredFeatureKey("POLL")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(25)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("POLL_PULSE")
                                .displayName("Poll Pulse")
                                .description("Waiting, ongoing, and closed poll counts.")
                                .iconName("stacked_bar_chart")
                                .requiredFeatureKey("POLL")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(27)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("TOURNAMENT_RECORD_LATEST")
                                .displayName("Tournament Center")
                                .description("Featured tournament and my closest tournament.")
                                .iconName("emoji_events")
                                .requiredFeatureKey("TOURNAMENT_RECORD")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(2)
                                .defaultRowSpan(1)
                                .defaultSortOrder(35)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("TOURNAMENT_RECORD_MINE")
                                .displayName("My Tournaments")
                                .description("My tournament pipeline and participation counts.")
                                .iconName("sports_score")
                                .requiredFeatureKey("TOURNAMENT_RECORD")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(36)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("BRACKET_LATEST")
                                .displayName("Bracket Board")
                                .description("Approved brackets and my latest draft.")
                                .iconName("account_tree")
                                .requiredFeatureKey("BRACKET")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(37)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("BRACKET_WORKBENCH")
                                .displayName("Bracket Workbench")
                                .description("Approved, pending, and my bracket counts.")
                                .iconName("view_timeline")
                                .requiredFeatureKey("BRACKET")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(37)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("PROFILE_SUMMARY")
                                .displayName("My Profile")
                                .description("Quick access to your club profile.")
                                .iconName("person")
                                .requiredFeatureKey(null)
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(30)
                                .active(true)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("ATTENDANCE_STATUS")
                                .displayName("다음 일정 출석")
                                .description("다가오는 일정의 참석 응답과 실제 출석 상태를 확인합니다.")
                                .iconName("fact_check")
                                .requiredFeatureKey("ATTENDANCE")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(40)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("ATTENDANCE_RECENT")
                                .displayName("최근 일정 출석")
                                .description("최근 일정별 참석 예정 인원과 실제 출석률을 확인합니다.")
                                .iconName("event_note")
                                .requiredFeatureKey("ATTENDANCE")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(41)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("FINANCE_STATUS")
                                .displayName("Finance Status")
                                .description("My pending finance items and latest payment status.")
                                .iconName("payments")
                                .requiredFeatureKey("FINANCE")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(42)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("FINANCE_LEDGER")
                                .displayName("Finance Ledger")
                                .description("Pending and completed finance summary.")
                                .iconName("account_balance_wallet")
                                .requiredFeatureKey("FINANCE")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(44)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("EQUIPMENT_STATUS")
                                .displayName("내 대여 현황")
                                .description("대여 신청과 반납할 물품, 연체 상태를 확인합니다.")
                                .iconName("inventory_2")
                                .requiredFeatureKey("EQUIPMENT_RENTAL")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(130)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("RESERVATION_STATUS")
                                .displayName("내 공간 예약")
                                .description("내 예약 신청과 사용 예정·완료 대기 상태를 확인합니다.")
                                .iconName("meeting_room")
                                .requiredFeatureKey("SPACE_RESERVATION")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(140)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("GROUP_BUY_STATUS")
                                .displayName("내 공동구매")
                                .description("신청한 공동구매와 수령할 주문 상태를 확인합니다.")
                                .iconName("shopping_bag")
                                .requiredFeatureKey("GROUP_BUY")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(150)
                                .active(true)
                                .build(),
                        DashboardWidgetCatalog.builder()
                                .widgetKey("LOST_FOUND_STATUS")
                                .displayName("내 분실물 신청")
                                .description("소유 확인 신청과 반환 대기 상태를 확인합니다.")
                                .iconName("travel_explore")
                                .requiredFeatureKey("LOST_FOUND")
                                .defaultVisibilityScope("USER_HOME")
                                .defaultColumnSpan(1)
                                .defaultRowSpan(1)
                                .defaultSortOrder(160)
                                .active(true)
                                .build()));
    }
}
