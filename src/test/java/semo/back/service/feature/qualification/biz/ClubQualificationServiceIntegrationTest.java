package semo.back.service.feature.qualification.biz;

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
import semo.back.service.feature.qualification.vo.QualificationContracts.*;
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
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_qualification_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_qualification_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubQualificationServiceIntegrationTest {
    @Autowired ClubQualificationService service;
    @Autowired QualificationClaimRepository claims;
    @Autowired QualificationEventRepository events;
    @Autowired QualificationTypeRepository types;
    @Autowired QualificationCriterionRepository criteria;
    @MockitoSpyBean QualificationOperationRepository operations;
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
        owner = "qualification-owner-" + key();
        member = "qualification-member-" + key();
        other = "qualification-other-" + key();
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "활동 인정 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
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
        claims.deleteAll();
        criteria.deleteAll();
        types.deleteAll();
    }

    @Test
    void newDraftMustExplicitlyAdoptLatestCriteriaButSubmittedSnapshotRemainsReviewable() {
        Type type = type(90);
        Claim draft = draft(member, type, null);
        Type second = change(type, 30, true, "기준 2");

        assertThatThrownBy(() -> submit(draft.id(), member))
                .isInstanceOf(SemoException.ConflictException.class);

        Claim updated =
                service.saveClaim(
                        clubId,
                        draft.id(),
                        member,
                        proof(second, null, draft.version(), "새 기준 증빙"),
                        false);
        Event submission = submit(updated.id(), member);
        Type third = change(second, null, true, "영구 기준 3");
        Event accepted = approve(updated.id(), submission.id());

        assertThat(accepted.validityDays()).isEqualTo(30);
        assertThat(accepted.validUntil()).isEqualTo(today().plusDays(29));
        assertThat(accepted.criterionId()).isEqualTo(second.currentCriterionId());

        Detail detail = detail(draft.id(), owner, true);

        assertThat(detail.claim().criteriaChanged()).isTrue();
        assertThat(detail.currentCriterion().id()).isEqualTo(third.currentCriterionId());
        assertThat(
                        detail.events().stream()
                                .filter(e -> e.actionCode().equals("CREATE_CLAIM"))
                                .findFirst()
                                .orElseThrow()
                                .criterionId())
                .isEqualTo(type.currentCriterionId());
        assertThat(detail.criterion().criteriaText()).isEqualTo("기준 2");
    }

    @Test
    void returnedEvidenceAndNewCriteriaDoNotRewriteOriginalSubmissionAndOldReviewSourceConflicts() {
        Type type = type(60);
        Claim draft = draft(member, type, null);
        Event original = submit(draft.id(), member);

        run(draft.id(), owner, action(draft.id(), "RETURN", original.id()));

        Type revised = change(type, 20, true, "개정 기준");

        service.saveClaim(
                clubId,
                draft.id(),
                member,
                proof(revised, null, version(draft.id()), "수정 증빙"),
                false);

        Event second = submit(draft.id(), member);

        assertThatThrownBy(() -> approve(draft.id(), original.id()))
                .isInstanceOf(SemoException.ConflictException.class);

        Event approved = approve(draft.id(), second.id());

        assertThat(approved.evidenceText()).isEqualTo("수정 증빙");
        assertThat(approved.validityDays()).isEqualTo(20);

        QualificationEvent stored = events.findById(original.id()).orElseThrow();

        assertThat(stored.getEvidenceText()).isEqualTo("활동 완료 증빙");
        assertThat(stored.getValidityDays()).isEqualTo(60);
    }

    @Test
    void permanentRecognitionCannotRenewAndRevokedHeadCanOnlyStartIndependentReapplication() {
        Type type = type(null);
        Event original = recognized(member, type, null);

        assertThat(original.validUntil()).isNull();
        assertThat(typeDetail(type.id(), member).canApply()).isFalse();
        assertThat(recognitions(member, false).recognitions().getFirst().renewalEligible())
                .isFalse();
        assertThat(home(member, false).pendingCount()).isZero();
        assertThatThrownBy(() -> draft(member, type, original.claimId()))
                .isInstanceOf(SemoException.ConflictException.class);

        run(original.claimId(), member, action(original.claimId(), "REVOKE", original.id()));

        TypeDetail next = typeDetail(type.id(), member);

        assertThat(next.currentRecognition()).isNull();
        assertThat(next.applicationKind()).isEqualTo("REAPPLICATION");
        assertThat(next.previousClaimId()).isEqualTo(original.claimId());

        Claim reapplication = draft(member, type, original.claimId());
        Event approved = approve(reapplication.id(), submit(reapplication.id(), member).id());

        assertThat(approved.applicationKind()).isEqualTo("REAPPLICATION");
        assertThat(approved.previousClaimId()).isEqualTo(original.claimId());
        assertThat(claims.findById(original.claimId()).orElseThrow().getStatusCode())
                .isEqualTo("REVOKED");
        assertThat(recognitions(member, false).recognitions())
                .extracting(Recognition::claimId)
                .containsExactly(reapplication.id());
    }

    @Test
    void inclusiveExpiryIsDerivedWithoutMutatingRecognitionAndPausedTypesKeepExistingEffect() {
        Type type = type(1);
        Event original = recognized(member, type, null);
        long history = events.count();

        assertThat(original.validUntil()).isEqualTo(today());
        assertThat(recognitions(member, false).recognitions().getFirst().effectCode())
                .isEqualTo("VALID");
        assertThat(home(member, false).overdueCount()).isZero();

        term(original.claimId(), today().minusDays(1));

        assertThat(recognitions(member, false).recognitions().getFirst().effectCode())
                .isEqualTo("EXPIRED");
        assertThat(claims.findById(original.claimId()).orElseThrow().getStatusCode())
                .isEqualTo("APPROVED");
        assertThat(events.count()).isEqualTo(history);
        assertThat(home(member, false).pendingCount()).isEqualTo(1);
        assertThat(home(member, false).overdueCount()).isEqualTo(1);

        change(type, 1, false, type.criteriaText());

        assertThat(home(member, false).pendingCount()).isZero();
        assertThat(home(member, false).overdueCount()).isZero();
        assertThat(recognitions(member, false).recognitions()).hasSize(1);
        assertThat(typeDetail(type.id(), member).currentRecognition().effectCode())
                .isEqualTo("EXPIRED");
    }

    @Test
    void renewalWindowThirtyDaysAndOngoingApplicationKeepOldEffectWithoutDuplicateMoreTasks() {
        Type type = type(365);
        Event old = recognized(member, type, null);

        term(old.claimId(), today().plusDays(31));

        assertThatThrownBy(() -> draft(member, type, old.claimId()))
                .isInstanceOf(SemoException.ConflictException.class);

        term(old.claimId(), today().plusDays(30));

        assertThat(typeDetail(type.id(), member).canApply()).isTrue();
        assertThat(home(member, false).pendingCount()).isEqualTo(1);

        Claim renewal = draft(member, type, old.claimId());
        TypeDetail during = typeDetail(type.id(), member);

        assertThat(during.currentRecognition().claimId()).isEqualTo(old.claimId());
        assertThat(during.currentRecognition().effectCode()).isEqualTo("VALID");
        assertThat(during.ongoingClaim().id()).isEqualTo(renewal.id());
        assertThat(home(member, false).pendingCount()).isEqualTo(1);

        Event submission = submit(renewal.id(), member);

        assertThat(home(member, false).pendingCount()).isZero();
        assertThat(recognitions(member, false).recognitions().getFirst().ongoingStatusCode())
                .isEqualTo("SUBMITTED");

        Event accepted = approve(renewal.id(), submission.id());

        assertThat(accepted.validFrom()).isEqualTo(today());
        assertThat(accepted.validUntil()).isEqualTo(today().plusDays(364));
        assertThat(claims.findById(old.claimId()).orElseThrow().getStatusCode())
                .isEqualTo("SUPERSEDED");
        assertThat(version(old.claimId())).isEqualTo(3);

        Event replaced = detail(old.claimId(), member, false).events().getFirst();

        assertThat(replaced.actionCode()).isEqualTo("SUPERSEDE");
        assertThat(replaced.sourceEventId()).isEqualTo(old.id());
        assertThat(replaced.validUntil()).isEqualTo(today().plusDays(30));
        assertThat(accepted.previousClaimId()).isEqualTo(old.claimId());
    }

    @Test
    void revokingReplacementNeverRestoresItsSupersededAncestorAndRequiresLatestParent() {
        Type type = type(30);
        Event old = recognized(member, type, null),
                replacement = recognized(member, type, old.claimId());

        run(
                replacement.claimId(),
                member,
                action(replacement.claimId(), "REVOKE", replacement.id()));

        assertThat(recognitions(member, false).recognitions()).isEmpty();
        assertThat(typeDetail(type.id(), member).currentRecognition()).isNull();
        assertThat(typeDetail(type.id(), member).previousClaimId())
                .isEqualTo(replacement.claimId());
        assertThatThrownBy(() -> draft(member, type, old.claimId()))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () -> run(old.claimId(), owner, action(old.claimId(), "REVOKE", old.id())))
                .isInstanceOf(SemoException.ConflictException.class);

        Claim next = draft(member, type, replacement.claimId());

        assertThat(next.applicationKind()).isEqualTo("REAPPLICATION");
        assertThat(detail(replacement.claimId(), member, false).previousRecognition().statusCode())
                .isEqualTo("SUPERSEDED");
        assertThat(
                        detail(replacement.claimId(), member, false)
                                .previousRecognition()
                                .allowedActions())
                .containsExactly("DETAIL");
        assertThat(detail(next.id(), member, false).previousRecognition().ongoingClaimId())
                .isNull();
        assertThat(detail(next.id(), member, false).previousRecognition().ongoingStatusCode())
                .isNull();
        assertThat(
                        detail(replacement.claimId(), member, false)
                                .previousRecognition()
                                .ongoingClaimId())
                .isNull();
    }

    @Test
    void
            revokedParentBlocksPendingRenewalReviewAndResubmissionButLeavesReturnWithdrawAndReapplyPath() {
        Type type = type(30);
        Event old = recognized(member, type, null);
        Claim renewal = draft(member, type, old.claimId());
        Event submission = submit(renewal.id(), member);

        run(old.claimId(), member, action(old.claimId(), "REVOKE", old.id()));

        assertThatThrownBy(() -> approve(renewal.id(), submission.id()))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(detail(renewal.id(), owner, true).claim().allowedActions())
                .containsExactly("RETURN");

        run(renewal.id(), owner, action(renewal.id(), "RETURN", submission.id()));

        assertThatThrownBy(() -> submit(renewal.id(), member))
                .isInstanceOf(SemoException.ConflictException.class);

        run(renewal.id(), member, action(renewal.id(), "WITHDRAW", null));

        Claim retry = draft(member, type, old.claimId());

        assertThat(retry.applicationKind()).isEqualTo("REAPPLICATION");
        assertThat(approve(retry.id(), submit(retry.id(), member).id()).toStatusCode())
                .isEqualTo("APPROVED");
    }

    @Test
    void concurrentParentRevokeAndRenewalApprovalHaveExactlyOneWinnerWithConsistentCurrentHead()
            throws Exception {
        Type type = type(30);
        Event old = recognized(member, type, null);
        Claim renewal = draft(member, type, old.claimId());
        Event submitted = submit(renewal.id(), member);
        EventRequest approve = action(renewal.id(), "APPROVE", submitted.id()),
                revoke = action(old.claimId(), "REVOKE", old.id());

        assertThat(
                        concurrently(
                                () -> run(renewal.id(), owner, approve),
                                () -> run(old.claimId(), member, revoke)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        String parent = claims.findById(old.claimId()).orElseThrow().getStatusCode();

        if (parent.equals("SUPERSEDED")) {
            assertThat(recognitions(member, false).recognitions())
                    .extracting(Recognition::claimId)
                    .containsExactly(renewal.id());
            assertThat(version(renewal.id())).isEqualTo(2);
        } else {
            assertThat(parent).isEqualTo("REVOKED");
            assertThat(recognitions(member, false).recognitions()).isEmpty();
            assertThat(version(renewal.id())).isEqualTo(1);
        }

        assertThat(version(old.claimId())).isEqualTo(3);
        assertThat(events.countByQualificationClaimId(old.claimId())).isEqualTo(4);
    }

    @Test
    void failedRenewalOperationRestoresParentAndNewClaimAndReplayNeverRepeatsAutomaticSupersede() {
        Type type = type(30);
        Event old = recognized(member, type, null);
        Claim renewal = draft(member, type, old.claimId());
        Event submission = submit(renewal.id(), member);
        EventRequest approve = action(renewal.id(), "APPROVE", submission.id());
        doThrow(new DataIntegrityViolationException("isolated H2 operation failure"))
                .when(operations)
                .saveAndFlush(any(QualificationOperation.class));

        assertThatThrownBy(() -> run(renewal.id(), owner, approve))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertThat(version(old.claimId())).isEqualTo(2);
        assertThat(version(renewal.id())).isEqualTo(1);
        assertThat(events.countByQualificationClaimId(old.claimId())).isEqualTo(3);
        assertThat(events.countByQualificationClaimId(renewal.id())).isEqualTo(2);
        assertThat(recognitions(member, false).recognitions())
                .extracting(Recognition::claimId)
                .containsExactly(old.claimId());

        Event original = run(renewal.id(), owner, approve);

        run(renewal.id(), member, action(renewal.id(), "REVOKE", original.id()));

        assertThat(run(renewal.id(), owner, approve)).isEqualTo(original);
        assertThat(events.countByQualificationClaimId(old.claimId())).isEqualTo(4);
        assertThat(events.countByQualificationClaimId(renewal.id())).isEqualTo(4);
        assertThat(recognitions(member, false).recognitions()).isEmpty();
    }

    @Test
    void simultaneousIdenticalRenewalApprovalReturnsSameOriginalAndSingleParentTransition()
            throws Exception {
        Type type = type(30);
        Event old = recognized(member, type, null);
        Claim renewal = draft(member, type, old.claimId());
        Event submitted = submit(renewal.id(), member);
        EventRequest body = action(renewal.id(), "APPROVE", submitted.id());

        assertThat(
                        concurrently(
                                () -> run(renewal.id(), owner, body),
                                () -> run(renewal.id(), owner, body)))
                .containsExactly("OK", "OK");

        Event original = run(renewal.id(), owner, body);

        assertThat(original).isEqualTo(run(renewal.id(), owner, body));
        assertThat(events.countByQualificationClaimId(old.claimId())).isEqualTo(4);
        assertThat(events.countByQualificationClaimId(renewal.id())).isEqualTo(3);
        assertThat(version(old.claimId())).isEqualTo(3);

        EventRequest changed =
                new EventRequest(
                        body.operationKey(),
                        body.actionCode(),
                        body.expectedVersion(),
                        body.sourceEventId(),
                        "다른 이유");

        assertThatThrownBy(() -> run(renewal.id(), owner, changed))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void
            concurrentNewMetadataCreatesAllowOnlyOneOngoingPerMemberTypeAndDifferentTypesRemainIndependent()
                    throws Exception {
        Type type = type(30);
        ClaimRequest body = proof(type, null, null, "증빙");

        assertThat(
                        concurrently(
                                () -> service.saveClaim(clubId, null, member, body, false),
                                () -> service.saveClaim(clubId, null, member, body, false)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(home(member, false).claims()).hasSize(1);

        Claim second = draft(member, type(90), null);

        assertThat(home(member, false).claims()).hasSize(2);

        run(second.id(), member, action(second.id(), "WITHDRAW", null));

        assertThat(home(member, false).pendingCount()).isEqualTo(1);
    }

    @Test
    void selfReviewIsDeniedEvenOwnerAndDelegatedDifferentReviewerCanCompleteRecognition() {
        Type type = type(30);
        Claim own = draft(owner, type, null);
        Event submission = submit(own.id(), owner);

        assertThatThrownBy(() -> run(own.id(), owner, action(own.id(), "APPROVE", submission.id())))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> run(own.id(), owner, action(own.id(), "RETURN", submission.id())))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(home(owner, true).pendingCount()).isZero();

        grant(otherId, ClubCapability.QUALIFICATION_MANAGE);

        assertThat(
                        run(own.id(), other, action(own.id(), "APPROVE", submission.id()))
                                .toStatusCode())
                .isEqualTo("APPROVED");
        assertThat(recognitions(other, true).recognitions().getFirst().allowedActions())
                .containsExactly("DETAIL");
    }

    @Test
    void inactiveClaimantAndPausedTypeBlockNewApprovalButPermitCleanupAndExistingReplay() {
        Type type = type(30);
        Claim draft = draft(member, type, null);
        Event submission = submit(draft.id(), member);
        EventRequest approval = action(draft.id(), "APPROVE", submission.id());

        memberStatus(memberId, "DORMANT");

        assertThatThrownBy(() -> run(draft.id(), owner, approval))
                .isInstanceOf(SemoException.ConflictException.class);

        Type paused = change(type, 30, false, type.criteriaText());

        assertThat(
                        run(draft.id(), owner, action(draft.id(), "RETURN", submission.id()))
                                .toStatusCode())
                .isEqualTo("RETURNED");

        memberStatus(memberId, "ACTIVE");

        assertThatThrownBy(() -> submit(draft.id(), member))
                .isInstanceOf(SemoException.ConflictException.class);

        Type resumed = change(paused, 30, true, paused.criteriaText());
        Event resubmission = submit(draft.id(), member);
        EventRequest acceptedBody = action(draft.id(), "APPROVE", resubmission.id());
        Event accepted = run(draft.id(), owner, acceptedBody);

        change(resumed, 30, false, resumed.criteriaText());
        memberStatus(memberId, "DORMANT");

        assertThat(run(draft.id(), owner, acceptedBody)).isEqualTo(accepted);
        assertThat(
                        run(draft.id(), owner, action(draft.id(), "REVOKE", accepted.id()))
                                .toStatusCode())
                .isEqualTo("REVOKED");
    }

    @Test
    void roleLossAndFeatureOffDenyOriginalReplayBeforeCachedOutcomeButPreserveImmutableRecord() {
        Type type = type(30);
        Claim draft = draft(member, type, null);
        Event submission = submit(draft.id(), member);
        Long permission = grant(otherId, ClubCapability.QUALIFICATION_MANAGE);
        EventRequest body = action(draft.id(), "APPROVE", submission.id());
        Event original = run(draft.id(), other, body);

        grants.deleteById(permission);

        assertThatThrownBy(() -> run(draft.id(), other, body))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.command(clubId, draft.id(), other, body, true))
                .isInstanceOf(SemoException.ForbiddenException.class);

        grant(otherId, ClubCapability.QUALIFICATION_VIEW);

        assertThat(detail(draft.id(), other, true).claim().id()).isEqualTo(draft.id());
        assertThatThrownBy(() -> run(draft.id(), other, body))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, false);

        assertThatThrownBy(() -> home(member, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> detail(draft.id(), owner, true))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, true);

        assertThat(detail(draft.id(), member, false).events()).contains(original);
    }

    @Test
    void userFeedsStayOwnAdminTypeDetailKeepsOwnContextAndPrivateOrForeignTargetsAreHidden() {
        Type type = type(30);
        Event recognized = recognized(member, type, null);
        Claim draft = draft(other, type, null);

        assertThat(home(owner, false).claims()).isEmpty();
        assertThat(recognitions(owner, false).recognitions()).isEmpty();
        assertThat(typeDetail(type.id(), owner).currentRecognition()).isNull();
        assertThat(typeDetail(type.id(), owner).ongoingClaim()).isNull();
        assertThatThrownBy(
                        () ->
                                service.getHome(
                                        clubId, owner, false, 0, "", "ALL", recognized.claimId()))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> detail(recognized.claimId(), owner, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(detail(recognized.claimId(), owner, true).claim().id())
                .isEqualTo(recognized.claimId());
        assertThatThrownBy(() -> detail(recognized.claimId(), other, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () -> service.getDetail(otherClubId, recognized.claimId(), owner, true, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.saveClaim(
                                        clubId,
                                        null,
                                        other,
                                        proof(type, recognized.claimId(), null, "증빙"),
                                        false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(
                        service.getHome(clubId, other, false, 5, "일치하지 않는 내용", "WITHDRAWN", null)
                                .claims())
                .isEmpty();
        assertThat(typeDetail(type.id(), other).ongoingClaim().id()).isEqualTo(draft.id());
    }

    @Test
    void
            typePauseAndNoOpDoNotCreateCriteriaRevisionWhileRealDefinitionChangePreservesOldCriterion() {
        Type type = type(365);
        long originalEvents = events.count();
        Type same = change(type, 365, true, type.criteriaText());

        assertThat(same.version()).isEqualTo(type.version());
        assertThat(events.count()).isEqualTo(originalEvents);

        Type paused = change(type, 365, false, type.criteriaText());

        assertThat(paused.currentCriterionId()).isEqualTo(type.currentCriterionId());
        assertThat(paused.currentRevisionNumber()).isEqualTo(1);

        Type revised = change(paused, 30, false, "새 기준");

        assertThat(revised.currentRevisionNumber()).isEqualTo(2);
        assertThat(criteria.findById(type.currentCriterionId()).orElseThrow().getValidityDays())
                .isEqualTo(365);
        assertThatThrownBy(() -> change(type, 1, true, "낡은 편집"))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                service.saveType(
                                        clubId,
                                        null,
                                        owner,
                                        new TypeRequest(
                                                "  " + type.title().toUpperCase() + " ",
                                                "",
                                                "기준",
                                                30,
                                                true,
                                                null)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void
            reviewQueueUsesInclusiveSevenDaysAndExcludesSelfWhilePausedInactiveClaimsRemainActionable() {
        Type type = type(30);
        Claim own = draft(owner, type, null), another = draft(member, type, null);

        submit(own.id(), owner);
        submit(another.id(), member);
        set(own.id(), "submittedAt", now().minusDays(8));
        set(another.id(), "submittedAt", now().minusDays(7));
        memberStatus(memberId, "DORMANT");
        change(type, 30, false, type.criteriaText());

        assertThat(home(owner, true).pendingCount()).isEqualTo(1);
        assertThat(home(owner, true).overdueCount()).isEqualTo(1);
        assertThat(home(owner, true).claims()).hasSize(2);
        assertThat(detail(another.id(), owner, true).claim().allowedActions())
                .containsExactly("RETURN");
    }

    @Test
    void invalidCompletionDateUnsafeUrlAndForeignCriterionNeverCreateClaimOrProofEvent() {
        Type type = type(30), otherType = type(30);
        long before = events.count();

        for (String date :
                List.of("2020-02-30", "2020-1-1", "1999-01-01", today().plusDays(1).toString())) {
            assertThatThrownBy(
                            () ->
                                    service.saveClaim(
                                            clubId,
                                            null,
                                            member,
                                            new ClaimRequest(
                                                    type.id(),
                                                    type.currentCriterionId(),
                                                    date,
                                                    "증빙",
                                                    null,
                                                    null,
                                                    null),
                                            false))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        for (String url :
                List.of(
                        "http://example.test",
                        "https://person:secret@example.test/x",
                        "javascript:alert(1)",
                        "https:///missing-host")) {
            assertThatThrownBy(
                            () ->
                                    service.saveClaim(
                                            clubId,
                                            null,
                                            member,
                                            new ClaimRequest(
                                                    type.id(),
                                                    type.currentCriterionId(),
                                                    "2020-01-01",
                                                    "증빙",
                                                    url,
                                                    null,
                                                    null),
                                            false))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        assertThatThrownBy(
                        () ->
                                service.saveClaim(
                                        clubId,
                                        null,
                                        member,
                                        new ClaimRequest(
                                                type.id(),
                                                otherType.currentCriterionId(),
                                                "2020-01-01",
                                                "증빙",
                                                null,
                                                null,
                                                null),
                                        false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(claims.count()).isZero();
        assertThat(events.count()).isEqualTo(before);
    }

    @Test
    void thirtyRecognitionAndClaimRowsUseConstantQueriesAndCriteriaHistoryIsPaged() {
        Type type = type(365);

        recognized(member, type, null);

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.setStatisticsEnabled(true);

        try {
            statistics.clear();
            home(owner, true);

            long smallClaims = statistics.getPrepareStatementCount();

            statistics.clear();
            recognitions(owner, true);

            long smallRecognition = statistics.getPrepareStatementCount();

            for (int i = 0; i < 30; i++) {
                String user = "qualification-batch-" + key();

                addMember(user);
                recognized(user, type, null);
            }

            statistics.clear();

            Home all = home(owner, true);
            long largeClaims = statistics.getPrepareStatementCount();

            statistics.clear();

            RecognitionPage recognized = recognitions(owner, true);
            long largeRecognition = statistics.getPrepareStatementCount();

            assertThat(all.claims()).hasSize(30);
            assertThat(all.hasMore()).isTrue();
            assertThat(recognized.recognitions()).hasSize(30);
            assertThat(recognized.hasMore()).isTrue();
            assertThat(largeClaims).isLessThanOrEqualTo(smallClaims + 1);
            assertThat(largeRecognition).isLessThanOrEqualTo(smallRecognition + 1);
            assertThat(service.getRecognitions(clubId, owner, true, 1, "", "ALL").recognitions())
                    .hasSize(1);

            Type latest = type;

            for (int i = 0; i < 31; i++) {
                latest = change(latest, 365, true, "개정 기준 " + i);
            }

            TypeDetail history = typeDetail(type.id(), owner);

            assertThat(history.revisions()).hasSize(30);
            assertThat(history.hasMoreRevisions()).isTrue();
            assertThat(service.getTypeDetail(clubId, type.id(), owner, true, 1).revisions())
                    .hasSize(2);
            assertThat(recognitions(member, false).recognitions().getFirst().criterionId())
                    .isEqualTo(type.currentCriterionId());
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul")).truncatedTo(ChronoUnit.MINUTES);
    }

    private LocalDate today() {
        return now().toLocalDate();
    }

    private Type type(Integer days) {
        return service.saveType(
                clubId,
                null,
                owner,
                new TypeRequest("활동 기준 " + key(), "모임 내부 인정", "교육 및 실습 완료", days, true, null));
    }

    private Type change(Type type, Integer days, boolean accepting, String criteriaText) {
        return service.saveType(
                clubId,
                type.id(),
                owner,
                new TypeRequest(
                        type.title(),
                        type.description(),
                        criteriaText,
                        days,
                        accepting,
                        type.version()));
    }

    private ClaimRequest proof(Type type, Long previous, Integer version, String evidence) {
        return new ClaimRequest(
                type.id(),
                type.currentCriterionId(),
                "2020-01-01",
                evidence,
                "https://example.test/evidence",
                previous,
                version);
    }

    private Claim draft(String actor, Type type, Long previous) {
        return service.saveClaim(
                clubId, null, actor, proof(type, previous, null, "활동 완료 증빙"), false);
    }

    private Event recognized(String actor, Type type, Long previous) {
        Claim claim = draft(actor, type, previous);

        return approve(claim.id(), submit(claim.id(), actor).id());
    }

    private int version(Long id) {
        return claims.findById(id).orElseThrow().getVersion();
    }

    private EventRequest action(Long id, String action, Long source) {
        return new EventRequest(
                key(),
                action,
                version(id),
                source,
                action.equals("SUBMIT") ? null : "증빙과 기준 확인 사유");
    }

    private Event run(Long id, String actor, EventRequest body) {
        return service.command(clubId, id, actor, body, false);
    }

    private Event submit(Long id, String actor) {
        return run(id, actor, action(id, "SUBMIT", null));
    }

    private Event approve(Long id, Long source) {
        return run(id, owner, action(id, "APPROVE", source));
    }

    private Detail detail(Long id, String actor, boolean admin) {
        return service.getDetail(clubId, id, actor, admin, 0);
    }

    private Home home(String actor, boolean admin) {
        return service.getHome(clubId, actor, admin, 0, "", "ALL", null);
    }

    private RecognitionPage recognitions(String actor, boolean admin) {
        return service.getRecognitions(clubId, actor, admin, 0, "", "ALL");
    }

    private TypeDetail typeDetail(Long id, String actor) {
        return service.getTypeDetail(clubId, id, actor, false, 0);
    }

    private void set(Long id, String field, Object value) {
        QualificationClaim row = claims.findById(id).orElseThrow();

        ReflectionTestUtils.setField(row, field, value);
        claims.save(row);
    }

    private void term(Long id, LocalDate end) {
        QualificationClaim row = claims.findById(id).orElseThrow();

        ReflectionTestUtils.setField(row, "validUntil", end);

        if (row.getValidFrom().isAfter(end)) {
            ReflectionTestUtils.setField(row, "validFrom", end);
        }

        claims.save(row);
    }

    private void enable(Long id, boolean enabled) {
        features.updateClubFeatures(
                id,
                owner,
                new UpdateClubFeaturesRequest(
                        enabled ? List.of("ACTIVITY_QUALIFICATION") : List.of()));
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
                                .displayName(user.equals(other) ? "다른 회원" : "활동 회원")
                                .build())
                .getClubProfileId();
    }

    private void memberStatus(Long id, String status) {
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
                                        .displayName("자격 심사 담당자")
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
