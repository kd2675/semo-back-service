package semo.back.service.feature.clubfeature.biz;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.FeaturePermissionCatalog;
import semo.back.service.database.pub.repository.ClubDashboardWidgetRepository;
import semo.back.service.database.pub.repository.ClubFeatureRepository;
import semo.back.service.database.pub.repository.ClubMemberPositionHistoryRepository;
import semo.back.service.database.pub.repository.ClubMemberPositionRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubNotificationRepository;
import semo.back.service.database.pub.repository.ClubPositionPermissionRepository;
import semo.back.service.database.pub.repository.ClubPositionRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.DashboardWidgetCatalogRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.database.pub.repository.FeaturePermissionCatalogRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.database.pub.repository.TodoChecklistItemRepository;
import semo.back.service.database.pub.repository.TodoCommentRepository;
import semo.back.service.database.pub.repository.TodoItemApplicationRepository;
import semo.back.service.database.pub.repository.TodoItemAssigneeRepository;
import semo.back.service.database.pub.repository.TodoItemRepository;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.vo.ApplyClubOperationTemplateRequest;
import semo.back.service.feature.clubfeature.vo.ApplyClubPresetRequest;
import semo.back.service.feature.clubfeature.vo.ClubFeatureResponse;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;

import static semo.back.service.support.TestCatalogSeeder.seedDashboardWidgetCatalogs;
import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
class ClubOperationsCatalogServiceIntegrationTest {
    @Autowired private ClubOperationsCatalogService clubOperationsCatalogService;

    @Autowired private ClubService clubService;

    @Autowired private TodoCommentRepository todoCommentRepository;

    @Autowired private TodoChecklistItemRepository todoChecklistItemRepository;

    @Autowired private TodoItemApplicationRepository todoItemApplicationRepository;

    @Autowired private TodoItemAssigneeRepository todoItemAssigneeRepository;

    @Autowired private TodoItemRepository todoItemRepository;

    @Autowired private ClubMemberPositionHistoryRepository clubMemberPositionHistoryRepository;

    @Autowired private ClubMemberPositionRepository clubMemberPositionRepository;

    @Autowired private ClubPositionPermissionRepository clubPositionPermissionRepository;

    @Autowired private ClubPositionRepository clubPositionRepository;

    @Autowired private ClubDashboardWidgetRepository clubDashboardWidgetRepository;

    @Autowired private ClubNotificationRepository clubNotificationRepository;

    @Autowired private ClubFeatureRepository clubFeatureRepository;

    @Autowired private ClubProfileRepository clubProfileRepository;

    @Autowired private ClubMemberRepository clubMemberRepository;

    @MockitoSpyBean private ClubRepository clubRepository;

    @Autowired private ClubFeatureService clubFeatureService;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager entityManager;

    @Autowired private ProfileUserRepository profileUserRepository;

    @Autowired private FeaturePermissionCatalogRepository featurePermissionCatalogRepository;

    @Autowired private FeatureCatalogRepository featureCatalogRepository;

    @Autowired private DashboardWidgetCatalogRepository dashboardWidgetCatalogRepository;

    @AfterEach
    void resetLockSpy() {
        reset(clubRepository);
    }

    @BeforeEach
    void setUp() {
        reset(clubRepository);
        todoCommentRepository.deleteAll();
        todoChecklistItemRepository.deleteAll();
        todoItemApplicationRepository.deleteAll();
        todoItemAssigneeRepository.deleteAll();
        todoItemRepository.deleteAll();
        clubMemberPositionHistoryRepository.deleteAll();
        clubMemberPositionRepository.deleteAll();
        clubPositionPermissionRepository.deleteAll();
        clubPositionRepository.deleteAll();
        clubDashboardWidgetRepository.deleteAll();
        clubNotificationRepository.deleteAll();
        clubFeatureRepository.deleteAll();
        clubProfileRepository.deleteAll();
        clubMemberRepository.deleteAll();
        clubRepository.deleteAll();
        profileUserRepository.deleteAll();
        seedFeatureCatalogs(featureCatalogRepository);
        seedDashboardWidgetCatalogs(dashboardWidgetCatalogRepository);
        seedPermissionCatalogs();
    }

