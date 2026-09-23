package semo.back.service.feature.manitto.biz;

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
import semo.back.service.feature.manitto.vo.ManittoDtos;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class ManittoServiceTest {
    @Autowired ManittoService service;
    @Autowired ManittoCampaignRepository campaigns;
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
    Long clubId;
    String owner, alice, bob, carol;

    @BeforeEach
    void setup() {
        seedFeatureCatalogs(catalog);

        String suffix = UUID.randomUUID().toString();

        owner = "owner-" + suffix;
        alice = "alice-" + suffix;
        bob = "bob-" + suffix;
        carol = "carol-" + suffix;
        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("마니또 테스트")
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
        member(carol, "MEMBER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("MANITTO")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
    }

    @Autowired ManittoParticipantRepository participants;
    @Autowired ManittoExclusionRepository exclusions;

    private String key() {
        return UUID.randomUUID().toString();
    }

    private Long profile(String user) {
        return access.requireActiveMember(clubId, user).clubProfile().getClubProfileId();
    }

    private ManittoDtos.Detail create() {
        return service.create(
                clubId,
                owner,
                new ManittoDtos.CreateInput("가을 마니또", "한 주 동안 서로 응원하고 종료 후 공개해요.", key()));
    }

    private ManittoDtos.ActionInput input(ManittoDtos.Detail d) {
        return new ManittoDtos.ActionInput(d.revision(), key(), "사유", null, true);
    }

    private ManittoDtos.Detail user(String who, ManittoDtos.Detail d, String action) {
        return service.participate(clubId, who, d.manittoId(), action, input(d));
    }

    private ManittoDtos.Detail op(ManittoDtos.Detail d, String action) {
        return service.operate(clubId, owner, d.manittoId(), action, input(d));
    }

    private ManittoDtos.Detail enrolled() {
        var d = create();

        for (String who : List.of(owner, alice, bob, carol)) {
            d = user(who, d, "join");
        }

        return d;
    }

    private ManittoDtos.Detail closed() {
        return op(enrolled(), "close");
    }

    private ManittoDtos.Detail drawn() {
        return op(closed(), "draw");
    }

    private ManittoDtos.Detail conditions(ManittoDtos.Detail d, List<ManittoDtos.Pair> pairs) {
        return service.operate(
                clubId,
                owner,
                d.manittoId(),
                "exclusions",
                new ManittoDtos.ActionInput(d.revision(), key(), null, pairs, null));
    }

    @Test
    void independent_onlyManittoEnabled_fullLifecycleRevealsEveryParticipant() {
        var d = op(op(drawn(), "end"), "reveal");

        assertThat(d.matches()).hasSize(4);
    }

    @Test
    void create_retry_returnsSameId() {
        var r = new ManittoDtos.CreateInput("모집", "안내", key());
        var d = service.create(clubId, owner, r);

        assertThat(service.create(clubId, owner, r).manittoId()).isEqualTo(d.manittoId());
    }

    @Test
    void create_sameKeyDifferentText_conflicts() {
        var r = new ManittoDtos.CreateInput("모집", "안내", key());

        service.create(clubId, owner, r);

        assertThatThrownBy(
                        () ->
                                service.create(
                                        clubId,
                                        owner,
                                        new ManittoDtos.CreateInput("다름", "안내", r.requestKey())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void create_memberWithoutManage_forbidden() {
        assertThatThrownBy(
                        () ->
                                service.create(
                                        clubId,
                                        alice,
                                        new ManittoDtos.CreateInput("모집", "안내", key())))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void join_withoutConsent_rejected() {
        var d = create();

        assertThatThrownBy(
                        () ->
                                service.participate(
                                        clubId,
                                        alice,
                                        d.manittoId(),
                                        "join",
                                        new ManittoDtos.ActionInput(
                                                d.revision(), key(), null, null, false)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void join_retry_doesNotDuplicate() {
        var d = create();
        var r = input(d);

        service.participate(clubId, alice, d.manittoId(), "join", r);

        assertThat(service.participate(clubId, alice, d.manittoId(), "join", r).participantCount())
                .isEqualTo(1);
    }

    @Test
    void join_secondMemberFromSameRevision_succeeds() {
        var d = create();

        user(alice, d, "join");

        assertThat(user(bob, d, "join").participantCount()).isEqualTo(2);
    }

    @Test
    void join_closed_conflicts() {
        var d = closed();

        assertThatThrownBy(() -> user(alice, d, "join"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void withdraw_andReapply_preserveOneRow() {
        var d = user(alice, user(alice, create(), "join"), "withdraw");

        user(alice, d, "join");

        assertThat(participants.findByManittoIdAndActiveTrueOrderByParticipantId(d.manittoId()))
                .hasSize(1);
    }

    @Test
    void withdraw_afterDraw_conflicts() {
        var d = drawn();

        assertThatThrownBy(() -> user(alice, d, "withdraw"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void draw_requiresClosedState() {
        var d = enrolled();

        assertThatThrownBy(() -> op(d, "draw")).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void draw_requiresAtLeastTwo() {
        var d = op(user(alice, create(), "join"), "close");

        assertThatThrownBy(() -> op(d, "draw"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void draw_noSelfAndUniqueReceivers() {
        var d = drawn();
        var rows = participants.findByManittoIdAndActiveTrueOrderByParticipantId(d.manittoId());

        assertThat(rows)
                .allSatisfy(p -> assertThat(p.getTargetProfileId()).isNotEqualTo(p.getProfileId()));
    }

    @Test
    void draw_allParticipantsReceiveExactlyOnce() {
        var d = drawn();
        var rows = participants.findByManittoIdAndActiveTrueOrderByParticipantId(d.manittoId());

        assertThat(rows.stream().map(ManittoParticipant::getTargetProfileId))
                .containsExactlyInAnyOrderElementsOf(
                        rows.stream().map(ManittoParticipant::getProfileId).toList());
    }

    @Test
    void draw_symmetricExclusionRespected() {
        var d =
                op(
                        conditions(
                                closed(),
                                List.of(new ManittoDtos.Pair(profile(alice), profile(bob)))),
                        "draw");

        assertThat(participants.findByManittoIdAndActiveTrueOrderByParticipantId(d.manittoId()))
                .allSatisfy(
                        p -> {
                            if (p.getProfileId().equals(profile(alice))) {
                                assertThat(p.getTargetProfileId()).isNotEqualTo(profile(bob));
                            }

                            if (p.getProfileId().equals(profile(bob))) {
                                assertThat(p.getTargetProfileId()).isNotEqualTo(profile(alice));
                            }
                        });
    }

    @Test
    void draw_impossible_doesNotPersistAnyPartialResult() {
        var d = closed();

        d =
                conditions(
                        d,
                        List.of(
                                new ManittoDtos.Pair(profile(owner), profile(alice)),
                                new ManittoDtos.Pair(profile(owner), profile(bob)),
                                new ManittoDtos.Pair(profile(owner), profile(carol))));

        var current = d;

        assertThatThrownBy(() -> op(current, "draw"))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(participants.findByManittoIdAndActiveTrueOrderByParticipantId(d.manittoId()))
                .allSatisfy(p -> assertThat(p.getTargetProfileId()).isNull());
    }

    @Test
    void exclusions_notParticipant_rejected() {
        var d = closed();

        assertThatThrownBy(
                        () ->
                                conditions(
                                        d,
                                        List.of(
                                                new ManittoDtos.Pair(
                                                        profile(alice), Long.MAX_VALUE))))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void exclusions_self_rejected() {
        var d = closed();

        assertThatThrownBy(
                        () ->
                                conditions(
                                        d,
                                        List.of(
                                                new ManittoDtos.Pair(
                                                        profile(alice), profile(alice)))))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void exclusions_reverseDuplicate_rejected() {
        var d = closed();

        assertThatThrownBy(
                        () ->
                                conditions(
                                        d,
                                        List.of(
                                                new ManittoDtos.Pair(profile(alice), profile(bob)),
                                                new ManittoDtos.Pair(
                                                        profile(bob), profile(alice)))))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void draw_retry_keepsSameAssignments() {
        var d = closed();
        var r = input(d);

        service.operate(clubId, owner, d.manittoId(), "draw", r);

        var before =
                participants
                        .findByManittoIdAndActiveTrueOrderByParticipantId(d.manittoId())
                        .stream()
                        .map(ManittoParticipant::getTargetProfileId)
                        .toList();

        service.operate(clubId, owner, d.manittoId(), "draw", r);

        assertThat(
                        participants
                                .findByManittoIdAndActiveTrueOrderByParticipantId(d.manittoId())
                                .stream()
                                .map(ManittoParticipant::getTargetProfileId))
                .containsExactlyElementsOf(before);
    }

    @Test
    void draw_secondNewRequest_cannotRedraw() {
        var d = drawn();

        assertThatThrownBy(() -> op(d, "draw")).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void draw_departedMember_excluded() {
        var d = closed();

        access.requireActiveMember(clubId, carol).membership().updateMembershipStatus("LEFT");
        members.flush();

        assertThat(op(d, "draw").participantCount()).isEqualTo(3);
    }

    @Test
    void private_adminCannotSeeMappings() {
        var d = drawn();

        assertThat(List.of(d.matches(), d.myTarget() == null ? List.of() : List.of(d.myTarget())))
                .allSatisfy(v -> assertThat(v).isEmpty());
    }

    @Test
    void private_memberMustConfirmBeforeTargetAppears() {
        var d = drawn();

        assertThat(service.detail(clubId, alice, d.manittoId(), false, 0).myTarget()).isNull();
    }

    @Test
    void private_confirmOnlyOwnTarget() {
        var d = user(alice, drawn(), "confirm");

        assertThat(d.myTarget()).isNotBlank();
        assertThat(List.of(d.matches(), d.participants(), d.exclusions()))
                .allSatisfy(v -> assertThat(v).isEmpty());
    }

    @Test
    void private_otherMemberCannotSeeConfirmedTarget() {
        var d = user(alice, drawn(), "confirm");

        assertThat(service.detail(clubId, bob, d.manittoId(), false, 0).myTarget()).isNull();
    }

    @Test
    void private_ownerParticipantUsesMemberScreenOnly() {
        var d = user(owner, drawn(), "confirm");

        assertThat(service.detail(clubId, owner, d.manittoId(), true, 0).myTarget()).isNull();
    }

    @Test
    void confirm_notParticipant_forbidden() {
        var d = op(op(user(alice, user(bob, create(), "join"), "join"), "close"), "draw");

        assertThatThrownBy(() -> user(owner, d, "confirm"))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void end_doesNotReveal() {
        assertThat(op(drawn(), "end").matches()).isEmpty();
    }

    @Test
    void reveal_requiresEnd() {
        var d = drawn();

        assertThatThrownBy(() -> op(d, "reveal"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void reveal_memberCannotOperate() {
        var d = op(drawn(), "end");

        assertThatThrownBy(() -> service.operate(clubId, alice, d.manittoId(), "reveal", input(d)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void cancel_requiresReason() {
        var d = create();

        assertThatThrownBy(
                        () ->
                                service.operate(
                                        clubId,
                                        owner,
                                        d.manittoId(),
                                        "cancel",
                                        new ManittoDtos.ActionInput(
                                                d.revision(), key(), " ", null, null)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void cancel_hidesPreviouslyConfirmedTarget() {
        var d = op(user(alice, drawn(), "confirm"), "cancel");

        assertThat(service.detail(clubId, alice, d.manittoId(), false, 0).myTarget()).isNull();
    }

    @Test
    void cancel_revealedIsIrreversible() {
        var d = op(op(drawn(), "end"), "reveal");

        assertThatThrownBy(() -> op(d, "cancel"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void revision_staleAdminRequest_conflicts() {
        var d = create();

        user(alice, d, "join");

        assertThatThrownBy(() -> op(d, "close"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void requestKey_reusedByAnotherActor_conflicts() {
        var d = create();
        var r = input(d);

        service.participate(clubId, alice, d.manittoId(), "join", r);

        assertThatThrownBy(() -> service.participate(clubId, bob, d.manittoId(), "join", r))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void admin_viewGrant_cannotOperate() {
        grant(alice, "MANITTO_VIEW");

        var d = create();

        assertThatThrownBy(() -> service.operate(clubId, alice, d.manittoId(), "close", input(d)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void admin_manageGrant_canOperate() {
        grant(alice, "MANITTO_MANAGE");

        var d = create();

        assertThat(service.operate(clubId, alice, d.manittoId(), "close", input(d)).status())
                .isEqualTo("CLOSED");
    }

    @Test
    void featureOff_blocksReadAndPreservesRecords() {
        var d = drawn();

        activations.deleteAll();
        activations.flush();

        assertThatThrownBy(() -> service.detail(clubId, alice, d.manittoId(), false, 0))
                .isInstanceOf(SemoException.class);
        assertThat(campaigns.findById(d.manittoId())).isPresent();
    }

    @Test
    void otherClub_cannotRead() {
        var d = create();

        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("다른 모임")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .active(true)
                                        .build())
                        .getClubId();
        member(alice, "OWNER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("MANITTO")
                        .enabled(true)
                        .sortOrder(0)
                        .build());

        assertThatThrownBy(() -> service.detail(clubId, alice, d.manittoId(), false, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void list_overTwenty_paginates() {
        for (int i = 0; i < 21; i++) {
            create();
        }

        assertThat(service.list(clubId, alice, false, "ALL", "", 1).items()).hasSize(1);
    }

    @Test
    void list_literalWildcardEscaped() {
        create();

        assertThat(service.list(clubId, alice, false, "ALL", "%", 0).items()).isEmpty();
    }

    @Test
    void queue_unconfirmedAssignmentOnly() {
        var d = drawn();

        user(alice, d, "confirm");

        assertThat(campaigns.countPending(clubId, profile(alice), false)).isZero();
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentDraw_sameRevision_oneCommit() throws Exception {
        var d = closed();
        var start = new java.util.concurrent.CountDownLatch(1);

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<String> work =
                    () -> {
                        start.await();

                        try {
                            op(d, "draw");

                            return "OK";
                        } catch (SemoException.ConflictException e) {
                            return "CONFLICT";
                        }
                    };
            var a = pool.submit(work);
            var b = pool.submit(work);

            start.countDown();

            assertThat(
                            List.of(
                                    a.get(20, java.util.concurrent.TimeUnit.SECONDS),
                                    b.get(20, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", "CONFLICT");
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
                                .displayName("마니또 운영")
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
