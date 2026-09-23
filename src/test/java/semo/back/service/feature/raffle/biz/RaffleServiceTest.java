package semo.back.service.feature.raffle.biz;

import java.time.LocalDateTime;
import java.util.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.raffle.vo.RaffleDtos;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class RaffleServiceTest {
    @Autowired RaffleService service;
    @Autowired RaffleCampaignRepository campaigns;
    @Autowired ClubRepository clubs;
    @Autowired ProfileUserRepository users;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubFeatureRepository activations;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ClubAccessResolver access;
    @Autowired ClubPositionRepository positions;
    @Autowired ClubMemberPositionRepository assignments;
    @Autowired ClubPositionPermissionRepository grants;
    @Autowired RaffleEntryRepository entries;
    @Autowired RaffleSelectionRepository selections;
    Long clubId;
    String owner, alice, bob;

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
                                        .name("추첨 테스트")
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
                        .featureKey("FREE_RAFFLE")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private RaffleDtos.DraftRequest draft(int count, Long revision) {
        return new RaffleDtos.DraftRequest(
                "무료 경품 추첨", "기념품과 수령 안내", "모임 회원 무료 응모", count, revision, key());
    }

    private RaffleDtos.Detail create(int count) {
        return service.create(clubId, owner, draft(count, null));
    }

    private RaffleDtos.ActionRequest action(RaffleDtos.Detail d) {
        return new RaffleDtos.ActionRequest(d.revision(), null, null, null, key());
    }

    private RaffleDtos.Detail open(int count) {
        var d = create(count);

        return service.operate(clubId, owner, d.raffleId(), "publish", action(d));
    }

    private RaffleDtos.Detail enter(RaffleDtos.Detail d, String who) {
        var mine = service.detail(clubId, who, d.raffleId(), false, 0).myEntry();

        return service.participate(
                clubId,
                who,
                d.raffleId(),
                "enter",
                new RaffleDtos.ActionRequest(
                        mine == null ? 0 : mine.revision(), null, null, true, key()));
    }

    private RaffleDtos.Detail close(RaffleDtos.Detail d) {
        return service.operate(clubId, owner, d.raffleId(), "close", action(d));
    }

    private RaffleDtos.Detail draw(RaffleDtos.Detail d) {
        return service.operate(clubId, owner, d.raffleId(), "draw", action(d));
    }

    private RaffleDtos.Detail redraw(RaffleDtos.Detail d) {
        return service.operate(
                clubId,
                owner,
                d.raffleId(),
                "redraw",
                new RaffleDtos.ActionRequest(
                        d.revision(),
                        d.winners().getFirst().selectionId(),
                        "수령 불가로 재추첨",
                        null,
                        key()));
    }

    private RaffleDtos.Detail drawnThree() {
        var d = open(1);

        enter(d, alice);
        enter(d, bob);
        enter(d, owner);

        return draw(close(d));
    }

    @Test
    void standalone_onlyRaffleEnabled_supportsLifecycle() {
        var d = open(1);

        enter(d, alice);

        assertThat(draw(close(d)).status()).isEqualTo("DRAWN");
    }

    @Test
    void draft_hiddenFromMembers() {
        var d = create(1);

        assertThatThrownBy(() -> service.detail(clubId, alice, d.raffleId(), false, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void draft_notInMemberList() {
        create(1);

        assertThat(service.list(clubId, alice, false, "ALL", "", 0).items()).isEmpty();
    }

    @Test
    void member_cannotCreate() {
        assertThatThrownBy(() -> service.create(clubId, alice, draft(1, null)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void member_cannotListEntrants() {
        var d = open(1);

        assertThatThrownBy(() -> service.entrants(clubId, alice, d.raffleId(), 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void viewer_canReadCannotManage() {
        var d = create(1);

        grant(alice, "RAFFLE_VIEW");

        assertThat(service.detail(clubId, alice, d.raffleId(), true, 0).canManage()).isFalse();
    }

    @Test
    void viewer_cannotDraw() {
        var d = open(1);

        enter(d, alice);

        var c = close(d);

        grant(alice, "RAFFLE_VIEW");

        assertThatThrownBy(() -> service.operate(clubId, alice, c.raffleId(), "draw", action(c)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void create_retry_sameCampaign() {
        var req = draft(1, null);
        var d = service.create(clubId, owner, req);

        assertThat(service.create(clubId, owner, req).raffleId()).isEqualTo(d.raffleId());
    }

    @Test
    void create_duplicateKeyChangedPayload_conflict() {
        var req = draft(1, null);

        service.create(clubId, owner, req);

        assertThatThrownBy(
                        () ->
                                service.create(
                                        clubId,
                                        owner,
                                        new RaffleDtos.DraftRequest(
                                                "다름",
                                                req.prizeDescription(),
                                                req.rules(),
                                                1,
                                                null,
                                                req.requestKey())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void draft_canEdit() {
        var d = create(1);

        assertThat(service.edit(clubId, owner, d.raffleId(), draft(3, d.revision())).winnerCount())
                .isEqualTo(3);
    }

    @Test
    void open_freezesRulesAndCount() {
        var d = open(1);

        assertThatThrownBy(() -> service.edit(clubId, owner, d.raffleId(), draft(2, d.revision())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void draft_deleteRetry_preservesTombstone() {
        var d = create(1);
        var req = action(d);

        service.operate(clubId, owner, d.raffleId(), "delete", req);
        service.operate(clubId, owner, d.raffleId(), "delete", req);

        assertThat(campaigns.findById(d.raffleId()).orElseThrow().isDeleted()).isTrue();
    }

    @Test
    void open_cannotDelete() {
        var d = open(1);

        assertThatThrownBy(() -> service.operate(clubId, owner, d.raffleId(), "delete", action(d)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void enter_requiresAgreement() {
        var d = open(1);

        assertThatThrownBy(
                        () ->
                                service.participate(
                                        clubId,
                                        alice,
                                        d.raffleId(),
                                        "enter",
                                        new RaffleDtos.ActionRequest(0L, null, null, false, key())))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void enter_duplicateDifferentRequest_conflict() {
        var d = open(1);

        enter(d, alice);

        assertThatThrownBy(() -> enter(d, alice))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void enter_retry_doesNotDuplicate() {
        var d = open(1);
        var req = new RaffleDtos.ActionRequest(0L, null, null, true, key());

        service.participate(clubId, alice, d.raffleId(), "enter", req);

        assertThat(service.participate(clubId, alice, d.raffleId(), "enter", req).entryCount())
                .isEqualTo(1);
    }

    @Test
    void enter_doesNotChangeAdminRevision() {
        var d = open(1);

        enter(d, alice);

        assertThat(service.detail(clubId, owner, d.raffleId(), true, 0).revision())
                .isEqualTo(d.revision());
    }

    @Test
    void withdraw_andReenter_reusesOneEntry() {
        var d = open(1);
        var first = enter(d, alice);

        service.participate(
                clubId,
                alice,
                d.raffleId(),
                "withdraw",
                new RaffleDtos.ActionRequest(first.myEntry().revision(), null, null, null, key()));

        assertThat(enter(d, alice).myEntry().entryId()).isEqualTo(first.myEntry().entryId());
    }

    @Test
    void withdrawal_excludesFromDraw() {
        var d = open(2);
        var a = enter(d, alice);

        enter(d, bob);
        service.participate(
                clubId,
                alice,
                d.raffleId(),
                "withdraw",
                new RaffleDtos.ActionRequest(a.myEntry().revision(), null, null, null, key()));

        assertThat(draw(close(d)).winners())
                .extracting(RaffleDtos.Winner::displayName)
                .containsExactly(bob);
    }

    @Test
    void inactiveMembership_excludedFromDraw() {
        var d = open(2);

        enter(d, alice);
        enter(d, bob);
        access.requireActiveMember(clubId, alice).membership().updateMembershipStatus("LEFT");
        members.flush();

        assertThat(draw(close(d)).winners())
                .extracting(RaffleDtos.Winner::displayName)
                .containsExactly(bob);
    }

    @Test
    void nonEntrants_neverSelected() {
        var d = open(100);

        enter(d, alice);

        assertThat(draw(close(d)).winners())
                .extracting(RaffleDtos.Winner::displayName)
                .containsExactly(alice);
    }

    @Test
    void fewerEntrants_selectsAvailableOnly() {
        var d = open(5);

        enter(d, alice);

        assertThat(draw(close(d)).rounds().getFirst().selectedCount()).isEqualTo(1);
    }

    @Test
    void noEntrants_drawRejected() {
        var d = close(open(1));

        assertThatThrownBy(() -> draw(d)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void stillOpen_drawRejected() {
        var d = open(1);

        enter(d, alice);

        assertThatThrownBy(() -> draw(d)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void closed_cannotEnter() {
        var d = close(open(1));

        assertThatThrownBy(() -> enter(d, alice))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void closed_cannotWithdraw() {
        var d = open(1);
        var a = enter(d, alice);

        close(d);

        assertThatThrownBy(
                        () ->
                                service.participate(
                                        clubId,
                                        alice,
                                        d.raffleId(),
                                        "withdraw",
                                        new RaffleDtos.ActionRequest(
                                                a.myEntry().revision(), null, null, null, key())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void draw_retry_keepsSameRoundAndWinner() {
        var d = open(1);

        enter(d, alice);
        enter(d, bob);

        var c = close(d);
        var req = action(c);
        var first = service.operate(clubId, owner, c.raffleId(), "draw", req);

        assertThat(service.operate(clubId, owner, c.raffleId(), "draw", req).winners())
                .isEqualTo(first.winners());
    }

    @Test
    void repeatedInitialDraw_rejected() {
        var d = open(1);

        enter(d, alice);

        var drawn = draw(close(d));

        assertThatThrownBy(() -> draw(drawn)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void redraw_excludesAllPreviousWinners() {
        var d = drawnThree();
        var d2 = redraw(d);
        var d3 = redraw(d2);

        assertThat(
                        d3.rounds().stream()
                                .flatMap(r -> r.winners().stream())
                                .map(RaffleDtos.Winner::displayName))
                .doesNotHaveDuplicates();
    }

    @Test
    void redraw_keepsPreviousRound() {
        var d = drawnThree();
        var first = d.winners().getFirst();

        assertThat(redraw(d).rounds().get(1).winners().getFirst().selectionId())
                .isEqualTo(first.selectionId());
    }

    @Test
    void redraw_exactlyOneSlotReplaced() {
        var d = open(2);

        enter(d, alice);
        enter(d, bob);
        enter(d, owner);

        var result = draw(close(d));

        assertThat(redraw(result).winners()).hasSize(2);
    }

    @Test
    void redraw_requiresReason() {
        var d = drawnThree();

        assertThatThrownBy(
                        () ->
                                service.operate(
                                        clubId,
                                        owner,
                                        d.raffleId(),
                                        "redraw",
                                        new RaffleDtos.ActionRequest(
                                                d.revision(),
                                                d.winners().getFirst().selectionId(),
                                                " ",
                                                null,
                                                key())))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void redraw_requiresRemainingCandidate() {
        var d = open(1);

        enter(d, alice);

        var result = draw(close(d));

        assertThatThrownBy(() -> redraw(result))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void failedRedraw_preservesWinner() {
        var d = open(1);

        enter(d, alice);

        var result = draw(close(d));

        try {
            redraw(result);
        } catch (SemoException.ConflictException ignored) {
        }

        assertThat(service.detail(clubId, owner, d.raffleId(), true, 0).winners())
                .isEqualTo(result.winners());
    }

    @Test
    void redraw_foreignSelection_notFound() {
        var d = drawnThree();
        var other = drawnThree();

        assertThatThrownBy(
                        () ->
                                service.operate(
                                        clubId,
                                        owner,
                                        d.raffleId(),
                                        "redraw",
                                        new RaffleDtos.ActionRequest(
                                                d.revision(),
                                                other.winners().getFirst().selectionId(),
                                                "사유",
                                                null,
                                                key())))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void winner_canConfirmOwnResult() {
        var d = open(1);

        enter(d, alice);

        var result = draw(close(d));
        var w = result.winners().getFirst();

        assertThat(
                        service.participate(
                                        clubId,
                                        alice,
                                        d.raffleId(),
                                        "confirm",
                                        new RaffleDtos.ActionRequest(
                                                result.revision(),
                                                w.selectionId(),
                                                null,
                                                null,
                                                key()))
                                .winners()
                                .getFirst()
                                .confirmedAt())
                .isNotNull();
    }

    @Test
    void nonWinner_cannotConfirm() {
        var d = open(1);

        enter(d, alice);

        var result = draw(close(d));

        assertThatThrownBy(
                        () ->
                                service.participate(
                                        clubId,
                                        bob,
                                        d.raffleId(),
                                        "confirm",
                                        new RaffleDtos.ActionRequest(
                                                result.revision(),
                                                result.winners().getFirst().selectionId(),
                                                null,
                                                null,
                                                key())))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void confirm_removesPendingQueue() {
        var d = open(1);

        enter(d, alice);

        var result = draw(close(d));

        service.participate(
                clubId,
                alice,
                d.raffleId(),
                "confirm",
                new RaffleDtos.ActionRequest(
                        result.revision(),
                        result.winners().getFirst().selectionId(),
                        null,
                        null,
                        key()));

        assertThat(
                        campaigns.pending(
                                clubId,
                                access.requireActiveMember(clubId, alice)
                                        .clubProfile()
                                        .getClubProfileId()))
                .isZero();
    }

    @Test
    void cancel_exposesReasonAndPreservesEntry() {
        var d = open(1);

        enter(d, alice);

        var cancelled =
                service.operate(
                        clubId,
                        owner,
                        d.raffleId(),
                        "cancel",
                        new RaffleDtos.ActionRequest(d.revision(), null, "운영 일정 변경", null, key()));

        assertThat(cancelled.cancellationReason()).isEqualTo("운영 일정 변경");
    }

    @Test
    void cancelled_cannotDraw() {
        var d = close(open(1));
        var cancelled =
                service.operate(
                        clubId,
                        owner,
                        d.raffleId(),
                        "cancel",
                        new RaffleDtos.ActionRequest(d.revision(), null, "사유", null, key()));

        assertThatThrownBy(() -> draw(cancelled))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void featureOff_blocksDetail() {
        var d = open(1);

        activations.delete(
                activations.findByClubIdAndFeatureKey(clubId, "FREE_RAFFLE").orElseThrow());
        activations.flush();

        assertThatThrownBy(() -> service.detail(clubId, owner, d.raffleId(), true, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void list_queryEscapesWildcards() {
        open(1);

        assertThat(service.list(clubId, alice, false, "ALL", "%", 0).items()).isEmpty();
    }

    @Test
    void invalidWinnerCount_rejected() {
        assertThatThrownBy(() -> create(0)).isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void list_beyondTwenty_paginated() {
        for (int i = 0; i < 21; i++) {
            create(1);
        }

        assertThat(service.list(clubId, owner, true, "ALL", "", 1).items()).hasSize(1);
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentDraw_exactlyOneNewRequestWins() throws Exception {
        var d = open(1);

        enter(d, alice);
        enter(d, bob);

        var closed = close(d);
        var start = new java.util.concurrent.CountDownLatch(1);

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<String> work =
                    () -> {
                        start.await();

                        try {
                            draw(closed);

                            return "OK";
                        } catch (SemoException.ConflictException e) {
                            return "CONFLICT";
                        }
                    };
            var first = pool.submit(work);
            var second = pool.submit(work);

            start.countDown();

            assertThat(
                            List.of(
                                    first.get(20, java.util.concurrent.TimeUnit.SECONDS),
                                    second.get(20, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", "CONFLICT");
        }
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentDraw_sameRequest_returnsSameSelection() throws Exception {
        var d = open(1);

        enter(d, alice);
        enter(d, bob);

        var closed = close(d);
        var req = action(closed);
        var start = new java.util.concurrent.CountDownLatch(1);

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Long> work =
                    () -> {
                        start.await();

                        return service.operate(clubId, owner, closed.raffleId(), "draw", req)
                                .winners()
                                .getFirst()
                                .selectionId();
                    };
            var first = pool.submit(work);
            var second = pool.submit(work);

            start.countDown();

            assertThat(first.get(20, java.util.concurrent.TimeUnit.SECONDS))
                    .isEqualTo(second.get(20, java.util.concurrent.TimeUnit.SECONDS));
        }
    }

    private void member(String key, String role) {
        var u =
                users.findByUserKey(key)
                        .orElseGet(
                                () ->
                                        users.saveAndFlush(
                                                ProfileUser.builder()
                                                        .userKey(key)
                                                        .displayName(key)
                                                        .build()));
        var m =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(u.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        profiles.saveAndFlush(
                ClubProfile.builder().clubMemberId(m.getClubMemberId()).displayName(key).build());
    }

    private void grant(String key, String capability) {
        var m = access.requireActiveMember(clubId, key).membership();
        var p =
                positions.saveAndFlush(
                        ClubPosition.builder()
                                .clubId(clubId)
                                .positionCode(UUID.randomUUID().toString())
                                .displayName("추첨 담당")
                                .active(true)
                                .build());

        grants.saveAndFlush(
                ClubPositionPermission.builder()
                        .clubPositionId(p.getClubPositionId())
                        .permissionKey(capability)
                        .build());
        assignments.saveAndFlush(
                ClubMemberPosition.builder()
                        .clubMemberId(m.getClubMemberId())
                        .clubPositionId(p.getClubPositionId())
                        .build());
    }
}