    @Test
    void applySportsPreset_mergesFeaturesWidgetsAndDelegatedPositionsIdempotently() {
        Long clubId = createClub("preset-owner-001", "프리셋 관리자", "프리셋 테스트");

        var applied =
                clubOperationsCatalogService.applyPreset(
                        clubId, "SPORTS", "preset-owner-001", new ApplyClubPresetRequest("MERGE"));

        assertThat(applied.appliedFeatureKeys())
                .contains("TOURNAMENT_RECORD", "BRACKET", "TODO", "FINANCE", "ROLE_MANAGEMENT");
        assertThat(applied.enabledWidgetKeys())
                .contains(
                        "BOARD_NOTICE",
                        "SCHEDULE_OVERVIEW",
                        "TOURNAMENT_RECORD_LATEST",
                        "ATTENDANCE_STATUS",
                        "FINANCE_STATUS");
        assertThat(applied.createdPositionNames()).containsExactly("경기 운영", "회계");
        assertThat(
                        clubPositionRepository.findByClubIdOrderByDisplayNameAscClubPositionIdAsc(
                                clubId))
                .hasSize(2);

        var reapplied =
                clubOperationsCatalogService.applyPreset(
                        clubId, "SPORTS", "preset-owner-001", new ApplyClubPresetRequest("MERGE"));

        assertThat(reapplied.createdPositionNames()).isEmpty();
        assertThat(
                        clubPositionRepository.findByClubIdOrderByDisplayNameAscClubPositionIdAsc(
                                clubId))
                .hasSize(2);
        assertThat(clubOperationsCatalogService.getCatalog(clubId, "preset-owner-001").presets())
                .filteredOn(preset -> preset.presetKey().equals("SPORTS"))
                .singleElement()
                .returns(true, preset -> preset.includedInCurrentConfiguration());
    }

    @Test
    void applyTournamentTemplate_createsAssignedTodoWithCompleteChecklist() {
        Long clubId = createClub("preset-owner-002", "템플릿 관리자", "템플릿 테스트");

        clubOperationsCatalogService.applyPreset(
                clubId, "SPORTS", "preset-owner-002", new ApplyClubPresetRequest("MERGE"));

        var applied =
                clubOperationsCatalogService.applyTemplate(
                        clubId,
                        "TOURNAMENT_OPERATIONS",
                        "preset-owner-002",
                        new ApplyClubOperationTemplateRequest("가을 대회 준비", null));

        assertThat(applied.checklistItemCount()).isEqualTo(6);
        assertThat(todoItemRepository.findById(applied.todoItemId()).orElseThrow())
                .returns("가을 대회 준비", item -> item.getTitle())
                .returns("HIGH", item -> item.getPriorityCode())
                .returns("DIRECT_ASSIGN", item -> item.getAssignmentMode());
        assertThat(
                        todoChecklistItemRepository
                                .findByTodoItemIdOrderBySortOrderAscTodoChecklistItemIdAsc(
                                        applied.todoItemId()))
                .hasSize(6)
                .extracting(item -> item.getContent())
                .containsExactly(
                        "대회 요강과 모집 기간 확정",
                        "참가 신청·대기열 검토",
                        "참가비 납부 확인",
                        "코트·시간표 등록",
                        "현장 체크인",
                        "결과·순위 확정 및 공유");
    }

    @Test
    void applySportsPreset_widgetConfigurationFailure_rollsBackEntirePreset() {
        Long clubId = createClub("preset-owner-003", "롤백 관리자", "프리셋 롤백 테스트");
        var beforeFeatures = clubFeatureRepository.findByClubId(clubId);

        dashboardWidgetCatalogRepository.deleteAll();

        assertThatThrownBy(
                        () ->
                                clubOperationsCatalogService.applyPreset(
                                        clubId,
                                        "SPORTS",
                                        "preset-owner-003",
                                        new ApplyClubPresetRequest("MERGE")))
                .hasMessageContaining("위젯 카탈로그");

        assertThat(clubFeatureRepository.findByClubId(clubId))
                .usingRecursiveFieldByFieldElementComparator()
                .containsExactlyInAnyOrderElementsOf(beforeFeatures);
        assertThat(
                        clubPositionRepository.findByClubIdOrderByDisplayNameAscClubPositionIdAsc(
                                clubId))
                .isEmpty();
    }

