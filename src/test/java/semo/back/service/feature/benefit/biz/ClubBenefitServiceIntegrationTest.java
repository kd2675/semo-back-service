package semo.back.service.feature.benefit.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.benefit.vo.BenefitContracts.*;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.profile.biz.ProfileUserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_benefit_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_benefit_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubBenefitServiceIntegrationTest {
    @Autowired ClubBenefitService service;
    @Autowired MembershipBenefitRepository benefits;
    @Autowired BenefitIssuanceRepository issuances;
    @Autowired BenefitEventRepository events;
    @MockitoSpyBean BenefitOperationRepository operations;
    @Autowired ClubService clubs;
    @Autowired ClubFeatureService features;
    @Autowired ProfileUserService users;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubPositionRepository positions;
    @Autowired ClubPositionPermissionRepository grants;
    @Autowired ClubMemberPositionRepository positionsAssigned;
    @Autowired ClubNotificationRepository notifications;
    @Autowired EntityManagerFactory entityManagerFactory;
    private Long clubId;
    private Long otherClubId;
    private String owner;
    private String member;
    private String other;
    private Long memberId;
    private Long otherId;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalog);
        owner = "benefit-owner-" + key();
        member = "benefit-member-" + key();
        other = "benefit-other-" + key();
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "회원 혜택 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        otherClubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "다른 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        enable(clubId, true);
        enable(otherClubId, true);
        memberId = addMember(member);
        otherId = addMember(other);
    }

    @AfterEach
    void clearRecords() {
        reset(operations);
        operations.deleteAll();
        events.deleteAll();
        issuances.deleteAll();
        benefits.deleteAll();
    }

    @Test
    void redeemedRightsContinueCountingAgainstLifetimeMemberLimit() {
        Long benefit = benefit(3, 1);
        Long issuance = issue(benefit, member);
        Event used = redeem(benefit, issuance);

        assertThat(used.toStatusCode()).isEqualTo("REDEEMED");
        assertThatThrownBy(() -> issue(benefit, member))
                .isInstanceOf(SemoException.ConflictException.class);

        Benefit result = detail(benefit, member, false).benefit();

        assertThat(result.committedQuantity()).isEqualTo(1);
        assertThat(result.redeemedCount()).isEqualTo(1);
        assertThat(result.myCommittedCount()).isEqualTo(1);
        assertThat(result.myRemainingCount()).isZero();
        assertThat(result.remainingQuantity()).isEqualTo(2);
    }

    @Test
    void cancelledUnusedRightsReturnBothQuotas_andReissuePreservesOriginalHistory() {
        Long benefit = benefit(1, 1);
        Long first = issue(benefit, member);

        cancel(benefit, member, first);

        assertThat(detail(benefit, member, false).benefit().committedQuantity()).isZero();

        Long next = issue(benefit, member);

        assertThat(next).isNotEqualTo(first);
        assertThat(issuances.findById(first).orElseThrow().getStatusCode()).isEqualTo("CANCELLED");
        assertThat(detail(benefit, member, false).issuances()).hasSize(2);
    }

    @Test
    void totalExhaustionAlsoSetsPersonalAvailableCountToZero() {
        Long benefit = benefit(1, 1);

        issue(benefit, member);

        Benefit publicView = detail(benefit, other, false).benefit();

        assertThat(publicView.remainingQuantity()).isZero();
        assertThat(publicView.myRemainingCount()).isZero();
        assertThat(publicView.myCommittedCount()).isZero();
        assertThat(publicView.allowedActions()).doesNotContain("ISSUE");
        assertThatThrownBy(() -> issue(benefit, other))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void concurrentLastUnitClaimsHaveOneWinner_andNoPartialIssue() throws Exception {
        Long benefit = benefit(1, 1);
        EventRequest first = body(benefit, "ISSUE", null, null, null),
                second = body(benefit, "ISSUE", null, null, "");

        assertThat(
                        concurrently(
                                () -> run(benefit, member, first),
                                () -> run(benefit, other, second)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(issuances.findAll()).hasSize(1);
        assertThat(issuances.countCommitted(benefit, null)).isEqualTo(1);
    }

    @Test
    void concurrentSameMemberClaimsCannotBypassPersonalLimit() throws Exception {
        Long benefit = benefit(2, 1);
        EventRequest first = body(benefit, "ISSUE", null, null, "첫 신청"),
                second = body(benefit, "ISSUE", null, null, "두번째 신청");

        assertThat(
                        concurrently(
                                () -> run(benefit, member, first),
                                () -> run(benefit, member, second)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThatThrownBy(() -> issue(benefit, member))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(issuances.countCommitted(benefit, memberId)).isEqualTo(1);
    }

    @Test
    void concurrentRedeemAndOwnerCancellationKeepStateAndQuotaConsistent() throws Exception {
        Long benefit = benefit(1, 1), issuance = issue(benefit, member);
        EventRequest redemption = body(benefit, "REDEEM", issuance, null, null),
                cancel = body(benefit, "CANCEL_ISSUANCE", issuance, null, "회원 취소");

        assertThat(
                        concurrently(
                                () -> run(benefit, owner, redemption),
                                () -> run(benefit, member, cancel)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        String state = issuances.findById(issuance).orElseThrow().getStatusCode();

        assertThat(state).isIn("REDEEMED", "CANCELLED");
        assertThat(issuances.countCommitted(benefit, memberId))
                .isEqualTo(state.equals("REDEEMED") ? 1 : 0);
    }

    @Test
    void pauseStopsNewClaimsButHonorsExistingRights_andMetadataEditPreservesPause() {
        Long benefit = benefit(2, 1);

        mutateBenefit(benefit, "PAUSE_ISSUANCE");
        service.saveBenefit(
                clubId,
                benefit,
                owner,
                metadata(today(), today().plusDays(20), 3, 1, version(benefit)));

        assertThat(detail(benefit, owner, true).benefit().statusCode()).isEqualTo("PAUSED");
        assertThatThrownBy(() -> issue(benefit, member))
                .isInstanceOf(SemoException.ConflictException.class);

        mutateBenefit(benefit, "RESUME_ISSUANCE");

        Long issuance = issue(benefit, member);

        mutateBenefit(benefit, "PAUSE_ISSUANCE");

        assertThat(detail(benefit, member, false).benefit().remainingQuantity()).isZero();
        assertThat(detail(benefit, member, false).benefit().myRemainingCount()).isZero();

        Event used = redeem(benefit, issuance);

        reverse(benefit, issuance, used.id());

        assertThat(issuances.findById(issuance).orElseThrow().getStatusCode()).isEqualTo("ISSUED");
        assertThat(detail(benefit, owner, true).issuances().getFirst().allowedActions())
                .contains("REDEEM");
    }

    @Test
    void periodIncludesBothBoundaryDates_andFutureOrExpiredClaimsAreRejected() {
        Long current =
                service.saveBenefit(clubId, null, owner, metadata(today(), today(), 2, 1, null))
                        .id();
        Long issuance = issue(current, member);

        redeem(current, issuance);

        Long future =
                service.saveBenefit(
                                clubId,
                                null,
                                owner,
                                metadata(today().plusDays(1), today().plusDays(2), 1, 1, null))
                        .id();

        assertThatThrownBy(() -> issue(future, member))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(future, member, false).benefit().myRemainingCount()).isZero();

        expired(current);

        assertThatThrownBy(() -> issue(current, other))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> mutateBenefit(current, "PAUSE_ISSUANCE"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void reverseKeepsOriginalRedemptionAndLinksImmutableSource_withoutRewritingIssueNote() {
        Long benefit = benefit(2, 1);
        EventRequest claim = body(benefit, "ISSUE", null, null, "개인 발급 요청 사유");
        Long issuance = run(benefit, member, claim).issuanceId();
        Event used = redeem(benefit, issuance);
        Event corrected = reverse(benefit, issuance, used.id());

        assertThat(corrected.sourceEventId()).isEqualTo(used.id());
        assertThat(corrected.toStatusCode()).isEqualTo("ISSUED");
        assertThat(events.findById(used.id()).orElseThrow().getToStatusCode())
                .isEqualTo("REDEEMED");
        assertThat(issuances.findById(issuance).orElseThrow().getNote()).isEqualTo(claim.note());
        assertThat(detail(benefit, member, false).issuances().getFirst().redemptionEventId())
                .isNull();
        assertThat(issuances.countCommitted(benefit, memberId)).isEqualTo(1);
    }

    @Test
    void staleRedemptionSourceCannotUndoLaterReRedemption_andExactOldReplayIsReadOnly() {
        Long benefit = benefit(1, 1), issuance = issue(benefit, member);
        Event first = redeem(benefit, issuance);
        EventRequest correction =
                body(benefit, "REVERSE_REDEMPTION", issuance, first.id(), "첫 사용 정정");
        Event original = run(benefit, owner, correction);
        Event second = redeem(benefit, issuance);

        assertThat(detail(benefit, owner, true).issuances().getFirst().redemptionEventId())
                .isEqualTo(second.id());
        assertThatThrownBy(() -> reverse(benefit, issuance, first.id()))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(run(benefit, owner, correction)).isEqualTo(original);
        assertThat(issuances.findById(issuance).orElseThrow().getStatusCode())
                .isEqualTo("REDEEMED");
        assertThat(reverse(benefit, issuance, second.id()).toStatusCode()).isEqualTo("ISSUED");
        assertThat(events.findAll())
                .filteredOn(row -> row.getActionCode().equals("REDEEM"))
                .hasSize(2);
    }

    @Test
    void concurrentCorrectionsCannotDuplicateQuotaOrCorrectionEvents() throws Exception {
        Long benefit = benefit(1, 1), issuance = issue(benefit, member);
        Event used = redeem(benefit, issuance);
        EventRequest first = body(benefit, "REVERSE_REDEMPTION", issuance, used.id(), "첫 정정"),
                second = body(benefit, "REVERSE_REDEMPTION", issuance, used.id(), "다른 정정");

        assertThat(
                        concurrently(
                                () -> run(benefit, owner, first),
                                () -> run(benefit, owner, second)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(events.findAll())
                .filteredOn(row -> row.getActionCode().equals("REVERSE_REDEMPTION"))
                .hasSize(1);
        assertThat(issuances.countCommitted(benefit, null)).isEqualTo(1);
    }

    @Test
    void correctionAfterPeriodEndsExpiresInsteadOfRestoringUsableRight() {
        Long benefit = benefit(2, 1), issuance = issue(benefit, member);
        Event used = redeem(benefit, issuance);

        expired(benefit);

        assertThat(reverse(benefit, issuance, used.id()).toStatusCode()).isEqualTo("EXPIRED");

        Benefit view = detail(benefit, member, false).benefit();

        assertThat(view.expiredCount()).isEqualTo(1);
        assertThat(view.committedQuantity()).isEqualTo(1);
        assertThat(view.myRemainingCount()).isZero();
        assertThat(detail(benefit, owner, true).issuances().getFirst().allowedActions()).isEmpty();
    }

    @Test
    void earlyClosedCorrectionCancelsQuota_butNeverReopensBenefit() {
        Long benefit = benefit(1, 1), issuance = issue(benefit, member);
        Event used = redeem(benefit, issuance);

        mutateBenefit(benefit, "CLOSE_BENEFIT");

        assertThat(reverse(benefit, issuance, used.id()).toStatusCode()).isEqualTo("CANCELLED");

        Benefit view = detail(benefit, member, false).benefit();

        assertThat(view.statusCode()).isEqualTo("CLOSED");
        assertThat(view.committedQuantity()).isZero();
        assertThat(view.myRemainingCount()).isZero();
        assertThatThrownBy(() -> issue(benefit, member))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> mutateBenefit(benefit, "RESUME_ISSUANCE"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void closedAndExpiredCorrectionUsesExpiryPrecedenceAndKeepsCommittedQuota() {
        Long benefit = benefit(1, 1), issuance = issue(benefit, member);
        Event used = redeem(benefit, issuance);

        mutateBenefit(benefit, "CLOSE_BENEFIT");
        expired(benefit);

        assertThat(reverse(benefit, issuance, used.id()).toStatusCode()).isEqualTo("EXPIRED");
        assertThat(issuances.countCommitted(benefit, null)).isEqualTo(1);
        assertThat(detail(benefit, member, false).benefit().statusCode()).isEqualTo("CLOSED");
    }

    @Test
    void reverseFailureRollsBackStatusVersionSourceEventAndQuota() {
        Long benefit = benefit(1, 1), issuance = issue(benefit, member);
        Event used = redeem(benefit, issuance);

        mutateBenefit(benefit, "CLOSE_BENEFIT");

        int version = version(benefit);
        long count = events.countByMembershipBenefitId(benefit);
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(BenefitOperation.class));

        assertThatThrownBy(() -> reverse(benefit, issuance, used.id()))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertThat(issuances.findById(issuance).orElseThrow().getStatusCode())
                .isEqualTo("REDEEMED");
        assertThat(issuances.countCommitted(benefit, null)).isEqualTo(1);
        assertThat(version(benefit)).isEqualTo(version);
        assertThat(events.countByMembershipBenefitId(benefit)).isEqualTo(count);
        assertThat(events.findLatestRedemption(issuance)).isEqualTo(used.id());
    }

    @Test
    void bulkExpiryClosesThirtyOneRightsWithSharedVersion_andPreservesLifetimeQuota() {
        Long benefit = benefit(100, 100);

        for (int i = 0; i < 31; i++) {
            issue(benefit, member);
        }

        expired(benefit);

        EventRequest expiry = body(benefit, "EXPIRE_ISSUANCES", null, null, "유효기간 만료 정리");
        Event original = run(benefit, owner, expiry);

        assertThat(original.fromStatusCode()).isEqualTo("ISSUED");
        assertThat(original.toStatusCode()).isEqualTo("EXPIRED");
        assertThat(original.version()).isEqualTo(32);
        assertThat(issuances.findAll())
                .hasSize(31)
                .allSatisfy(row -> assertThat(row.getStatusCode()).isEqualTo("EXPIRED"));
        assertThat(events.findAll())
                .filteredOn(row -> row.getActionCode().equals("EXPIRE_ISSUANCE"))
                .hasSize(31)
                .allSatisfy(row -> assertThat(row.getVersion()).isEqualTo(32));
        assertThat(issuances.countCommitted(benefit, memberId)).isEqualTo(31);
        assertThat(benefits.findById(benefit).orElseThrow().getStatusCode()).isEqualTo("ACTIVE");
        assertThat(run(benefit, owner, expiry)).isEqualTo(original);
        assertThat(events.countByMembershipBenefitId(benefit)).isEqualTo(64);
        assertThatThrownBy(() -> mutateBenefit(benefit, "EXPIRE_ISSUANCES"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void bulkExpiryFailureRollsBackEveryRightAndChildEvent() {
        Long benefit = benefit(2, 2);

        issue(benefit, member);
        issue(benefit, member);
        expired(benefit);

        int version = version(benefit);
        long count = events.countByMembershipBenefitId(benefit);
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(BenefitOperation.class));

        assertThatThrownBy(() -> mutateBenefit(benefit, "EXPIRE_ISSUANCES"))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertThat(issuances.findAll())
                .allSatisfy(row -> assertThat(row.getStatusCode()).isEqualTo("ISSUED"));
        assertThat(version(benefit)).isEqualTo(version);
        assertThat(events.countByMembershipBenefitId(benefit)).isEqualTo(count);
    }

    @Test
    void outstandingRightsBlockClosing_evenAfterPeriodUntilCleanedUp() {
        Long benefit = benefit(1, 1), issuance = issue(benefit, member);

        assertThatThrownBy(() -> mutateBenefit(benefit, "CLOSE_BENEFIT"))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> mutateBenefit(benefit, "EXPIRE_ISSUANCES"))
                .isInstanceOf(SemoException.ConflictException.class);

        expired(benefit);

        assertThatThrownBy(() -> mutateBenefit(benefit, "CLOSE_BENEFIT"))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> redeem(benefit, issuance))
                .isInstanceOf(SemoException.ConflictException.class);

        cancel(benefit, member, issuance);
        mutateBenefit(benefit, "CLOSE_BENEFIT");

        assertThat(benefits.findById(benefit).orElseThrow().getStatusCode()).isEqualTo("CLOSED");
    }

    @Test
    void inactiveBeneficiaryCannotRedeem_butOperatorCanCancelOrCorrectWithoutReactivation() {
        Long benefit = benefit(3, 2),
                pending = issue(benefit, member),
                usedIssuance = issue(benefit, member);
        Event used = redeem(benefit, usedIssuance);

        status(memberId, "DORMANT");

        assertThatThrownBy(() -> redeem(benefit, pending))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(benefit, owner, true).issuances())
                .allSatisfy(
                        row -> {
                            assertThat(row.memberActive()).isFalse();
                            assertThat(row.allowedActions()).doesNotContain("REDEEM");
                        });

        cancel(benefit, owner, pending);
        reverse(benefit, usedIssuance, used.id());
        cancel(benefit, owner, usedIssuance);

        assertThat(issuances.countCommitted(benefit, memberId)).isZero();
        assertThatThrownBy(() -> detail(benefit, member, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void privateIssuanceAndCorrectionEventsRemainOwnerOrOperatorOnly() {
        Long benefit = benefit(2, 1);
        Long issuance =
                run(benefit, member, body(benefit, "ISSUE", null, null, "회원의 비공개 요청")).issuanceId();
        Event used = redeem(benefit, issuance);

        reverse(benefit, issuance, used.id());

        Detail unrelated = detail(benefit, other, false);

        assertThat(unrelated.issuances()).isEmpty();
        assertThat(unrelated.events()).extracting(Event::actionCode).containsExactly("CREATE");
        assertThat(unrelated.events())
                .allSatisfy(
                        row -> {
                            assertThat(row.note()).isEmpty();
                            assertThat(row.actorName()).isEmpty();
                            assertThat(row.memberName()).isEmpty();
                        });
        assertThat(detail(benefit, member, false).events())
                .extracting(Event::actionCode)
                .contains("ISSUE", "REDEEM", "REVERSE_REDEMPTION");
        assertThat(notifications.findAll())
                .noneMatch(
                        row ->
                                row.getMessage().contains("비공개 요청")
                                        || row.getMessage().contains("정정 근거"));
        assertThat(notifications.findAll())
                .anyMatch(
                        row ->
                                row.getTargetPath()
                                        .contains(
                                                "benefitId="
                                                        + benefit
                                                        + "&issuanceId="
                                                        + issuance));
    }

    @Test
    void publicPauseAndBulkExpiryEventsSanitizeOperatorReasons() {
        Long benefit = benefit(2, 1);

        issue(benefit, member);
        mutateBenefit(benefit, "PAUSE_ISSUANCE");
        expired(benefit);
        mutateBenefit(benefit, "EXPIRE_ISSUANCES");

        Detail view = detail(benefit, other, false);

        assertThat(view.events())
                .extracting(Event::actionCode)
                .containsExactly("EXPIRE_ISSUANCES", "PAUSE_ISSUANCE", "CREATE");
        assertThat(view.events())
                .allSatisfy(
                        row -> {
                            assertThat(row.note()).isEmpty();
                            assertThat(row.actorName()).isEmpty();
                            assertThat(row.memberName()).isEmpty();
                        });
        assertThat(detail(benefit, member, false).events())
                .anyMatch(
                        row -> row.actionCode().equals("EXPIRE_ISSUANCE") && !row.note().isEmpty());
    }

    @Test
    void viewCapabilityAllowsAuditButNotActualUseOrCorrection() {
        Long benefit = benefit(2, 1), issuance = issue(benefit, member);

        grant(otherId, ClubCapability.BENEFIT_VIEW);

        assertThat(detail(benefit, other, true).issuances()).hasSize(1);
        assertThat(detail(benefit, other, true).issuances().getFirst().allowedActions()).isEmpty();
        assertThatThrownBy(() -> run(benefit, other, body(benefit, "REDEEM", issuance, null, null)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> cancel(benefit, other, issuance))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () ->
                                service.saveBenefit(
                                        clubId,
                                        null,
                                        other,
                                        metadata(today(), today().plusDays(10), 2, 1, null)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () -> run(benefit, member, body(benefit, "REDEEM", issuance, null, null)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void revokedManagerCannotSeeActorOnlyPrivateHistoryOrReplayOtherMembersUse() {
        Long benefit = benefit(2, 1), issuance = issue(benefit, member);
        Long permission = grant(otherId, ClubCapability.BENEFIT_MANAGE);
        EventRequest use = body(benefit, "REDEEM", issuance, null, "운영자가 남긴 비공개 근거");

        run(benefit, other, use);
        grants.deleteById(permission);

        assertThat(detail(benefit, other, false).issuances()).isEmpty();
        assertThat(detail(benefit, other, false).events())
                .extracting(Event::actionCode)
                .containsExactly("CREATE");
        assertThatThrownBy(() -> run(benefit, other, use))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.command(clubId, benefit, other, use, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void managementDowngradeToViewRetainsReadOnlyAudit_butRevokesCorrectionReplay() {
        Long benefit = benefit(2, 1), issuance = issue(benefit, member);
        Event used = redeem(benefit, issuance);

        grant(otherId, ClubCapability.BENEFIT_VIEW);

        Long permission = grant(otherId, ClubCapability.BENEFIT_MANAGE);
        EventRequest correction = body(benefit, "REVERSE_REDEMPTION", issuance, used.id(), "정정 근거");

        run(benefit, other, correction);
        grants.deleteById(permission);

        Detail view = detail(benefit, other, true);

        assertThat(view.canViewAdmin()).isTrue();
        assertThat(view.canManage()).isFalse();
        assertThat(view.issuances()).hasSize(1);
        assertThatThrownBy(() -> run(benefit, other, correction))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void exactOwnClaimReplayRemainsValidAfterAdminAccessLoss_onUserAliasOnly() {
        Long benefit = benefit(2, 1);
        Long permission = grant(memberId, ClubCapability.BENEFIT_VIEW);
        EventRequest claim = body(benefit, "ISSUE", null, null, null);
        Event original = service.command(clubId, benefit, member, claim, true);

        grants.deleteById(permission);

        assertThat(run(benefit, member, claim)).isEqualTo(original);
        assertThatThrownBy(() -> service.command(clubId, benefit, member, claim, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void concurrentExactClaimReplayConsumesOneQuota_andNormalizesOptionalNote() throws Exception {
        Long benefit = benefit(2, 1);
        EventRequest claim = body(benefit, "ISSUE", null, null, null);

        assertThat(
                        concurrently(
                                () -> run(benefit, member, claim),
                                () -> run(benefit, member, claim)))
                .containsExactly("OK", "OK");

        Event original = run(benefit, member, claim);
        EventRequest normalized =
                new EventRequest(
                        claim.operationKey().toUpperCase(),
                        " issue ",
                        claim.expectedVersion(),
                        null,
                        null,
                        "  ");

        assertThat(run(benefit, member, normalized)).isEqualTo(original);
        assertThat(issuances.findAll()).hasSize(1);
        assertThat(version(benefit)).isEqualTo(1);
        assertThat(events.countByMembershipBenefitId(benefit)).isEqualTo(2);
    }

    @Test
    void UUIDRejectsChangedActorPayloadOrBenefit_andOtherClubIsIndependent() {
        Long benefit = benefit(2, 1);
        EventRequest claim = body(benefit, "ISSUE", null, null, "요청");

        run(benefit, member, claim);

        assertThatThrownBy(() -> run(benefit, other, claim))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                run(
                                        benefit,
                                        member,
                                        new EventRequest(
                                                claim.operationKey(),
                                                "ISSUE",
                                                claim.expectedVersion(),
                                                null,
                                                null,
                                                "변경된 요청")))
                .isInstanceOf(SemoException.ConflictException.class);

        Long next = benefit(2, 1);

        assertThatThrownBy(() -> run(next, member, claim))
                .isInstanceOf(SemoException.ConflictException.class);

        Long foreign =
                service.saveBenefit(
                                otherClubId,
                                null,
                                owner,
                                metadata(today(), today().plusDays(10), 1, 1, null))
                        .id();

        assertThat(service.command(otherClubId, foreign, owner, claim, false).toStatusCode())
                .isEqualTo("ISSUED");
    }

    @Test
    void targetPrivacyAndForeignSourceChecksPrecedeStateValidation() {
        Long benefit = benefit(2, 1), issuance = issue(benefit, member);
        Event used = redeem(benefit, issuance);

        for (String action : List.of("REDEEM", "CANCEL_ISSUANCE", "REVERSE_REDEMPTION")) {
            assertThatThrownBy(
                            () ->
                                    run(
                                            benefit,
                                            other,
                                            body(
                                                    benefit,
                                                    action,
                                                    issuance,
                                                    action.equals("REVERSE_REDEMPTION")
                                                            ? used.id()
                                                            : null,
                                                    "처리")))
                    .isInstanceOf(SemoException.ResourceNotFoundException.class);
        }

        Long next = benefit(2, 1), anotherIssuance = issue(next, member);
        Event anotherUsed = redeem(next, anotherIssuance);

        assertThatThrownBy(() -> reverse(benefit, issuance, anotherUsed.id()))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> cancel(next, owner, issuance))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getDetail(otherClubId, benefit, owner, true, 0, 0, null))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getDetail(clubId, benefit, other, false, 0, 0, issuance))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void metadataFreezesAfterFirstIssuanceEvenIfCancelled_andStaleUpdateFails() {
        Long benefit = benefit(2, 1);

        service.saveBenefit(
                clubId, benefit, owner, metadata(today(), today().plusDays(15), 3, 1, 0));

        assertThatThrownBy(
                        () ->
                                service.saveBenefit(
                                        clubId,
                                        benefit,
                                        owner,
                                        metadata(today(), today().plusDays(20), 3, 1, 0)))
                .isInstanceOf(SemoException.ConflictException.class);

        Long issuance = issue(benefit, member);

        cancel(benefit, member, issuance);

        assertThatThrownBy(
                        () ->
                                service.saveBenefit(
                                        clubId,
                                        benefit,
                                        owner,
                                        metadata(
                                                today(),
                                                today().plusDays(20),
                                                3,
                                                1,
                                                version(benefit))))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(benefit, owner, true).benefit().allowedActions())
                .doesNotContain("UPDATE");
    }

    @Test
    void featureOffDeniesEveryReadWriteAndExactReplay_withoutLosingHistoricalRights() {
        Long benefit = benefit(1, 1);
        EventRequest claim = body(benefit, "ISSUE", null, null, null);

        run(benefit, member, claim);
        enable(clubId, false);

        assertThatThrownBy(() -> home(member, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> detail(benefit, owner, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> run(benefit, member, claim))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> benefit(1, 1))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, true);

        assertThat(detail(benefit, member, false).issuances())
                .singleElement()
                .satisfies(row -> assertThat(row.statusCode()).isEqualTo("ISSUED"));
    }

    @Test
    void userAndAdminQueueCountsSeparateValidRightsFromOverdueCleanup() {
        Long benefit = benefit(2, 1);

        issue(benefit, member);
        issue(benefit, other);
        mutateBenefit(benefit, "PAUSE_ISSUANCE");

        assertThat(home(member, false).pendingCount()).isEqualTo(1);
        assertThat(adminHome().pendingCount()).isEqualTo(2);

        expired(benefit);
        status(otherId, "LEFT");

        assertThat(home(member, false).pendingCount()).isZero();
        assertThat(home(member, false).overdueCount()).isZero();
        assertThat(adminHome().pendingCount()).isEqualTo(2);
        assertThat(adminHome().overdueCount()).isEqualTo(2);

        mutateBenefit(benefit, "EXPIRE_ISSUANCES");

        assertThat(adminHome().pendingCount()).isZero();
    }

    @Test
    void myOnlyKeepsCancelledHistory_andExcludesPureOperationalActions() {
        Long benefit = benefit(2, 1), issuance = issue(benefit, member);

        cancel(benefit, owner, issuance);

        assertThat(home(owner, true).benefits()).isEmpty();
        assertThat(home(member, true).benefits()).extracting(Benefit::id).containsExactly(benefit);
        assertThat(
                        service.getHome(
                                        clubId,
                                        member,
                                        false,
                                        0,
                                        "일치하지않는검색",
                                        "CLOSED",
                                        true,
                                        benefit)
                                .benefits())
                .extracting(Benefit::id)
                .containsExactly(benefit);
    }

    @Test
    void homeQueriesStayBoundedAcrossThirtyBenefits() {
        benefit(1, 1);

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.setStatisticsEnabled(true);

        try {
            statistics.clear();
            adminHome();

            long small = statistics.getPrepareStatementCount();

            for (int i = 0; i < 29; i++) {
                benefits.save(
                        MembershipBenefit.builder()
                                .clubId(clubId)
                                .title("혜택 " + i)
                                .description("설명")
                                .redemptionInstructions("사용 안내")
                                .startsOn(today())
                                .endsOn(today().plusDays(10))
                                .totalQuantity(1)
                                .perMemberLimit(1)
                                .statusCode("ACTIVE")
                                .build());
            }

            statistics.clear();

            Home result = adminHome();
            long large = statistics.getPrepareStatementCount();

            assertThat(result.benefits()).hasSize(30);
            assertThat(large).isLessThanOrEqualTo(small + 2);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void detailBatchesLatestRedemptionAndMemberStatus_asRowsGrowToThirty() {
        Long benefit = benefit(100, 100);
        Long first = issue(benefit, member);

        redeem(benefit, first);

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.setStatisticsEnabled(true);

        try {
            statistics.clear();
            detail(benefit, owner, true);

            long small = statistics.getPrepareStatementCount();

            for (int i = 0; i < 29; i++) {
                BenefitIssuance row =
                        issuances.save(
                                BenefitIssuance.builder()
                                        .clubId(clubId)
                                        .membershipBenefitId(benefit)
                                        .clubProfileId(memberId)
                                        .memberName("회원")
                                        .note("")
                                        .statusCode("REDEEMED")
                                        .build());

                events.save(
                        BenefitEvent.builder()
                                .clubId(clubId)
                                .membershipBenefitId(benefit)
                                .benefitIssuanceId(row.getBenefitIssuanceId())
                                .actionCode("REDEEM")
                                .fromStatusCode("ISSUED")
                                .toStatusCode("REDEEMED")
                                .note("")
                                .actorClubProfileId(memberId)
                                .beneficiaryClubProfileId(memberId)
                                .actorName("회원")
                                .memberName("회원")
                                .version(version(benefit))
                                .build());
            }

            statistics.clear();

            Detail result = detail(benefit, owner, true);
            long large = statistics.getPrepareStatementCount();

            assertThat(result.issuances())
                    .hasSize(30)
                    .allSatisfy(
                            row -> {
                                assertThat(row.redemptionEventId()).isNotNull();
                                assertThat(row.memberActive()).isTrue();
                            });
            assertThat(large).isLessThanOrEqualTo(small + 3);
            assertThat(service.getDetail(clubId, benefit, member, false, 99, 0, first).issuances())
                    .extracting(Issuance::id)
                    .containsExactly(first);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void dateAndQuantityValidationRejectsLenientOrOutOfRangeConditions() {
        for (BenefitRequest bad :
                List.of(
                        metadata(today(), today().plusDays(366), 1, 1, null),
                        metadata(today(), today().minusDays(1), 1, 1, null),
                        metadata(today().minusDays(3), today().minusDays(1), 1, 1, null),
                        metadata(today(), today(), 0, 1, null),
                        metadata(today(), today(), 1_000_001, 1, null),
                        metadata(today(), today(), 1, 2, null),
                        metadata(today(), today(), 200, 101, null),
                        dates("2028-02-30", "2028-03-01"),
                        dates("2028-01-01T00:00:00", "2028-01-02"),
                        dates("2101-01-01", "2101-01-02"),
                        dates("2028-1-1", "2028-01-02"))) {
            assertThatThrownBy(() -> service.saveBenefit(clubId, null, owner, bad))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        assertThat(
                        service.saveBenefit(
                                        clubId,
                                        null,
                                        owner,
                                        metadata(
                                                today().minusDays(1),
                                                today().plusDays(364),
                                                1,
                                                1,
                                                null))
                                .startsOn())
                .isEqualTo(today().minusDays(1));
    }

    @Test
    void optionalClaimAndUseNotesRemainOptional_butStateChangesRequireReasonAndExclusiveIds() {
        Long benefit = benefit(2, 1),
                issuance =
                        run(benefit, member, body(benefit, "ISSUE", null, null, null)).issuanceId();

        assertThat(run(benefit, owner, body(benefit, "REDEEM", issuance, null, "  ")).note())
                .isEmpty();

        for (EventRequest bad :
                List.of(
                        body(benefit, "ISSUE", issuance, null, ""),
                        body(benefit, "REDEEM", null, null, ""),
                        body(benefit, "REVERSE_REDEMPTION", issuance, null, "사유"),
                        body(benefit, "CANCEL_ISSUANCE", issuance, null, "  "),
                        body(benefit, "PAUSE_ISSUANCE", null, null, null),
                        body(benefit, "ISSUE", null, null, "가".repeat(1001)),
                        new EventRequest(key(), "ISSUE", null, null, null, null))) {
            assertThatThrownBy(() -> run(benefit, owner, bad))
                    .isInstanceOf(SemoException.ValidationException.class);
        }
    }

    @Test
    void selectedIdentifiersRejectNonPositiveInputButMissingPositiveTargetsRemain404() {
        Long benefit = benefit(1, 1);

        for (Long invalid : List.of(0L, -1L)) {
            assertThatThrownBy(
                            () ->
                                    service.getHome(
                                            clubId, member, false, 0, "", "ALL", false, invalid))
                    .isInstanceOf(SemoException.ValidationException.class);
            assertThatThrownBy(
                            () -> service.getDetail(clubId, benefit, member, false, 0, 0, invalid))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        assertThatThrownBy(
                        () ->
                                service.getHome(
                                        clubId, member, false, 0, "", "ALL", false, Long.MAX_VALUE))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.getDetail(
                                        clubId, benefit, member, false, 0, 0, Long.MAX_VALUE))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    private LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Seoul"));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul")).truncatedTo(ChronoUnit.SECONDS);
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private BenefitRequest metadata(
            LocalDate start, LocalDate end, int total, int perMember, Integer version) {
        return new BenefitRequest(
                "회원 혜택",
                "모임 회원에게 제공하는 이용 기회",
                "현장에서 회원과 발급 내역을 확인해주세요.",
                start.toString(),
                end.toString(),
                total,
                perMember,
                version);
    }

    private BenefitRequest dates(String start, String end) {
        return new BenefitRequest("회원 혜택", "설명", "사용 안내", start, end, 1, 1, null);
    }

    private Long benefit(int total, int perMember) {
        return service.saveBenefit(
                        clubId,
                        null,
                        owner,
                        metadata(today(), today().plusDays(10), total, perMember, null))
                .id();
    }

    private int version(Long benefit) {
        return benefits.findById(benefit).orElseThrow().getVersion();
    }

    private EventRequest body(
            Long benefit, String action, Long issuance, Long source, String note) {
        return new EventRequest(key(), action, version(benefit), issuance, source, note);
    }

    private Event run(Long benefit, String actor, EventRequest body) {
        return service.command(clubId, benefit, actor, body, false);
    }

    private Long issue(Long benefit, String actor) {
        return run(benefit, actor, body(benefit, "ISSUE", null, null, null)).issuanceId();
    }

    private Event redeem(Long benefit, Long issuance) {
        return run(benefit, owner, body(benefit, "REDEEM", issuance, null, null));
    }

    private Event reverse(Long benefit, Long issuance, Long source) {
        return run(
                benefit, owner, body(benefit, "REVERSE_REDEMPTION", issuance, source, "사용 정정 근거"));
    }

    private void cancel(Long benefit, String actor, Long issuance) {
        run(benefit, actor, body(benefit, "CANCEL_ISSUANCE", issuance, null, "발급 취소 근거"));
    }

    private void mutateBenefit(Long benefit, String action) {
        run(benefit, owner, body(benefit, action, null, null, "운영 처리 사유"));
    }

    private Detail detail(Long benefit, String actor, boolean admin) {
        return service.getDetail(clubId, benefit, actor, admin, 0, 0, null);
    }

    private Home home(String actor, boolean myOnly) {
        return service.getHome(clubId, actor, false, 0, "", "ALL", myOnly, null);
    }

    private Home adminHome() {
        return service.getHome(clubId, owner, true, 0, "", "ALL", false, null);
    }

    private void expired(Long benefitId) {
        MembershipBenefit row = benefits.findById(benefitId).orElseThrow();

        ReflectionTestUtils.setField(row, "startsOn", today().minusDays(10));
        ReflectionTestUtils.setField(row, "endsOn", today().minusDays(1));
        benefits.save(row);
    }

    private void enable(Long id, boolean enabled) {
        features.updateClubFeatures(
                id,
                owner,
                new UpdateClubFeaturesRequest(enabled ? List.of("MEMBERSHIP_BENEFIT") : List.of()));
    }

    private Long addMember(String user) {
        Long profileId = users.resolveProfileId(user, user);
        ClubMember member =
                members.save(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(profileId)
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(now())
                                .build());

        return profiles.save(
                        ClubProfile.builder()
                                .clubMemberId(member.getClubMemberId())
                                .displayName(user.equals(other) ? "다른 회원" : "발급 회원")
                                .build())
                .getClubProfileId();
    }

    private void status(Long id, String status) {
        ClubMember row =
                members.findById(profiles.findById(id).orElseThrow().getClubMemberId())
                        .orElseThrow();

        row.updateMembershipStatus(status);
        members.save(row);
    }

    private Long grant(Long profileId, ClubCapability capability) {
        Long position =
                positions
                        .save(
                                ClubPosition.builder()
                                        .clubId(clubId)
                                        .positionCode(key())
                                        .displayName("혜택 담당자")
                                        .active(true)
                                        .build())
                        .getClubPositionId();
        Long permission =
                grants.save(
                                ClubPositionPermission.builder()
                                        .clubPositionId(position)
                                        .permissionKey(capability.permissionKey())
                                        .build())
                        .getClubPositionPermissionId();

        positionsAssigned.save(
                ClubMemberPosition.builder()
                        .clubMemberId(profiles.findById(profileId).orElseThrow().getClubMemberId())
                        .clubPositionId(position)
                        .assignedAt(now())
                        .build());

        return permission;
    }

    private List<String> concurrently(Supplier<?> first, Supplier<?> second) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            java.util.function.Function<Supplier<?>, Callable<String>> task =
                    action ->
                            () -> {
                                ready.countDown();

                                if (!start.await(5, TimeUnit.SECONDS)) {
                                    throw new IllegalStateException("준비 시간 초과");
                                }

                                try {
                                    action.get();

                                    return "OK";
                                } catch (SemoException.ConflictException expected) {
                                    return "CONFLICT";
                                } catch (SemoException.ResourceNotFoundException expected) {
                                    return "NOT_FOUND";
                                }
                            };
            Future<String> one = executor.submit(task.apply(first));
            Future<String> two = executor.submit(task.apply(second));

            if (!ready.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("준비 시간 초과");
            }

            start.countDown();

            return List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS));
        }
    }
}
