package semo.back.service.feature.volunteerhours.biz;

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
import semo.back.service.feature.volunteerhours.vo.VolunteerHoursContracts.*;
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
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_volunteer_hours_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_volunteer_hours_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubVolunteerHoursServiceIntegrationTest {
    @Autowired ClubVolunteerHoursService service;
    @Autowired VolunteerTimeClaimRepository claims;
    @Autowired VolunteerTimeEventRepository events;
    @MockitoSpyBean VolunteerTimeOperationRepository operations;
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
        owner = "volunteer-owner-" + key();
        member = "volunteer-member-" + key();
        other = "volunteer-other-" + key();
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "봉사 시간 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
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
    }

    @Test
    void completedMinuteAndTwentyFourHourBoundariesPreserveExactNetAcrossMidnight() {
        Claim minute =
                save(member, null, body("2020-01-01T23:59", "2020-01-02T00:00", 0, null, null));
        Claim day =
                save(member, null, body("2020-01-02T00:00", "2020-01-03T00:00", 1439, null, null));

        assertThat(minute.recordedMinutes()).isEqualTo(1);
        assertThat(day.recordedMinutes()).isEqualTo(1);
        assertThat(minute.version()).isZero();
        assertThat(minute.creditedMinutes()).isZero();
        assertThat(detail(minute.id(), member, false).events().getFirst().startsAt())
                .isEqualTo(LocalDateTime.of(2020, 1, 1, 23, 59));

        Claim now =
                save(
                        member,
                        null,
                        body(
                                now().minusMinutes(1)
                                        .format(
                                                java.time.format.DateTimeFormatter.ofPattern(
                                                        "uuuu-MM-dd'T'HH:mm")),
                                now().format(
                                                java.time.format.DateTimeFormatter.ofPattern(
                                                        "uuuu-MM-dd'T'HH:mm")),
                                0,
                                null,
                                null));

        assertThat(now.recordedMinutes()).isEqualTo(1);
    }

    @Test
    void invalidDateFormatsFutureEndsAndGrossOrBreakBoundsRejectWithoutAnyHistory() {
        for (String value :
                List.of(
                        "1999-01-01T00:00",
                        "2101-01-01T00:00",
                        "2020-02-30T00:00",
                        "2020-01-01T24:00",
                        "2020-01-01T00:00:00",
                        "2020-01-01T00:00+09:00",
                        "2020-1-1T00:00",
                        "2020-01-01 00:00")) {
            assertThatThrownBy(
                            () ->
                                    save(
                                            member,
                                            null,
                                            body(value, "2020-01-02T00:00", 0, null, null)))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        for (ClaimRequest value :
                List.of(
                        body("2020-01-01T00:00", "2020-01-01T00:00", 0, null, null),
                        body("2020-01-02T00:00", "2020-01-01T00:00", 0, null, null),
                        body("2020-01-01T00:00", "2020-01-02T00:01", 0, null, null),
                        body("2020-01-01T00:00", "2020-01-01T01:00", 60, null, null),
                        body("2020-01-01T00:00", "2020-01-01T01:00", -1, null, null),
                        body(
                                "2020-01-01T00:00",
                                now().plusMinutes(1)
                                        .format(
                                                java.time.format.DateTimeFormatter.ofPattern(
                                                        "uuuu-MM-dd'T'HH:mm")),
                                0,
                                null,
                                null))) {
            assertThatThrownBy(() -> save(member, null, value))
                    .isInstanceOf(SemoException.ValidationException.class);
        }

        assertThat(claims.count()).isZero();
        assertThat(events.count()).isZero();
    }

    @Test
    void recognitionRevocationAndNewCorrectionKeepOriginalProofAndExactCreditDeltas() {
        Long claim = draft(member, 0);
        Event submission = submit(claim, member);
        EventRequest approve = commandBody(claim, "APPROVE", submission.id());
        Event approved = run(claim, owner, approve);

        assertThat(approved.creditDeltaMinutes()).isEqualTo(50);
        assertThat(approved.creditedMinutesAfter()).isEqualTo(50);
        assertLedger(50);

        EventRequest revoke = commandBody(claim, "REVOKE", approved.id());
        Event revoked = run(claim, member, revoke);

        assertThat(revoked.creditDeltaMinutes()).isEqualTo(-50);
        assertThat(revoked.creditedMinutesAfter()).isZero();
        assertLedger(0);
        assertThat(run(claim, owner, approve)).isEqualTo(approved);
        assertThat(run(claim, member, revoke)).isEqualTo(revoked);
        assertLedger(0);

        Claim correction =
                save(member, null, body("2020-01-01T00:00", "2020-01-01T01:00", 20, claim, null));

        assertThat(correction.previousClaimId()).isEqualTo(claim);
        assertThat(correction.statusCode()).isEqualTo("DRAFT");
        assertThat(correction.creditedMinutes()).isZero();

        approve(correction.id(), submit(correction.id(), member).id());

        assertLedger(40);
        assertThat(events.findById(submission.id()).orElseThrow().getRecordedMinutes())
                .isEqualTo(50);
        assertThat(detail(claim, member, false).claim().allowedActions())
                .containsExactly("CORRECT");
    }

    @Test
    void returnedRevisionKeepsSubmittedSnapshot_andOldSubmissionCannotReviewAgain() {
        Long claim = draft(member, 0);
        Event first = submit(claim, member);

        run(claim, owner, commandBody(claim, "RETURN", first.id()));

        Claim edited =
                save(
                        member,
                        claim,
                        new ClaimRequest(
                                "수정된 활동",
                                "수정된 설명",
                                "2020-01-01T00:00",
                                "2020-01-01T01:00",
                                20,
                                "새 증빙",
                                null,
                                null,
                                version(claim)));

        assertThat(edited.statusCode()).isEqualTo("RETURNED");
        assertThat(edited.latestReviewNote()).isEqualTo("처리 근거");

        Event second = submit(claim, member);

        assertThatThrownBy(() -> approve(claim, first.id()))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> run(claim, owner, commandBody(claim, "RETURN", first.id())))
                .isInstanceOf(SemoException.ConflictException.class);

        approve(claim, second.id());

        assertLedger(40);

        Event original =
                detail(claim, member, false).events().stream()
                        .filter(event -> event.id().equals(first.id()))
                        .findFirst()
                        .orElseThrow();

        assertThat(original.activityTitle()).isEqualTo("봉사 활동");
        assertThat(original.evidenceText()).isEqualTo("증빙 설명");
        assertThat(original.recordedMinutes()).isEqualTo(50);
    }

    @Test
    void simultaneousOverlappingApprovalsSerializeAndOnlyOneClaimEarnsTime() throws Exception {
        Long first = draft(member, 0), second = draft(member, 0);
        Event a = submit(first, member), b = submit(second, member);

        assertLedger(0);

        EventRequest one = commandBody(first, "APPROVE", a.id()),
                two = commandBody(second, "APPROVE", b.id());

        assertThat(concurrently(() -> run(first, owner, one), () -> run(second, owner, two)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(claims.findAll())
                .extracting(VolunteerTimeClaim::getStatusCode)
                .containsExactlyInAnyOrder("APPROVED", "SUBMITTED");
        assertLedger(50);
    }

    @Test
    void adjacentIntervalsAreAllowedButAggregateBreakNeverMakesOverlappingIntervalAvailable() {
        Long first = draft(member, 0);

        approve(first, submit(first, member).id());

        Long adjacent = draft(member, 1);

        approve(adjacent, submit(adjacent, member).id());

        assertLedger(100);

        Long overlap =
                save(member, null, body("2020-01-01T00:30", "2020-01-01T01:30", 59, null, null))
                        .id();
        Event proof = submit(overlap, member);

        assertThatThrownBy(() -> approve(overlap, proof.id()))
                .isInstanceOf(SemoException.ConflictException.class)
                .hasMessageContaining("기간이 겹칩니다");

        Long sameTimeOther = draft(other, 0);

        approve(sameTimeOther, submit(sameTimeOther, other).id());

        assertThat(claims.sumApprovedMinutes(clubId, otherId)).isEqualTo(50);
        assertLedger(100);
    }

    @Test
    void simultaneousApprovalAndOwnWithdrawalPreserveWinningTerminalAndCredit() throws Exception {
        Long claim = draft(member, 0);
        Event proof = submit(claim, member);
        EventRequest approve = commandBody(claim, "APPROVE", proof.id()),
                withdraw = commandBody(claim, "WITHDRAW", null);

        assertThat(
                        concurrently(
                                () -> run(claim, owner, approve),
                                () -> run(claim, member, withdraw)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");

        String state = claims.findById(claim).orElseThrow().getStatusCode();

        assertThat(state).isIn("APPROVED", "WITHDRAWN");
        assertLedger(state.equals("APPROVED") ? 50 : 0);
        assertThat(events.countByVolunteerTimeClaimId(claim)).isEqualTo(3);
    }

    @Test
    void simultaneousExactUuidApprovalCreatesOneEventAndBothResponsesAreIdentical()
            throws Exception {
        Long claim = draft(member, 0);
        Event proof = submit(claim, member);
        EventRequest approve = commandBody(claim, "APPROVE", proof.id());
        var results = new java.util.concurrent.CopyOnWriteArrayList<Event>();

        assertThat(
                        concurrently(
                                () -> {
                                    Event e = run(claim, owner, approve);

                                    results.add(e);

                                    return e;
                                },
                                () -> {
                                    Event e = run(claim, owner, approve);

                                    results.add(e);

                                    return e;
                                }))
                .containsExactly("OK", "OK");
        assertThat(results).hasSize(2);
        assertThat(results.getFirst()).isEqualTo(results.getLast());
        assertThat(version(claim)).isEqualTo(2);
        assertThat(events.countByVolunteerTimeClaimId(claim)).isEqualTo(3);
        assertLedger(50);
    }

    @Test
    void sameUuidDifferentActorOrClaimCannotReuseAppliedResult() {
        Long first = draft(member, 0), second = draft(member, 1);
        Event proof = submit(first, member), next = submit(second, member);
        EventRequest approve = commandBody(first, "APPROVE", proof.id());

        run(first, owner, approve);

        EventRequest different =
                new EventRequest(
                        approve.operationKey(),
                        "APPROVE",
                        version(second),
                        next.id(),
                        approve.note());

        assertThatThrownBy(() -> run(second, owner, different))
                .isInstanceOf(SemoException.ConflictException.class);

        grant(otherId, ClubCapability.VOLUNTEER_MANAGE);

        assertThatThrownBy(() -> run(first, other, approve))
                .isInstanceOf(SemoException.ConflictException.class);
        assertLedger(50);
    }

    @Test
    void selfReviewIsForbiddenEvenOwnerButAnotherManagerCanReviewAndOwnerCanRelinquish() {
        Long claim = draft(owner, 0);
        Event proof = submit(claim, owner);

        assertThatThrownBy(() -> approve(claim, proof.id()))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> run(claim, owner, commandBody(claim, "RETURN", proof.id())))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(detail(claim, owner, true).claim().allowedActions()).containsExactly("WITHDRAW");

        grant(otherId, ClubCapability.VOLUNTEER_MANAGE);

        Event approved = run(claim, other, commandBody(claim, "APPROVE", proof.id()));

        run(claim, owner, commandBody(claim, "REVOKE", approved.id()));

        assertThat(claims.sumApprovedMinutes(clubId, null)).isZero();
    }

    @Test
    void inactiveClaimantsCannotEarnNewCreditButManagersCanReturnAndRevokeTheirRecords() {
        Long approved = draft(member, 0), pending = draft(member, 1);
        Event recognition = approve(approved, submit(approved, member).id()),
                proof = submit(pending, member);

        memberStatus(memberId, "DORMANT");

        assertThat(detail(pending, owner, true).claim().allowedActions()).containsExactly("RETURN");
        assertThatThrownBy(() -> approve(pending, proof.id()))
                .isInstanceOf(SemoException.ConflictException.class);

        run(pending, owner, commandBody(pending, "RETURN", proof.id()));
        run(approved, owner, commandBody(approved, "REVOKE", recognition.id()));

        assertLedger(0);
    }

    @Test
    void correctionSourcesStayOwnRevokedAndImmutable_andForeignReviewSourceStaysPrivate() {
        Long first = draft(member, 0), second = draft(other, 1);

        assertThatThrownBy(
                        () ->
                                save(
                                        member,
                                        null,
                                        body(
                                                "2020-01-01T00:00",
                                                "2020-01-01T01:00",
                                                0,
                                                first,
                                                null)))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                save(
                                        member,
                                        null,
                                        body(
                                                "2020-01-01T00:00",
                                                "2020-01-01T01:00",
                                                0,
                                                second,
                                                null)))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        Event a = submit(first, member), b = submit(second, other);

        assertThatThrownBy(() -> approve(first, b.id()))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> run(first, owner, commandBody(first, "REVOKE", a.id())))
                .isInstanceOf(SemoException.ConflictException.class);

        Event approved = approve(first, a.id());

        assertThatThrownBy(() -> run(first, member, commandBody(first, "REVOKE", a.id())))
                .isInstanceOf(SemoException.ConflictException.class);

        run(first, member, commandBody(first, "REVOKE", approved.id()));

        Claim corrected =
                save(member, null, body("2020-01-01T00:00", "2020-01-01T01:00", 0, first, null));

        assertThatThrownBy(
                        () ->
                                save(
                                        member,
                                        corrected.id(),
                                        body("2020-01-01T00:00", "2020-01-01T01:00", 0, null, 0)))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThatThrownBy(() -> service.getDetail(otherClubId, first, owner, true, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void userHomeNeverLeaksOtherClaimsEvenForOperator_andLifetimeAggregateIgnoresFeedFilters() {
        Long first = draft(member, 0);

        approve(first, submit(first, member).id());
        draft(member, 1);
        draft(owner, 3);
        draft(other, 4);

        assertThat(home(member, false).claims()).hasSize(2);
        assertThat(home(owner, false).claims()).hasSize(1);
        assertThat(home(owner, true).claims()).hasSize(4);

        Home filtered = service.getHome(clubId, member, false, 8, "일치하지 않는 검색", "DRAFT", null);

        assertThat(filtered.claims()).isEmpty();
        assertThat(filtered.approvedMinutes()).isEqualTo(50);
        assertThat(filtered.pendingCount()).isEqualTo(1);
        assertThatThrownBy(() -> service.getHome(clubId, owner, false, 0, "", "ALL", first))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> detail(first, owner, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(detail(first, owner, true).claim().id()).isEqualTo(first);
        assertThatThrownBy(() -> detail(first, other, false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void reviewQueueExcludesSelfAndIncludesInactiveSubmittedAtInclusiveSevenDayBoundary() {
        Long own = draft(owner, 0), others = draft(member, 0);

        submit(own, owner);
        submit(others, member);

        VolunteerTimeClaim a = claims.findById(own).orElseThrow(),
                b = claims.findById(others).orElseThrow();

        ReflectionTestUtils.setField(a, "submittedAt", now().minusDays(8));
        ReflectionTestUtils.setField(b, "submittedAt", now().minusDays(7));
        claims.save(a);
        claims.save(b);
        memberStatus(memberId, "DORMANT");

        Home admin = home(owner, true);

        assertThat(admin.pendingCount()).isEqualTo(1);
        assertThat(admin.overdueCount()).isEqualTo(1);
        assertThat(admin.claims()).hasSize(2);
        assertThat(claims.countOwnPending(clubId, memberId)).isZero();
        assertThat(claims.countReviewOverdue(clubId, memberId, now().minusDays(7))).isEqualTo(1);
    }

    @Test
    void lostOperatorRightsRemovePrivateDetailsAndPastReplayWhileOwnHomeSurvives() {
        Long claim = draft(member, 0);
        Event proof = submit(claim, member);
        Long permission = grant(otherId, ClubCapability.VOLUNTEER_MANAGE);
        EventRequest approve = commandBody(claim, "APPROVE", proof.id());

        run(claim, other, approve);
        grants.deleteById(permission);

        assertThatThrownBy(() -> run(claim, other, approve))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.command(clubId, claim, other, approve, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(home(other, false).claims()).isEmpty();

        grant(otherId, ClubCapability.VOLUNTEER_VIEW);

        assertThat(detail(claim, other, true).claim().id()).isEqualTo(claim);
        assertThatThrownBy(() -> run(claim, other, approve))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void featureOffBlocksReadsAndReplayButReactivationPreservesProofAndCredits() {
        Long claim = draft(member, 0);
        Event proof = submit(claim, member);
        EventRequest approve = commandBody(claim, "APPROVE", proof.id());
        Event approved = run(claim, owner, approve);

        enable(clubId, false);

        assertThatThrownBy(() -> detail(claim, owner, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> run(claim, owner, approve))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, true);

        assertThat(run(claim, owner, approve)).isEqualTo(approved);
        assertLedger(50);
    }

    @Test
    void failedOperationSaveRollsBackApprovalCreditSnapshotAndVersionTogether() {
        Long claim = draft(member, 0);
        Event proof = submit(claim, member);
        EventRequest approve = commandBody(claim, "APPROVE", proof.id());
        long before = events.countByVolunteerTimeClaimId(claim);
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(VolunteerTimeOperation.class));

        assertThatThrownBy(() -> run(claim, owner, approve))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertThat(version(claim)).isEqualTo(1);
        assertThat(events.countByVolunteerTimeClaimId(claim)).isEqualTo(before);
        assertThat(claims.findById(claim).orElseThrow().getStatusCode()).isEqualTo("SUBMITTED");
        assertLedger(0);

        run(claim, owner, approve);

        assertLedger(50);
    }

    @Test
    void failedRevocationKeepsOriginalRecognitionAndDoesNotReleaseTimeForAnotherClaim() {
        Long first = draft(member, 0), second = draft(member, 0);
        Event approved = approve(first, submit(first, member).id()),
                otherProof = submit(second, member);
        EventRequest revoke = commandBody(first, "REVOKE", approved.id());
        doThrow(new DataIntegrityViolationException("H2 fixture failure"))
                .when(operations)
                .saveAndFlush(any(VolunteerTimeOperation.class));

        assertThatThrownBy(() -> run(first, member, revoke))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(operations);

        assertLedger(50);
        assertThatThrownBy(() -> approve(second, otherProof.id()))
                .isInstanceOf(SemoException.ConflictException.class);

        run(first, member, revoke);
        approve(second, otherProof.id());

        assertLedger(50);
    }

    @Test
    void oldSubmitReplayAfterWithdrawalDoesNotResurrectOrMutateTerminalClaim() {
        Long claim = draft(member, 0);
        EventRequest submit = commandBody(claim, "SUBMIT", null);
        Event original = run(claim, member, submit);

        run(claim, member, commandBody(claim, "WITHDRAW", null));

        assertThat(run(claim, member, submit)).isEqualTo(original);
        assertThat(claims.findById(claim).orElseThrow().getStatusCode()).isEqualTo("WITHDRAWN");
        assertThatThrownBy(() -> submit(claim, member))
                .isInstanceOf(SemoException.ConflictException.class);
        assertLedger(0);
        assertThat(events.countByVolunteerTimeClaimId(claim)).isEqualTo(3);
    }

    @Test
    void metadataVersionRejectsStaleEditsAndOverflowWithoutRewritingExistingSnapshots() {
        Long claim = draft(member, 0);

        save(member, claim, body("2020-01-01T00:00", "2020-01-01T01:00", 20, null, 0));

        assertThatThrownBy(
                        () ->
                                save(
                                        member,
                                        claim,
                                        body("2020-01-01T00:00", "2020-01-01T01:00", 30, null, 0)))
                .isInstanceOf(SemoException.ConflictException.class);

        VolunteerTimeClaim row = claims.findById(claim).orElseThrow();

        ReflectionTestUtils.setField(row, "version", Integer.MAX_VALUE);
        claims.save(row);

        assertThatThrownBy(() -> submit(claim, member))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(claims.findById(claim).orElseThrow().getRecordedMinutes()).isEqualTo(40);
        assertThat(events.countByVolunteerTimeClaimId(claim)).isEqualTo(2);
    }

    @Test
    void privateHomeQueryCountStaysConstantForThirtyRowsAndHistoryIsPaged() {
        Long first = draft(member, 0);

        submit(first, member);

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.setStatisticsEnabled(true);

        try {
            statistics.clear();
            home(owner, true);

            long small = statistics.getPrepareStatementCount();

            for (int i = 1; i < 31; i++) {
                draft(member, i % 20);
            }

            statistics.clear();

            Home home = home(owner, true);
            long large = statistics.getPrepareStatementCount();

            assertThat(home.claims()).hasSize(30);
            assertThat(home.hasMore()).isTrue();
            assertThat(large).isLessThanOrEqualTo(small + 1);

            for (int i = 0; i < 16; i++) {
                Event last =
                        detail(first, member, false).events().stream()
                                .filter(e -> e.actionCode().equals("SUBMIT"))
                                .findFirst()
                                .orElseThrow();

                run(first, owner, commandBody(first, "RETURN", last.id()));
                submit(first, member);
            }

            Detail detail = detail(first, member, false);

            assertThat(detail.events()).hasSize(30);
            assertThat(detail.hasMoreEvents()).isTrue();
            assertThat(service.getDetail(clubId, first, member, false, 1).events()).hasSize(4);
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

    private ClaimRequest body(String start, String end, int pause, Long previous, Integer version) {
        return new ClaimRequest(
                "봉사 활동",
                "활동 설명",
                start,
                end,
                pause,
                "증빙 설명",
                "https://example.test/evidence",
                previous,
                version);
    }

    private Claim save(String actor, Long claim, ClaimRequest body) {
        return service.saveClaim(clubId, claim, actor, body, false);
    }

    private Long draft(String actor, int hour) {
        return save(
                        actor,
                        null,
                        body(
                                String.format("2020-01-01T%02d:00", hour),
                                String.format("2020-01-01T%02d:00", hour + 1),
                                10,
                                null,
                                null))
                .id();
    }

    private int version(Long claim) {
        return claims.findById(claim).orElseThrow().getVersion();
    }

    private EventRequest commandBody(Long claim, String action, Long source) {
        return new EventRequest(
                key(), action, version(claim), source, action.equals("SUBMIT") ? null : "처리 근거");
    }

    private Event run(Long claim, String actor, EventRequest body) {
        return service.command(clubId, claim, actor, body, false);
    }

    private Event submit(Long claim, String actor) {
        return run(claim, actor, commandBody(claim, "SUBMIT", null));
    }

    private Event approve(Long claim, Long proof) {
        return run(claim, owner, commandBody(claim, "APPROVE", proof));
    }

    private Detail detail(Long claim, String actor, boolean admin) {
        return service.getDetail(clubId, claim, actor, admin, 0);
    }

    private Home home(String actor, boolean admin) {
        return service.getHome(clubId, actor, admin, 0, "", "ALL", null);
    }

    private void assertLedger(long expected) {
        assertThat(claims.sumApprovedMinutes(clubId, memberId)).isEqualTo(expected);
        assertThat(events.sumCreditDelta(clubId, memberId)).isEqualTo(expected);
        assertThat(events.sumCreditDelta(clubId, null))
                .isEqualTo(claims.sumApprovedMinutes(clubId, null));
    }

    private void enable(Long id, boolean enabled) {
        features.updateClubFeatures(
                id,
                owner,
                new UpdateClubFeaturesRequest(enabled ? List.of("VOLUNTEER_HOURS") : List.of()));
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
                                        .displayName("봉사시간 담당자")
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