    @Test
    void merge_waitingForClubLock_preservesFeatureCommittedByConcurrentEditor() throws Exception {
        String owner = "preset-merge-concurrent";
        Long clubId = createClub(owner, "동시 변경 관리자", "병합 경쟁 테스트");

        clubFeatureService.updateClubFeatures(
                clubId, owner, new UpdateClubFeaturesRequest(List.of("NOTICE")));

        CountDownLatch enteringLock = new CountDownLatch(1), continuePreset = new CountDownLatch(1);

        pauseFirstLock(clubId, enteringLock, continuePreset);

        try (var executor = Executors.newSingleThreadExecutor()) {
            var future =
                    executor.submit(
                            () ->
                                    clubOperationsCatalogService.applyPreset(
                                            clubId,
                                            "STUDY",
                                            owner,
                                            new ApplyClubPresetRequest("MERGE")));

            try {
                assertThat(enteringLock.await(5, TimeUnit.SECONDS)).isTrue();

                clubFeatureService.updateClubFeatures(
                        clubId,
                        owner,
                        new UpdateClubFeaturesRequest(List.of("NOTICE", "VOLUNTEER_HOURS")));
            } finally {
                continuePreset.countDown();
            }

            var merged = future.get(10, TimeUnit.SECONDS);

            assertThat(merged.appliedFeatureKeys()).contains("VOLUNTEER_HOURS");
            assertThat(
                            clubFeatureRepository
                                    .findByClubIdAndFeatureKey(clubId, "VOLUNTEER_HOURS")
                                    .orElseThrow()
                                    .isEnabled())
                    .isTrue();
            assertThat(merged.appliedFeatureKeys().indexOf("NOTICE"))
                    .isLessThan(merged.appliedFeatureKeys().indexOf("VOLUNTEER_HOURS"));
        }
    }

