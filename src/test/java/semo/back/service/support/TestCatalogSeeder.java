package semo.back.service.support;

import semo.back.service.database.pub.entity.DashboardWidgetCatalog;
import semo.back.service.database.pub.entity.FeatureCatalog;
import semo.back.service.database.pub.repository.DashboardWidgetCatalogRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;

import java.util.List;

public final class TestCatalogSeeder {
    private TestCatalogSeeder() {
    }

    /** Policy catalog for disposable role-management browser/HTTP journeys, including starter features. */
    public static void seedPositionPermissions(semo.back.service.database.pub.repository.FeaturePermissionCatalogRepository repository) {
        List<String> permissions = List.of(
                "NOTICE_CREATE|NOTICE|공지 작성|CLUB", "NOTICE_UPDATE_SELF|NOTICE|본인 공지 수정|SELF", "NOTICE_DELETE_SELF|NOTICE|본인 공지 삭제|SELF",
                "FINANCE_VIEW|FINANCE|재정 조회|CLUB", "FINANCE_BILLING_ISSUE|FINANCE|회비 청구|CLUB", "FINANCE_EXPENSE_CREATE|FINANCE|지출 입력|CLUB",
                "FINANCE_REQUEST_REVIEW|FINANCE|정산 승인|CLUB", "FINANCE_PAYMENT_UPDATE|FINANCE|수납 상태 변경|CLUB",
                "FINANCE_EXPORT|FINANCE|재정 내보내기|CLUB", "FINANCE_PERIOD_CLOSE|FINANCE|기간 마감|CLUB",
                "POLL_CREATE|POLL|투표 작성|CLUB", "POLL_UPDATE_SELF|POLL|본인 투표 수정|SELF", "POLL_DELETE_SELF|POLL|본인 투표 삭제|SELF",
                "SCHEDULE_CREATE|SCHEDULE_MANAGE|일정 작성|CLUB", "SCHEDULE_UPDATE_SELF|SCHEDULE_MANAGE|본인 일정 수정|SELF", "SCHEDULE_DELETE_SELF|SCHEDULE_MANAGE|본인 일정 삭제|SELF",
                "ATTENDANCE_MANAGE|ATTENDANCE|참석 관리|CLUB",
                "TOURNAMENT_RECORD_CREATE|TOURNAMENT_RECORD|대회 작성|CLUB", "TOURNAMENT_RECORD_UPDATE_SELF|TOURNAMENT_RECORD|본인 대회 수정|SELF",
                "TOURNAMENT_RECORD_PIN|TOURNAMENT_RECORD|대회 고정|CLUB", "TOURNAMENT_RECORD_REVIEW|TOURNAMENT_RECORD|대회 승인|CLUB", "TOURNAMENT_RECORD_DELETE_ANY|TOURNAMENT_RECORD|대회 삭제|CLUB",
                "BRACKET_CREATE|BRACKET|대진표 작성|CLUB", "BRACKET_UPDATE_SELF|BRACKET|본인 대진표 수정|SELF", "BRACKET_REVIEW|BRACKET|대진표 승인|CLUB", "BRACKET_DELETE_ANY|BRACKET|대진표 삭제|CLUB",
                "TODO_VIEW|TODO|할 일 조회|CLUB", "TODO_CREATE|TODO|할 일 작성|CLUB", "TODO_ASSIGN|TODO|할 일 배정|CLUB", "TODO_MANAGE_STATUS|TODO|할 일 상태 관리|CLUB", "TODO_DELETE_ANY|TODO|할 일 삭제|CLUB",
                "HANDOVER_VIEW|HANDOVER|인수인계 조회|CLUB", "HANDOVER_MANAGE|HANDOVER|인수인계 관리|CLUB",
                "DECISION_VIEW|DECISION_LOG|결정 기록 조회|CLUB", "DECISION_MANAGE|DECISION_LOG|결정 기록 관리|CLUB"
        );
        repository.saveAll(permissions.stream().map(value -> {
            String[] parts = value.split("\\|");
            return semo.back.service.database.pub.entity.FeaturePermissionCatalog.builder().permissionKey(parts[0]).featureKey(parts[1])
                    .displayName(parts[2]).description(parts[2]).ownershipScope(parts[3]).active(true).sortOrder(10).build();
        }).toList());
    }

    public static void seedFeatureCatalogs(FeatureCatalogRepository featureCatalogRepository) {
        featureCatalogRepository.deleteAll();
        featureCatalogRepository.saveAll(List.of(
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
                        .build()
        ));
    }

    public static void seedDashboardWidgetCatalogs(DashboardWidgetCatalogRepository dashboardWidgetCatalogRepository) {
        dashboardWidgetCatalogRepository.deleteAll();
        dashboardWidgetCatalogRepository.saveAll(List.of(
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
                        .build()
        ));
    }
}
