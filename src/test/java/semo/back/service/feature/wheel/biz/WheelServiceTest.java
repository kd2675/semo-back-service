package semo.back.service.feature.wheel.biz;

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
import semo.back.service.feature.wheel.vo.WheelDtos;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class WheelServiceTest {
    @Autowired WheelService service;
    @Autowired WheelRecordRepository wheels;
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
    @Autowired WheelEventRepository events;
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
                                        .name("돌림판 테스트")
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
                        .featureKey("RANDOM_WHEEL")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private WheelDtos.SaveRequest request(Long revision) {
        return new WheelDtos.SaveRequest(
                "모임 장소", "자유 선택", List.of("공원", "카페", "체육관"), revision, key());
    }

    private WheelDtos.Detail create() {
        return service.create(clubId, alice, false, request(null));
    }

    private WheelDtos.ActionRequest action(WheelDtos.Detail w) {
        return new WheelDtos.ActionRequest(w.revision(), key());
    }

    private WheelDtos.Detail archive(WheelDtos.Detail w) {
        return service.changeStatus(clubId, alice, w.wheelId(), false, true, action(w));
    }

    private WheelDtos.Spin spin(WheelDtos.Detail w) {
        return service.spin(clubId, bob, w.wheelId(), action(w));
    }

    @Test
    void standalone_memberCreatesAndOtherMemberSpins_success() {
        var w = create();

        assertThat(spin(w).selected()).isIn(w.candidates());
    }

    @Test
    void member_canManageOwnWheel() {
        assertThat(create().canManage()).isTrue();
    }

    @Test
    void otherMember_cannotManageWheel() {
        var w = create();

        assertThat(service.detail(clubId, bob, w.wheelId(), false, 0).canManage()).isFalse();
    }

    @Test
    void otherMember_edit_forbidden() {
        var w = create();

        assertThatThrownBy(() -> service.edit(clubId, bob, w.wheelId(), false, request(0L)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void operator_userRouteCannotEditAnotherAuthor() {
        var w = create();

        assertThatThrownBy(() -> service.edit(clubId, owner, w.wheelId(), false, request(0L)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void operator_adminRouteCanEditAnotherAuthor() {
        var w = create();

        assertThat(service.edit(clubId, owner, w.wheelId(), true, request(0L)).revision())
                .isEqualTo(1);
    }

    @Test
    void ordinaryMember_adminList_forbidden() {
        assertThatThrownBy(() -> service.list(clubId, bob, true, "ALL", "", 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void viewer_cannotCreateInAdminRoute() {
        grant(bob, "WHEEL_VIEW");

        assertThatThrownBy(() -> service.create(clubId, bob, true, request(null)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void viewer_canReadButCannotManage() {
        var w = create();

        grant(bob, "WHEEL_VIEW");

        assertThat(service.detail(clubId, bob, w.wheelId(), true, 0).canManage()).isFalse();
    }

    @Test
    void delegatedManager_canArchiveAnyWheel() {
        var w = create();

        grant(bob, "WHEEL_MANAGE");

        assertThat(service.changeStatus(clubId, bob, w.wheelId(), true, true, action(w)).status())
                .isEqualTo("ARCHIVED");
    }

    @Test
    void create_sameRequest_sameRecord() {
        var req = request(null);
        var w = service.create(clubId, alice, false, req);

        assertThat(service.create(clubId, alice, false, req).wheelId()).isEqualTo(w.wheelId());
    }

    @Test
    void create_sameKeyChangedPayload_conflict() {
        var req = request(null);

        service.create(clubId, alice, false, req);

        assertThatThrownBy(
                        () ->
                                service.create(
                                        clubId,
                                        alice,
                                        false,
                                        new WheelDtos.SaveRequest(
                                                "다름",
                                                "",
                                                req.candidates(),
                                                null,
                                                req.requestKey())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void create_sameKeyOtherActor_conflict() {
        var req = request(null);

        service.create(clubId, alice, false, req);

        assertThatThrownBy(() -> service.create(clubId, bob, false, req))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void spin_sameRequest_returnsExactOriginalResult() {
        var w = create();
        var req = action(w);
        var first = service.spin(clubId, bob, w.wheelId(), req);

        assertThat(service.spin(clubId, bob, w.wheelId(), req)).isEqualTo(first);
    }

    @Test
    void spin_sameRequest_doesNotIncrementCount() {
        var w = create();
        var req = action(w);

        service.spin(clubId, bob, w.wheelId(), req);
        service.spin(clubId, bob, w.wheelId(), req);

        assertThat(service.detail(clubId, alice, w.wheelId(), false, 0).spinCount()).isEqualTo(1);
    }

    @Test
    void spin_sameKeyOtherActor_conflict() {
        var w = create();
        var req = action(w);

        service.spin(clubId, bob, w.wheelId(), req);

        assertThatThrownBy(() -> service.spin(clubId, alice, w.wheelId(), req))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void spin_sameKeyChangedPayload_conflict() {
        var w = create();
        var req = action(w);

        service.spin(clubId, bob, w.wheelId(), req);

        assertThatThrownBy(
                        () ->
                                service.spin(
                                        clubId,
                                        bob,
                                        w.wheelId(),
                                        new WheelDtos.ActionRequest(1L, req.requestKey())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void spin_reusingCreateKey_conflict() {
        var req = request(null);
        var w = service.create(clubId, alice, false, req);

        assertThatThrownBy(
                        () ->
                                service.spin(
                                        clubId,
                                        alice,
                                        w.wheelId(),
                                        new WheelDtos.ActionRequest(0L, req.requestKey())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void edit_preservesHistoricalCandidates() {
        var w = create();
        var first = spin(w);

        service.edit(
                clubId,
                alice,
                w.wheelId(),
                false,
                new WheelDtos.SaveRequest("저녁 메뉴", "", List.of("김밥", "국수"), 0L, key()));

        assertThat(service.detail(clubId, bob, w.wheelId(), false, 0).history().getFirst())
                .isEqualTo(first);
    }

    @Test
    void spin_retryAfterEdit_returnsOriginalSnapshot() {
        var w = create();
        var req = action(w);
        var first = service.spin(clubId, bob, w.wheelId(), req);

        service.edit(clubId, alice, w.wheelId(), false, request(0L));

        assertThat(service.spin(clubId, bob, w.wheelId(), req)).isEqualTo(first);
    }

    @Test
    void spin_newRequestWithStaleRevision_conflict() {
        var w = create();

        service.edit(clubId, alice, w.wheelId(), false, request(0L));

        assertThatThrownBy(() -> spin(w)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void edit_retry_doesNotChangeRevisionTwice() {
        var w = create();
        var req = request(0L);

        service.edit(clubId, alice, w.wheelId(), false, req);

        assertThat(service.edit(clubId, alice, w.wheelId(), false, req).revision()).isEqualTo(1);
    }

    @Test
    void archived_newSpin_rejected() {
        var w = archive(create());

        assertThatThrownBy(() -> spin(w)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void archived_edit_rejected() {
        var w = archive(create());

        assertThatThrownBy(
                        () ->
                                service.edit(
                                        clubId, alice, w.wheelId(), false, request(w.revision())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void archived_oldSpinRetry_returnsOriginal() {
        var w = create();
        var req = action(w);
        var first = service.spin(clubId, bob, w.wheelId(), req);

        archive(w);

        assertThat(service.spin(clubId, bob, w.wheelId(), req)).isEqualTo(first);
    }

    @Test
    void restored_canSpinAgain() {
        var w = archive(create());
        var restored = service.changeStatus(clubId, alice, w.wheelId(), false, false, action(w));

        assertThat(spin(restored).selected()).isIn(w.candidates());
    }

    @Test
    void archive_retry_keepsRevision() {
        var w = create();
        var req = action(w);

        service.changeStatus(clubId, alice, w.wheelId(), false, true, req);

        assertThat(service.changeStatus(clubId, alice, w.wheelId(), false, true, req).revision())
                .isEqualTo(1);
    }

    @Test
    void featureOff_blocksDetail() {
        var w = create();

        activations.delete(
                activations.findByClubIdAndFeatureKey(clubId, "RANDOM_WHEEL").orElseThrow());
        activations.flush();

        assertThatThrownBy(() -> service.detail(clubId, bob, w.wheelId(), false, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void inactiveMember_cannotSpin() {
        var w = create();

        access.requireActiveMember(clubId, bob).membership().updateMembershipStatus("LEFT");
        members.flush();

        assertThatThrownBy(() -> spin(w))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void crossClub_detail_notFound() {
        var w = create();
        var foreign =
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

        clubId = foreign;
        member(bob, "MEMBER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("RANDOM_WHEEL")
                        .enabled(true)
                        .sortOrder(0)
                        .build());

        assertThatThrownBy(() -> service.detail(clubId, bob, w.wheelId(), false, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void list_wildcardEscaped() {
        create();

        assertThat(service.list(clubId, bob, false, "ALL", "%", 0).items()).isEmpty();
    }

    @Test
    void list_paginated() {
        for (int i = 0; i < 21; i++) {
            create();
        }

        assertThat(service.list(clubId, bob, false, "ALL", "", 1).items()).hasSize(1);
    }

    @Test
    void history_paginated() {
        var w = create();

        for (int i = 0; i < 21; i++) {
            spin(w);
        }

        assertThat(service.detail(clubId, bob, w.wheelId(), false, 1).history()).hasSize(1);
    }

    @Test
    void spin_doesNotChangeCandidateRevision() {
        var w = create();

        spin(w);

        assertThat(service.detail(clubId, bob, w.wheelId(), false, 0).revision()).isEqualTo(0);
    }

    @Test
    void invalidPage_rejected() {
        assertThatThrownBy(() -> service.list(clubId, bob, false, "ALL", "", -1))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void duplicateCandidates_rejected() {
        assertInvalid(List.of("카페", " 카페 "));
    }

    @Test
    void caseInsensitiveCandidates_rejected() {
        assertInvalid(List.of("CAFE", "cafe"));
    }

    @Test
    void unicodeEquivalentCandidates_rejected() {
        assertInvalid(List.of("가", "가"));
    }

    @Test
    void tooFewCandidates_rejected() {
        assertInvalid(List.of("한 곳"));
    }

    @Test
    void tooManyCandidates_rejected() {
        assertInvalid(java.util.stream.IntStream.range(0, 31).mapToObj(String::valueOf).toList());
    }

    @Test
    void blankCandidate_rejected() {
        assertInvalid(List.of("카페", " "));
    }

    @Test
    void longCandidate_rejected() {
        assertInvalid(List.of("카페", "가".repeat(81)));
    }

    private void assertInvalid(List<String> choices) {
        assertThatThrownBy(
                        () ->
                                service.create(
                                        clubId,
                                        alice,
                                        false,
                                        new WheelDtos.SaveRequest("제목", "", choices, null, key())))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrent_sameRequest_returnsOneResult() throws Exception {
        var w = create();
        var req = action(w);
        var start = new java.util.concurrent.CountDownLatch(1);

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Long> task =
                    () -> {
                        start.await();

                        return service.spin(clubId, bob, w.wheelId(), req).eventId();
                    };
            var a = pool.submit(task);
            var b = pool.submit(task);

            start.countDown();

            assertThat(a.get(20, java.util.concurrent.TimeUnit.SECONDS))
                    .isEqualTo(b.get(20, java.util.concurrent.TimeUnit.SECONDS));
        }
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrent_distinctRequests_serializedRounds() throws Exception {
        var w = create();
        var start = new java.util.concurrent.CountDownLatch(1);

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Long> task =
                    () -> {
                        start.await();

                        return spin(w).number();
                    };
            var a = pool.submit(task);
            var b = pool.submit(task);

            start.countDown();

            assertThat(
                            List.of(
                                    a.get(20, java.util.concurrent.TimeUnit.SECONDS),
                                    b.get(20, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(1L, 2L);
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
                                .displayName("돌림판 담당")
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