    @Test
    void merge_waitingForClubLock_rechecksCurrentMembershipBeforeApplyingAnything()
            throws Exception {
        String owner = "preset-role-concurrent";
        Long clubId = createClub(owner, "권한 변경 관리자", "권한 경쟁 테스트");
        var before =
                clubFeatureService.getClubFeatures(clubId, owner).stream()
                        .filter(ClubFeatureResponse::enabled)
                        .map(ClubFeatureResponse::featureKey)
                        .toList();
        CountDownLatch enteringLock = new CountDownLatch(1), continuePreset = new CountDownLatch(1);

        pauseFirstLock(clubId, enteringLock, continuePreset);

        try (var executor = Executors.newSingleThreadExecutor()) {
            var future =
                    executor.submit(
                            () ->
                                    clubOperationsCatalogService.applyPreset(
                                            clubId,
                                            "SPORTS",
                                            owner,
                                            new ApplyClubPresetRequest("MERGE")));

            try {
                assertThat(enteringLock.await(5, TimeUnit.SECONDS)).isTrue();

                var membership =
                        clubMemberRepository.findByClubIdOrderByClubMemberIdAsc(clubId).getFirst();

                membership.updateRoleCode("MEMBER");
                clubMemberRepository.saveAndFlush(membership);
            } finally {
                continuePreset.countDown();
            }

            assertThatThrownBy(() -> future.get(10, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(SemoException.ForbiddenException.class);
            assertThat(
                            clubFeatureService.getClubFeatures(clubId, owner).stream()
                                    .filter(ClubFeatureResponse::enabled)
                                    .map(ClubFeatureResponse::featureKey)
                                    .toList())
                    .isEqualTo(before);
            assertThat(
                            clubPositionRepository
                                    .findByClubIdOrderByDisplayNameAscClubPositionIdAsc(clubId))
                    .isEmpty();
        }
    }

    @Test
    void openMembershipPreset_reportsOnlyAvailableAndActuallySavedFeatures() {
        String owner = "preset-open-membership";
        Long clubId =
                clubService
                        .createClub(
                                owner,
                                "자유가입 관리자",
                                new CreateClubRequest(
                                        "자유가입 모임", "테스트", "OTHER", "PUBLIC", "OPEN", null))
                        .clubId();

        clubFeatureService.updateClubFeatures(
                clubId, owner, new UpdateClubFeaturesRequest(List.of("VOLUNTEER_HOURS")));

        var merged =
                clubOperationsCatalogService.applyPreset(
                        clubId, "STUDY", owner, new ApplyClubPresetRequest("MERGE"));

        assertThat(merged.appliedFeatureKeys())
                .contains("ROLE_MANAGEMENT", "VOLUNTEER_HOURS")
                .doesNotContain("JOIN_REQUEST");
        assertThat(merged.appliedFeatureKeys())
                .containsExactlyElementsOf(
                        merged.features().stream()
                                .filter(ClubFeatureResponse::enabled)
                                .map(ClubFeatureResponse::featureKey)
                                .toList());

        var preset =
                clubOperationsCatalogService.getCatalog(clubId, owner).presets().stream()
                        .filter(row -> row.presetKey().equals("STUDY"))
                        .findFirst()
                        .orElseThrow();

        assertThat(preset.featureKeys()).doesNotContain("JOIN_REQUEST");
        assertThat(preset.includedInCurrentConfiguration()).isFalse();

        var replaced =
                clubOperationsCatalogService.applyPreset(
                        clubId, "STUDY", owner, new ApplyClubPresetRequest("REPLACE"));

        assertThat(replaced.appliedFeatureKeys())
                .contains("ROLE_MANAGEMENT")
                .doesNotContain("JOIN_REQUEST", "VOLUNTEER_HOURS");
        assertThat(replaced.appliedFeatureKeys())
                .containsExactlyElementsOf(
                        replaced.features().stream()
                                .filter(ClubFeatureResponse::enabled)
                                .map(ClubFeatureResponse::featureKey)
                                .toList());
    }

    @Test
    void catalog_extraFeature_reportsCustomConfiguration() {
        String owner = "preset-extra-feature";
        Long clubId = createClub(owner, "운영자", "맞춤 구성");
        var applied =
                clubOperationsCatalogService.applyPreset(
                        clubId, "STUDY", owner, new ApplyClubPresetRequest("REPLACE"));
        var keys = new java.util.ArrayList<>(applied.appliedFeatureKeys());

        keys.add("VOLUNTEER_HOURS");
        clubFeatureService.updateClubFeatures(clubId, owner, new UpdateClubFeaturesRequest(keys));

        assertThat(clubOperationsCatalogService.getCatalog(clubId, owner).presets())
                .filteredOn(preset -> preset.presetKey().equals("STUDY"))
                .singleElement()
                .returns(false, preset -> preset.includedInCurrentConfiguration());
    }

    @Test
    void catalog_changedOrder_reportsCustomConfiguration() {
        String owner = "preset-order-change";
        Long clubId = createClub(owner, "운영자", "순서 변경");
        var applied =
                clubOperationsCatalogService.applyPreset(
                        clubId, "STUDY", owner, new ApplyClubPresetRequest("REPLACE"));
        var keys = new java.util.ArrayList<>(applied.appliedFeatureKeys());

        java.util.Collections.swap(keys, keys.indexOf("TODO"), keys.indexOf("NOTICE"));
        clubFeatureService.updateClubFeatures(clubId, owner, new UpdateClubFeaturesRequest(keys));

        assertThat(clubOperationsCatalogService.getCatalog(clubId, owner).presets())
                .filteredOn(preset -> preset.presetKey().equals("STUDY"))
                .singleElement()
                .returns(false, preset -> preset.includedInCurrentConfiguration());
    }

    @Test
    void catalog_restorePreset_matchesAfterReload() {
        String owner = "preset-restore";
        Long clubId = createClub(owner, "운영자", "원래 구성");

        clubFeatureService.updateClubFeatures(
                clubId, owner, new UpdateClubFeaturesRequest(List.of("VOLUNTEER_HOURS")));
        clubOperationsCatalogService.applyPreset(
                clubId, "STUDY", owner, new ApplyClubPresetRequest("REPLACE"));

        assertThat(clubOperationsCatalogService.getCatalog(clubId, owner).presets())
                .filteredOn(preset -> preset.presetKey().equals("STUDY"))
                .singleElement()
                .returns(true, preset -> preset.includedInCurrentConfiguration());
    }

    private void pauseFirstLock(
            Long clubId, CountDownLatch enteringLock, CountDownLatch continuePreset) {
        AtomicBoolean first = new AtomicBoolean(true);

        doAnswer(
                        invocation -> {
                            if (first.compareAndSet(true, false)) {
                                enteringLock.countDown();

                                if (!continuePreset.await(5, TimeUnit.SECONDS)) {
                                    throw new IllegalStateException("동시 변경 확인 시간 초과");
                                }
                            }

                            // Spring Data exposes an abstract proxy method; keep the fixture on a
                            // real H2 row lock.
                            return entityManager
                                    .createQuery(
                                            "select c from Club c where c.clubId = :clubId",
                                            Club.class)
                                    .setParameter("clubId", clubId)
                                    .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                                    .getResultStream()
                                    .findFirst();
                        })
                .when(clubRepository)
                .findForUpdate(clubId);
    }

    private Long createClub(String userKey, String displayName, String clubName) {
        return clubService
                .createClub(
                        userKey,
                        displayName,
                        new CreateClubRequest(
                                clubName, "운영 프리셋 테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                .clubId();
    }

    private void seedPermissionCatalogs() {
        featurePermissionCatalogRepository.deleteAll();

        Map<String, String> featureByPermission =
                Map.ofEntries(
                        Map.entry("NOTICE_CREATE", "NOTICE"),
                        Map.entry("NOTICE_UPDATE_SELF", "NOTICE"),
                        Map.entry("NOTICE_DELETE_SELF", "NOTICE"),
                        Map.entry("SCHEDULE_CREATE", "SCHEDULE_MANAGE"),
                        Map.entry("SCHEDULE_UPDATE_SELF", "SCHEDULE_MANAGE"),
                        Map.entry("SCHEDULE_DELETE_SELF", "SCHEDULE_MANAGE"),
                        Map.entry("ATTENDANCE_MANAGE", "ATTENDANCE"),
                        Map.entry("POLL_CREATE", "POLL"),
                        Map.entry("POLL_UPDATE_SELF", "POLL"),
                        Map.entry("POLL_DELETE_SELF", "POLL"),
                        Map.entry("VOLUNTEER_VIEW", "VOLUNTEER_HOURS"),
                        Map.entry("VOLUNTEER_MANAGE", "VOLUNTEER_HOURS"),
                        Map.entry("TOURNAMENT_RECORD_CREATE", "TOURNAMENT_RECORD"),
                        Map.entry("TOURNAMENT_RECORD_UPDATE_SELF", "TOURNAMENT_RECORD"),
                        Map.entry("TOURNAMENT_RECORD_PIN", "TOURNAMENT_RECORD"),
                        Map.entry("TOURNAMENT_RECORD_REVIEW", "TOURNAMENT_RECORD"),
                        Map.entry("TOURNAMENT_RECORD_DELETE_ANY", "TOURNAMENT_RECORD"),
                        Map.entry("BRACKET_CREATE", "BRACKET"),
                        Map.entry("BRACKET_UPDATE_SELF", "BRACKET"),
                        Map.entry("BRACKET_REVIEW", "BRACKET"),
                        Map.entry("BRACKET_DELETE_ANY", "BRACKET"),
                        Map.entry("TODO_VIEW", "TODO"),
                        Map.entry("TODO_CREATE", "TODO"),
                        Map.entry("TODO_ASSIGN", "TODO"),
                        Map.entry("TODO_MANAGE_STATUS", "TODO"),
                        Map.entry("TODO_DELETE_ANY", "TODO"),
                        Map.entry("FINANCE_VIEW", "FINANCE"),
                        Map.entry("FINANCE_BILLING_ISSUE", "FINANCE"),
                        Map.entry("FINANCE_REQUEST_REVIEW", "FINANCE"),
                        Map.entry("FINANCE_EXPENSE_CREATE", "FINANCE"),
                        Map.entry("FINANCE_PAYMENT_UPDATE", "FINANCE"),
                        Map.entry("FINANCE_EXPORT", "FINANCE"),
                        Map.entry("FINANCE_PERIOD_CLOSE", "FINANCE"),
                        Map.entry("ROLE_MANAGEMENT_VIEW", "ROLE_MANAGEMENT"),
                        Map.entry("ROLE_MANAGEMENT_CREATE", "ROLE_MANAGEMENT"),
                        Map.entry("ROLE_MANAGEMENT_UPDATE", "ROLE_MANAGEMENT"),
                        Map.entry("ROLE_MANAGEMENT_DELETE", "ROLE_MANAGEMENT"),
                        Map.entry("ROLE_MANAGEMENT_ASSIGN", "ROLE_MANAGEMENT"),
                        Map.entry("HANDOVER_VIEW", "HANDOVER"),
                        Map.entry("HANDOVER_MANAGE", "HANDOVER"),
                        Map.entry("DECISION_VIEW", "DECISION_LOG"),
                        Map.entry("DECISION_MANAGE", "DECISION_LOG"));
        int sortOrder = 10;

        for (Map.Entry<String, String> entry : featureByPermission.entrySet()) {
            featurePermissionCatalogRepository.save(
                    FeaturePermissionCatalog.builder()
                            .permissionKey(entry.getKey())
                            .featureKey(entry.getValue())
                            .displayName(entry.getKey())
                            .description("테스트 권한")
                            .ownershipScope("CLUB")
                            .active(true)
                            .sortOrder(sortOrder++)
                            .build());
        }
    }
}
