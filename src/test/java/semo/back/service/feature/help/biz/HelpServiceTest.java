package semo.back.service.feature.help.biz;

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
import semo.back.service.feature.help.vo.HelpDtos;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class HelpServiceTest {
    @Autowired HelpService service;
    @Autowired HelpRequestRepository requests;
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
                                        .name("도움 요청 테스트")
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
                        .featureKey("HELP_REQUEST")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {999, 10000})
    void create_dateOutsideDatabaseRange_rejectsBeforePersistence(int year) {
        var input =
                new HelpDtos.RequestInput(
                        "도움", "내용", "", java.time.LocalDate.of(year, 1, 1), null, key());

        assertThatThrownBy(() -> service.save(clubId, alice, null, input))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    private HelpDtos.Detail create() {
        return service.save(
                clubId,
                alice,
                null,
                new HelpDtos.RequestInput(
                        "장비 설치 도움",
                        "테이블 설치에 도움이 필요해요",
                        "체육관",
                        java.time.LocalDate.now(),
                        null,
                        key()));
    }

    private HelpDtos.ActionInput input(HelpDtos.Detail d, Long offer, String note) {
        return new HelpDtos.ActionInput(d.revision(), offer, note, key());
    }

    private HelpDtos.Detail act(String user, HelpDtos.Detail d, String action, String note) {
        return service.action(clubId, user, d.helpRequestId(), action, input(d, null, note));
    }

    private HelpDtos.Detail offered() {
        return act(bob, create(), "offer", "오후에 도울 수 있어요");
    }

    private HelpDtos.Detail selected() {
        var d = offered();

        return service.action(
                clubId,
                alice,
                d.helpRequestId(),
                "select",
                input(d, d.offers().getFirst().offerId(), ""));
    }

    private HelpDtos.Detail completedRequest() {
        return act(bob, act(alice, selected(), "start", ""), "request-completion", "설치를 마쳤어요");
    }

    @Test
    void independent_onlyHelpEnabled_completesFullLifecycle() {
        var d = act(alice, completedRequest(), "confirm", "");

        assertThat(d.status()).isEqualTo("COMPLETED");
    }

    @Test
    void completion_requesterCanAskForMore_helperSeesNote() {
        var d = act(alice, completedRequest(), "continue", "의자도 부탁드려요");

        assertThat(service.detail(clubId, bob, d.helpRequestId(), false, 0, 0).history())
                .extracting(HelpDtos.Event::note)
                .contains("의자도 부탁드려요");
    }

    @Test
    void create_retry_isIdempotent() {
        var r = new HelpDtos.RequestInput("도움", "내용", "", null, null, key());
        var d = service.save(clubId, alice, null, r);

        assertThat(service.save(clubId, alice, null, r).helpRequestId())
                .isEqualTo(d.helpRequestId());
    }

    @Test
    void create_sameKeyDifferentText_conflicts() {
        var r = new HelpDtos.RequestInput("도움", "내용", "", null, null, key());

        service.save(clubId, alice, null, r);

        assertThatThrownBy(
                        () ->
                                service.save(
                                        clubId,
                                        alice,
                                        null,
                                        new HelpDtos.RequestInput(
                                                "변경", "내용", "", null, null, r.requestKey())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void offer_retry_doesNotDuplicate() {
        var d = create();
        var r = input(d, null, "지원");

        service.action(clubId, bob, d.helpRequestId(), "offer", r);

        assertThat(service.action(clubId, bob, d.helpRequestId(), "offer", r).offers()).hasSize(1);
    }

    @Test
    void offer_sameKeyDifferentText_conflicts() {
        var d = create();
        var r = input(d, null, "지원");

        service.action(clubId, bob, d.helpRequestId(), "offer", r);

        assertThatThrownBy(
                        () ->
                                service.action(
                                        clubId,
                                        bob,
                                        d.helpRequestId(),
                                        "offer",
                                        new HelpDtos.ActionInput(
                                                d.revision(), null, "다른 지원", r.requestKey())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void offer_ownerCannotApply() {
        var d = create();

        assertThatThrownBy(() -> act(alice, d, "offer", "지원"))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void offers_unrelatedMember_cannotReadBodiesOrHistory() {
        var d = offered();
        var other = service.detail(clubId, owner, d.helpRequestId(), false, 0, 0);

        assertThat(List.of(other.offers(), other.history()))
                .allSatisfy(items -> assertThat(items).isEmpty());
    }

    @Test
    void offers_otherApplicant_onlySeesOwnProposal() {
        var d = act(owner, offered(), "offer", "두 번째 비공개 제안");

        assertThat(service.detail(clubId, bob, d.helpRequestId(), false, 0, 0).offers())
                .extracting(HelpDtos.Offer::body)
                .containsExactly("오후에 도울 수 있어요");
    }

    @Test
    void selectedHelper_doesNotSeeOtherOffersInHistory() {
        var d = act(owner, offered(), "offer", "다른 회원 비공개 제안");
        var own = service.detail(clubId, bob, d.helpRequestId(), false, 0, 0);

        service.action(
                clubId,
                alice,
                d.helpRequestId(),
                "select",
                input(d, own.offers().getFirst().offerId(), ""));

        assertThat(service.detail(clubId, bob, d.helpRequestId(), false, 0, 0).history())
                .extracting(HelpDtos.Event::note)
                .doesNotContain("다른 회원 비공개 제안");
    }

    @Test
    void admin_memberCannotReadOperationalDetails() {
        var d = offered();

        assertThatThrownBy(() -> service.detail(clubId, bob, d.helpRequestId(), true, 0, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void admin_viewGrant_readsButCannotCancel() {
        grant(bob, "HELP_VIEW");

        var d = create();

        assertThatThrownBy(
                        () ->
                                service.cancelByAdmin(
                                        clubId, bob, d.helpRequestId(), input(d, null, "운영 취소")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void admin_manageGrant_canCancel() {
        grant(bob, "HELP_MANAGE");

        var d = create();

        assertThat(
                        service.cancelByAdmin(
                                        clubId, bob, d.helpRequestId(), input(d, null, "운영 취소"))
                                .status())
                .isEqualTo("CANCELLED");
    }

    @Test
    void admin_cannotChooseForRequester() {
        var d = offered();

        assertThatThrownBy(
                        () ->
                                service.action(
                                        clubId,
                                        owner,
                                        d.helpRequestId(),
                                        "select",
                                        input(d, d.offers().getFirst().offerId(), "")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void confirm_helperCannotConfirmOwnWork() {
        var d = completedRequest();

        assertThatThrownBy(() -> act(bob, d, "confirm", ""))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void completion_requesterCannotSubmitForHelper() {
        var d = act(alice, selected(), "start", "");

        assertThatThrownBy(() -> act(alice, d, "request-completion", "완료"))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void confirm_withoutCompletionRequest_conflicts() {
        var d = selected();

        assertThatThrownBy(() -> act(alice, d, "confirm", ""))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void withdraw_selectedBeforeStart_reopensRecruitment() {
        assertThat(act(bob, selected(), "withdraw", "시간 변경").status()).isEqualTo("OPEN");
    }

    @Test
    void withdraw_afterStart_conflicts() {
        var d = act(alice, selected(), "start", "");

        assertThatThrownBy(() -> act(bob, d, "withdraw", "철회"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void withdraw_thenReapply_preservesSingleOffer() {
        var d = act(bob, offered(), "withdraw", "철회");

        assertThat(act(bob, d, "offer", "다시 지원").offers()).hasSize(1);
    }

    @Test
    void edit_afterOffer_conflicts() {
        var d = offered();

        assertThatThrownBy(
                        () ->
                                service.save(
                                        clubId,
                                        alice,
                                        d.helpRequestId(),
                                        new HelpDtos.RequestInput(
                                                "변경", "본문", "", null, d.revision(), key())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void edit_beforeOffer_preservesId() {
        var d = create();

        assertThat(
                        service.save(
                                        clubId,
                                        alice,
                                        d.helpRequestId(),
                                        new HelpDtos.RequestInput(
                                                "변경", "본문", "", null, d.revision(), key()))
                                .helpRequestId())
                .isEqualTo(d.helpRequestId());
    }

    @Test
    void revision_staleAction_conflicts() {
        var d = create();

        act(bob, d, "offer", "지원");

        assertThatThrownBy(() -> act(alice, d, "cancel", "취소"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void cancel_noReason_rejected() {
        var d = create();

        assertThatThrownBy(() -> act(alice, d, "cancel", " "))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void cancel_completedRequest_conflicts() {
        var d = act(alice, completedRequest(), "confirm", "");

        assertThatThrownBy(() -> act(alice, d, "cancel", "취소"))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void selection_otherRequestOffer_notFound() {
        var d = offered();
        var other = offered();

        assertThatThrownBy(
                        () ->
                                service.action(
                                        clubId,
                                        alice,
                                        d.helpRequestId(),
                                        "select",
                                        input(d, other.offers().getFirst().offerId(), "")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void featureOff_blocksAccessAndRetainsData() {
        var d = create();

        activations.deleteAll();
        activations.flush();

        assertThatThrownBy(() -> service.detail(clubId, alice, d.helpRequestId(), false, 0, 0))
                .isInstanceOf(SemoException.class);
    }

    @Test
    void otherClub_cannotReadRequest() {
        var d = create();
        Long original = clubId;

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
                        .featureKey("HELP_REQUEST")
                        .enabled(true)
                        .sortOrder(0)
                        .build());

        assertThatThrownBy(() -> service.detail(clubId, alice, d.helpRequestId(), false, 0, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        clubId = original;
    }

    @Test
    void list_mine_doesNotIncludeOthers() {
        create();

        assertThat(service.list(clubId, bob, false, "ALL", "MINE", "", 0).items()).isEmpty();
    }

    @Test
    void list_offered_includesOwnApplications() {
        offered();

        assertThat(service.list(clubId, bob, false, "ALL", "OFFERED", "", 0).items()).hasSize(1);
    }

    @Test
    void list_literalWildcard_doesNotMatchEverything() {
        create();

        assertThat(service.list(clubId, bob, false, "ALL", "ALL", "%", 0).items()).isEmpty();
    }

    @Test
    void list_overTwenty_usesSecondPage() {
        for (int i = 0; i < 21; i++) {
            create();
        }

        assertThat(service.list(clubId, bob, false, "ALL", "ALL", "", 1).items()).hasSize(1);
    }

    @Test
    void history_repeatedWithdrawReapply_isPaginated() {
        var d = offered();

        for (int i = 0; i < 11; i++) {
            d = act(bob, d, "withdraw", "철회");
            d = act(bob, d, "offer", "재지원");
        }

        assertThat(service.detail(clubId, alice, d.helpRequestId(), false, 0, 1).history())
                .hasSize(4);
    }

    @Test
    void queue_unselectedApplicant_notPending() {
        var d = act(owner, offered(), "offer", "다른 지원");
        var own = service.detail(clubId, bob, d.helpRequestId(), false, 0, 0);

        service.action(
                clubId,
                alice,
                d.helpRequestId(),
                "select",
                input(d, own.offers().getFirst().offerId(), ""));

        assertThat(
                        requests.countPending(
                                clubId,
                                access.requireActiveMember(clubId, owner)
                                        .clubProfile()
                                        .getClubProfileId(),
                                false))
                .isZero();
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentSelect_sameRevision_onlyOneSucceeds() throws Exception {
        var d = offered();
        var start = new java.util.concurrent.CountDownLatch(1);

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<String> work =
                    () -> {
                        start.await();

                        try {
                            service.action(
                                    clubId,
                                    alice,
                                    d.helpRequestId(),
                                    "select",
                                    input(d, d.offers().getFirst().offerId(), ""));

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
                                .displayName("도움 운영")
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
