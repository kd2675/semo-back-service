package semo.back.service.feature.rule.biz;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.rule.vo.RuleDtos;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.publiccontent.biz.ClubPublicContentService;
import semo.back.service.feature.position.biz.ClubCapability;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:club_rules_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:club_rules_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "logging.level.org.hibernate.SQL=WARN",
            "spring.jpa.show-sql=false"
        })
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClubRuleServiceTest {
    @Autowired ClubRuleService service;
    @Autowired ClubRuleRepository rules;
    @Autowired ClubRuleVersionRepository versions;
    @Autowired ClubRuleAcknowledgementRepository acknowledgements;
    @Autowired ClubRepository clubs;
    @Autowired ProfileUserRepository users;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubFeatureRepository activations;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ClubAccessResolver access;
    @Autowired ClubPublicContentService feed;
    @Autowired ClubNotificationRepository notifications;
    @Autowired ClubPositionRepository positions;
    @Autowired ClubMemberPositionRepository assignments;
    @Autowired ClubPositionPermissionRepository grants;
    @Autowired org.springframework.web.context.WebApplicationContext webContext;

    @Autowired
    org.springframework.boot.web.servlet.FilterRegistrationBean<
                    auth.common.core.context.RequirePrincipalRoleFilter>
            principalFilter;

    String owner, alice, bob;
    Long clubId;

    LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Seoul"));
    }

    @BeforeEach
    void setup() {
        seedFeatureCatalogs(catalog);

        String suffix = UUID.randomUUID().toString();

        owner = "owner-" + suffix;
        alice = "alice-" + suffix;
        bob = "bob-" + suffix;
        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("회칙 테스트")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .active(true)
                                        .build())
                        .getClubId();
        member(owner, "OWNER");
        member(alice, "MEMBER");
        member(bob, "MEMBER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("CLUB_RULES")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
    }

    @Test
    void draft_member_cannotReadOrSearchPrivateText() {
        var draft = create(today());

        assertThatThrownBy(() -> service.detail(clubId, alice, draft.ruleId(), false, null, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(service.list(clubId, alice, false, "ALL", "회칙", 0).items()).isEmpty();
    }

    @Test
    void publish_thenEdit_keepsPublishedTextAndConfirmation() {
        var first = published(today());

        service.acknowledge(clubId, alice, first.ruleId(), 1);
        edit(first, today(), "비공개 개정안");

        var visible = service.detail(clubId, alice, first.ruleId(), false, null, 0);

        assertThat(visible.selected().content()).isEqualTo("회원 자격과 회비 기준");
        assertThat(visible.draft()).isNull();
        assertThat(visible.selected().acknowledgedAt()).isNotNull();
        assertThat(service.list(clubId, alice, false, "ALL", "비공개", 0).items()).isEmpty();
    }

    @Test
    void republish_sameDay_requiresNewConfirmationAndKeepsOldProof() {
        var first = published(today());

        service.acknowledge(clubId, alice, first.ruleId(), 1);

        var draft = edit(first, today(), "개정 회칙");
        var second = publish(draft);

        assertThat(
                        service.detail(clubId, alice, first.ruleId(), false, null, 0)
                                .selected()
                                .acknowledgedAt())
                .isNull();
        assertThat(
                        service.detail(clubId, alice, first.ruleId(), false, 1, 0)
                                .selected()
                                .acknowledgedAt())
                .isNotNull();
        assertThat(second.current().versionNumber()).isEqualTo(2);
        assertThat(versions.countPending(clubId, profile(alice), today())).isEqualTo(1);
    }

    @Test
    void acknowledge_repeatedRequest_keepsOriginalTimestamp() {
        var rule = published(today());
        var first =
                service.acknowledge(clubId, alice, rule.ruleId(), 1).selected().acknowledgedAt();

        assertThat(service.acknowledge(clubId, alice, rule.ruleId(), 1).selected().acknowledgedAt())
                .isEqualTo(first);
        assertThat(
                        acknowledgements.findByRuleVersionIdAndClubProfileId(
                                versionId(rule.ruleId(), 1), profile(alice)))
                .isPresent();
    }

    @Test
    void acknowledge_oldVersionAfterRepublish_rejects() {
        var rule = published(today());

        publish(edit(rule, today(), "새 회칙"));

        assertThatThrownBy(() -> service.acknowledge(clubId, alice, rule.ruleId(), 1))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void futurePublication_keepsCurrentAndShowsAnnouncement() {
        var rule = published(today());
        var next = publish(edit(rule, today().plusDays(3), "시행 예정 회칙"));
        var detail = service.detail(clubId, alice, rule.ruleId(), false, null, 0);

        assertThat(detail.current().versionNumber()).isEqualTo(1);
        assertThat(detail.scheduled().status()).isEqualTo("SCHEDULED");
        assertThatThrownBy(() -> service.acknowledge(clubId, alice, rule.ruleId(), 2))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(next.scheduled().effectiveDate()).isEqualTo(today().plusDays(3));
    }

    @Test
    void futureCancellation_keepsContentAndReasonAndCurrent() {
        var rule = published(today());
        var next = publish(edit(rule, today().plusDays(3), "예약 회칙"));
        var cancelled =
                service.cancel(
                        clubId,
                        owner,
                        rule.ruleId(),
                        2,
                        new RuleDtos.ActionRequest(next.revision(), "회의에서 재검토"));

        assertThat(cancelled.selected())
                .extracting(
                        RuleDtos.Version::status,
                        RuleDtos.Version::cancelReason,
                        RuleDtos.Version::title)
                .containsExactly("CANCELLED", "회의에서 재검토", "예약 회칙");
        assertThat(cancelled.current().versionNumber()).isEqualTo(1);
        assertThat(cancelled.scheduled()).isNull();
        assertThat(cancelled.revision()).isGreaterThan(next.revision());
    }

    @Test
    void activeVersion_cancelRejected() {
        var rule = published(today());

        assertThatThrownBy(
                        () ->
                                service.cancel(
                                        clubId,
                                        owner,
                                        rule.ruleId(),
                                        1,
                                        new RuleDtos.ActionRequest(rule.revision(), "취소")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void scheduledVersion_secondScheduleRejected() {
        var rule = published(today().plusDays(2));
        var edit = edit(rule, today().plusDays(5), "중복 예약");

        assertThatThrownBy(() -> publish(edit)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void archive_preservesHistoryAndStopsAcknowledgement() {
        var rule = published(today());

        service.acknowledge(clubId, alice, rule.ruleId(), 1);
        service.archive(
                clubId,
                owner,
                rule.ruleId(),
                new RuleDtos.ActionRequest(rule.revision(), "새 통합 회칙으로 대체"));

        var detail = service.detail(clubId, alice, rule.ruleId(), false, 1, 0);

        assertThat(detail.selected().status()).isEqualTo("ARCHIVED");
        assertThat(detail.selected().acknowledgedAt()).isNotNull();
        assertThat(versions.countPending(clubId, profile(bob), today())).isZero();
        assertThatThrownBy(() -> service.acknowledge(clubId, bob, rule.ruleId(), 1))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void pastEffectiveDate_cannotPublish() {
        var rule = create(today().minusDays(1));

        assertThatThrownBy(() -> publish(rule))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void staleRevision_cannotOverwrite() {
        var rule = create(today());

        edit(rule, today(), "새 초안");

        assertThatThrownBy(() -> edit(rule, today(), "낡은 초안"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void creationRetry_doesNotCreateDuplicate() {
        var draft = draft(today(), null, "모임 회칙");

        assertThat(service.create(clubId, owner, draft).ruleId())
                .isEqualTo(service.create(clubId, owner, draft).ruleId());
    }

    @Test
    void member_cannotReadConfirmationRosterOrManage() {
        var rule = published(today());

        assertThatThrownBy(
                        () ->
                                service.acknowledgements(
                                        clubId, alice, rule.ruleId(), 1, false, false, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.create(clubId, alice, draft(today(), null, "침입")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void delegatedViewer_canReadButNotEdit() {
        var rule = published(today());

        grant(alice, ClubCapability.RULE_VIEW);

        assertThat(service.detail(clubId, alice, rule.ruleId(), true, null, 0).canManage())
                .isFalse();
        assertThatThrownBy(
                        () ->
                                service.edit(
                                        clubId,
                                        alice,
                                        rule.ruleId(),
                                        draft(today(), rule.revision(), "수정")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void newMember_isIncludedWithoutRepublishing() {
        var rule = published(today());
        String newcomer = "new-" + UUID.randomUUID();

        member(newcomer, "MEMBER");

        assertThat(versions.countPending(clubId, profile(newcomer), today())).isEqualTo(1);
        assertThat(
                        service.acknowledgements(clubId, owner, rule.ruleId(), 1, false, true, 0)
                                .activeMembers())
                .isEqualTo(4);
    }

    @Test
    void inactiveMember_doesNotEraseHistoricalConfirmation() {
        var rule = published(today());

        service.acknowledge(clubId, alice, rule.ruleId(), 1);

        var membership = access.requireActiveMember(clubId, alice).membership();

        membership.updateMembershipStatus("INACTIVE");
        members.flush();

        assertThat(
                        service.acknowledgements(clubId, owner, rule.ruleId(), 1, true, false, 0)
                                .items())
                .hasSize(1);
        assertThat(
                        service.acknowledgements(clubId, owner, rule.ruleId(), 1, false, false, 0)
                                .confirmedActiveMembers())
                .isZero();
    }

    @Test
    void featureOff_blocksReadAndKeepsRecords() {
        var rule = published(today());
        var activation = activations.findByClubIdAndFeatureKey(clubId, "CLUB_RULES").orElseThrow();

        activations.delete(activation);
        activations.flush();

        assertThatThrownBy(() -> service.detail(clubId, alice, rule.ruleId(), false, null, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(versions.findByRuleIdAndClubIdAndVersionNumber(rule.ruleId(), clubId, 1))
                .isPresent();
    }

    @Test
    void anotherClub_cannotReadRuleOrPublication() {
        var rule = published(today());
        Long originalId = clubId;
        Long v = versionId(rule.ruleId(), 1);

        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("다른 모임")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .active(true)
                                        .build())
                        .getClubId();
        member(alice, "OWNER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("CLUB_RULES")
                        .enabled(true)
                        .sortOrder(0)
                        .build());

        assertThatThrownBy(() -> service.detail(clubId, alice, rule.ruleId(), false, null, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.publication(clubId, alice, v))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        clubId = originalId;
    }

    @Test
    void publishedVersions_feedExcludesDraftAndPrivateAcknowledgements() {
        var rule = published(today());

        edit(rule, today(), "비공개 초안");
        service.acknowledge(clubId, alice, rule.ruleId(), 1);

        var items = feed.board(clubId, alice, "CLUB_RULES", "", 0).items();

        assertThat(items).hasSize(1);
        assertThat(items.getFirst().title()).isEqualTo("모임 회칙");
        assertThat(feed.board(clubId, alice, "CLUB_RULES", "비공개", 0).items()).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentPublish_createsOneVersion() throws Exception {
        var rule = create(today());
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<String> work =
                    () -> {
                        start.await(5, TimeUnit.SECONDS);

                        try {
                            publish(rule);

                            return "OK";
                        } catch (SemoException.ConflictException conflict) {
                            return "CONFLICT";
                        }
                    };
            var first = executor.submit(work);
            var second = executor.submit(work);

            start.countDown();

            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", "CONFLICT");
        }
    }

    @Test
    void http_memberFlow_returnsPublishedContentAndRecordsOnlyOwnConfirmation() throws Exception {
        var rule = published(today());
        var mvc = mvc();

        mvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                                        "/api/semo/v1/clubs/"
                                                + clubId
                                                + "/more/rules/"
                                                + rule.ruleId())
                                .header("X-User-Key", alice)
                                .header("X-User-Role", "USER"))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isOk())
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                                        "$.data.selected.versionNumber")
                                .value(1))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                                        "$.data.draft")
                                .doesNotExist());
        mvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                        "/api/semo/v1/clubs/"
                                                + clubId
                                                + "/more/rules/"
                                                + rule.ruleId()
                                                + "/acknowledgements")
                                .header("X-User-Key", alice)
                                .header("X-User-Role", "USER")
                                .contentType("application/json")
                                .content("{\"versionNumber\":1}"))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isOk());

        assertThat(
                        acknowledgements.findByRuleVersionIdAndClubProfileId(
                                versionId(rule.ruleId(), 1), profile(bob)))
                .isEmpty();
    }

    @Test
    void http_memberCannotAccessOperatorRoster() throws Exception {
        var rule = published(today());

        mvc().perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                                        "/api/semo/v1/clubs/"
                                                + clubId
                                                + "/admin/more/rules/"
                                                + rule.ruleId()
                                                + "/versions/1/acknowledgements")
                                .header("X-User-Key", alice)
                                .header("X-User-Role", "USER"))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isForbidden());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(
            strings = {"0", "-1", "null", "1.5", "\"1\"", "true", "2147483648"})
    void http_invalidVersionToken_rejected(String token) throws Exception {
        var rule = published(today());

        mvc().perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                        "/api/semo/v1/clubs/"
                                                + clubId
                                                + "/more/rules/"
                                                + rule.ruleId()
                                                + "/acknowledgements")
                                .header("X-User-Key", alice)
                                .header("X-User-Role", "USER")
                                .contentType("application/json")
                                .content("{\"versionNumber\":" + token + "}"))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isBadRequest());
    }

    @Test
    void http_missingAuthentication_rejected() throws Exception {
        mvc().perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                                "/api/semo/v1/clubs/" + clubId + "/more/rules"))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isUnauthorized());
    }

    private org.springframework.test.web.servlet.MockMvc mvc() {
        return org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(
                        webContext)
                .addFilters(principalFilter.getFilter())
                .build();
    }

    private RuleDtos.DraftRequest draft(LocalDate date, Long revision, String title) {
        return new RuleDtos.DraftRequest(
                title,
                "회원 자격과 회비 기준",
                "총회 결정에 따라 제정",
                date,
                true,
                revision,
                UUID.randomUUID().toString());
    }

    private RuleDtos.Detail create(LocalDate date) {
        return service.create(clubId, owner, draft(date, null, "모임 회칙"));
    }

    private RuleDtos.Detail published(LocalDate date) {
        return publish(create(date));
    }

    private RuleDtos.Detail publish(RuleDtos.Detail r) {
        return service.publish(
                clubId, owner, r.ruleId(), new RuleDtos.ActionRequest(r.revision(), null));
    }

    private RuleDtos.Detail edit(RuleDtos.Detail r, LocalDate date, String title) {
        return service.edit(clubId, owner, r.ruleId(), draft(date, r.revision(), title));
    }

    private Long profile(String key) {
        return access.requireActiveMember(clubId, key).clubProfile().getClubProfileId();
    }

    private Long versionId(Long id, int number) {
        return versions.findByRuleIdAndClubIdAndVersionNumber(id, clubId, number)
                .orElseThrow()
                .getRuleVersionId();
    }

    private void member(String key, String role) {
        var user =
                users.findByUserKey(key)
                        .orElseGet(
                                () ->
                                        users.saveAndFlush(
                                                ProfileUser.builder()
                                                        .userKey(key)
                                                        .displayName(key)
                                                        .build()));
        var member =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(user.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        profiles.saveAndFlush(
                ClubProfile.builder()
                        .clubMemberId(member.getClubMemberId())
                        .displayName(key)
                        .build());
    }

    private void grant(String key, ClubCapability capability) {
        var member = access.requireActiveMember(clubId, key).membership();
        var position =
                positions.saveAndFlush(
                        ClubPosition.builder()
                                .clubId(clubId)
                                .positionCode(UUID.randomUUID().toString())
                                .displayName("회칙 담당")
                                .active(true)
                                .build());

        grants.saveAndFlush(
                ClubPositionPermission.builder()
                        .clubPositionId(position.getClubPositionId())
                        .permissionKey(capability.name())
                        .build());
        assignments.saveAndFlush(
                ClubMemberPosition.builder()
                        .clubMemberId(member.getClubMemberId())
                        .clubPositionId(position.getClubPositionId())
                        .build());
    }
}
