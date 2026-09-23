package semo.back.service.feature.guest.biz;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.guest.vo.GuestDtos.*;
import semo.back.service.feature.publiccontent.biz.ClubPublicContentService;

import java.time.*;
import java.util.*;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:guest_service_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:guest_service_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "logging.level.org.hibernate.SQL=WARN",
            "spring.jpa.show-sql=false"
        })
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClubGuestServiceTest {
    @Autowired ClubGuestService service;
    @Autowired GuestSessionRepository sessions;
    @Autowired GuestApplicationRepository applications;
    @Autowired ClubScheduleEventRepository events;
    @Autowired GuestScheduleNotifier notifier;
    @Autowired ClubRepository clubs;
    @Autowired ProfileUserRepository users;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubFeatureRepository activations;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ClubNotificationRepository notifications;
    @Autowired ClubPublicContentService feed;
    String owner, member, alice, bob;
    Long club;

    LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    String uuid() {
        return UUID.randomUUID().toString();
    }

    ProfileUser user(String key) {
        return users.findByUserKey(key).orElseThrow();
    }

    @BeforeEach
    void setup() {
        seedFeatureCatalogs(catalog);

        String suffix = uuid();

        owner = "owner-" + suffix;
        member = "member-" + suffix;
        alice = "alice-" + suffix;
        bob = "bob-" + suffix;
        club =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("게스트 모임")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("APPROVAL")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("서울 마포")
                                        .active(true)
                                        .build())
                        .getClubId();

        for (String key : List.of(owner, member, alice, bob)) {
            users.saveAndFlush(ProfileUser.builder().userKey(key).displayName(key).build());
        }

        join(owner, "OWNER");
        join(member, "MEMBER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(club)
                        .featureKey("SCHEDULE_MANAGE")
                        .enabled(true)
                        .sortOrder(1)
                        .build());
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(club)
                        .featureKey("GUEST_VISIT")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
    }

    void join(String key, String role) {
        var m =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(club)
                                .profileId(user(key).getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(now())
                                .build());

        profiles.saveAndFlush(
                ClubProfile.builder().clubMemberId(m.getClubMemberId()).displayName(key).build());
    }

    Input input(String target) {
        return new Input(
                uuid(),
                target == null ? null : user(target).getProfileId(),
                now().plusDays(3).withNano(0),
                now().plusDays(3).plusHours(2).withNano(0),
                "처음 참여합니다",
                null);
    }

    Application apply() {
        return service.apply(club, alice, input(null), false);
    }

    Command command(Application a) {
        return new Command(a.revision(), "확인했습니다", "승인자만 보는 집결 장소");
    }

    ClubScheduleEvent event(boolean allowed) {
        return events.saveAndFlush(
                ClubScheduleEvent.builder()
                        .clubId(club)
                        .authorClubProfileId(1L)
                        .title("주말 운동")
                        .categoryKey("GENERAL")
                        .startAt(now().plusDays(4).withNano(0))
                        .endAt(now().plusDays(4).plusHours(1).withNano(0))
                        .guestApplicationsEnabled(allowed)
                        .visibilityStatus("MEMBERS")
                        .eventStatus("ACTIVE")
                        .locationLabel("비공개 장소")
                        .build());
    }

    Input selected(ClubScheduleEvent e) {
        return new Input(uuid(), null, null, null, "일정 신청", e.getEventId());
    }

    @Test
    void apply_directTime_createsPendingWithoutSession() {
        var a = apply();

        assertThat(a.status()).isEqualTo("PENDING");
        assertThat(sessions.count()).isZero();
    }

    @Test
    void apply_retry_returnsSameRequest() {
        var in = input(null);
        var a = service.apply(club, alice, in, false);

        assertThat(service.apply(club, alice, in, false).applicationId())
                .isEqualTo(a.applicationId());
    }

    @Test
    void apply_reusedKeyChangedBody_rejects() {
        var in = input(null);

        service.apply(club, alice, in, false);

        assertThatThrownBy(
                        () ->
                                service.apply(
                                        club,
                                        alice,
                                        new Input(
                                                in.requestKey(),
                                                null,
                                                in.startsAt(),
                                                in.endsAt(),
                                                "변경",
                                                null),
                                        false))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void apply_sameTime_rejectsDuplicate() {
        var in = input(null);

        service.apply(club, alice, in, false);

        assertThatThrownBy(
                        () ->
                                service.apply(
                                        club,
                                        alice,
                                        new Input(
                                                uuid(), null, in.startsAt(), in.endsAt(), "", null),
                                        false))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void apply_memberOnBehalf_notifiesTarget() {
        var a = service.apply(club, member, input(alice), true);

        assertThat(a.memberSubmitted()).isTrue();
        assertThat(service.mine(alice, 0).items())
                .extracting(Application::applicationId)
                .contains(a.applicationId());
    }

    @Test
    void apply_ownerOnBehalf_stillNeedsApproval() {
        assertThat(service.apply(club, owner, input(alice), true).status()).isEqualTo("PENDING");
    }

    @Test
    void apply_currentMember_rejects() {
        assertThatThrownBy(() -> service.apply(club, member, input(null), false))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void apply_outsiderOnBehalf_rejects() {
        assertThatThrownBy(() -> service.apply(club, bob, input(alice), true))
                .isInstanceOf(SemoException.class);
    }

    @Test
    void candidates_search_excludesMembers() {
        assertThat(service.candidates(club, member, "owner", 0).items()).isEmpty();
    }

    @Test
    void candidates_shortSearch_rejects() {
        assertThatThrownBy(() -> service.candidates(club, member, "a", 0))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void policy_proxyDisabled_blocksMember() {
        service.policy(club, owner, new Policy(3, false, 0));

        assertThatThrownBy(() -> service.apply(club, member, input(alice), true))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void detail_otherGuest_denies() {
        var a = apply();

        assertThatThrownBy(() -> service.detail(club, a.applicationId(), bob, false, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void review_member_denies() {
        var a = apply();

        assertThatThrownBy(
                        () ->
                                service.review(
                                        club, a.applicationId(), member, "approve", command(a)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void review_approved_showsGuideOnlyToTargetAndAdmin() {
        var a = service.apply(club, member, input(alice), true);

        service.review(club, a.applicationId(), owner, "approve", command(a));

        assertThat(service.detail(club, a.applicationId(), alice, false, false).meetingGuide())
                .contains("집결");
        assertThat(service.detail(club, a.applicationId(), member, false, true).meetingGuide())
                .isNull();
    }

    @Test
    void withdraw_afterApproval_rejects() {
        var a = service.apply(club, member, input(alice), true);
        var approved = service.review(club, a.applicationId(), owner, "approve", command(a));

        assertThatThrownBy(
                        () ->
                                service.cancel(
                                        club, a.applicationId(), member, command(approved), true))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void cancel_targetCanCancelMemberRequest() {
        var a = service.apply(club, member, input(alice), true);

        assertThat(service.cancel(club, a.applicationId(), alice, command(a), false).status())
                .isEqualTo("CANCELLED");
    }

    @Test
    void apply_memberCannotOverrideTargetCancellation() {
        var in = input(alice);
        var a = service.apply(club, member, in, true);

        service.cancel(club, a.applicationId(), alice, command(a), false);

        assertThatThrownBy(
                        () ->
                                service.apply(
                                        club,
                                        member,
                                        new Input(
                                                uuid(),
                                                in.profileId(),
                                                in.startsAt(),
                                                in.endsAt(),
                                                "",
                                                null),
                                        true))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void review_staleRevision_conflicts() {
        var a = apply();

        service.review(club, a.applicationId(), owner, "approve", command(a));

        assertThatThrownBy(
                        () -> service.review(club, a.applicationId(), owner, "reject", command(a)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void review_joinedMeanwhile_rejectsApproval() {
        var a = apply();

        join(alice, "MEMBER");

        assertThatThrownBy(
                        () -> service.review(club, a.applicationId(), owner, "approve", command(a)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void review_quota_rechecksAtApproval() {
        service.policy(club, owner, new Policy(1, true, 0));

        var first = apply();
        var in = input(null);
        var second =
                service.apply(
                        club,
                        alice,
                        new Input(
                                uuid(),
                                null,
                                in.startsAt().plusDays(1),
                                in.endsAt().plusDays(1),
                                "",
                                null),
                        false);

        service.review(club, first.applicationId(), owner, "approve", command(first));

        assertThatThrownBy(
                        () ->
                                service.review(
                                        club,
                                        second.applicationId(),
                                        owner,
                                        "approve",
                                        command(second)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"attended", "no-show"})
    void review_approvalIsFinal_rejectsAttendanceActions(String action) {
        var a = apply();
        var approved = service.review(club, a.applicationId(), owner, "approve", command(a));

        assertThatThrownBy(
                        () ->
                                service.review(
                                        club, a.applicationId(), owner, action, command(approved)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void review_approved_cannotRejectAgain() {
        var a = apply();
        var approved = service.review(club, a.applicationId(), owner, "approve", command(a));

        assertThatThrownBy(
                        () ->
                                service.review(
                                        club,
                                        a.applicationId(),
                                        owner,
                                        "reject",
                                        command(approved)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void limit_pastApproval_stillCounts() {
        service.policy(club, owner, new Policy(1, true, 0));

        var a = apply();

        service.review(club, a.applicationId(), owner, "approve", command(a));

        var row = applications.findById(a.applicationId()).orElseThrow();

        row.setStartsAt(now().minusDays(2));
        row.setEndsAt(now().minusDays(1));
        applications.saveAndFlush(row);

        assertThatThrownBy(() -> apply()).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void schedules_listsOnlyOptedIn() {
        event(false);

        var e = event(true);

        assertThat(service.schedules(club, alice, 0).items())
                .extracting(ScheduleOption::eventId)
                .containsExactly(e.getEventId());
    }

    @Test
    void apply_schedule_usesStoredTime() {
        var e = event(true);
        var a =
                service.apply(
                        club,
                        alice,
                        new Input(uuid(), null, now().minusDays(1), null, "", e.getEventId()),
                        false);

        assertThat(a.startsAt()).isEqualTo(e.getStartAt());
    }

    @Test
    void apply_scheduleNotAllowed_rejects() {
        var e = event(false);

        assertThatThrownBy(() -> service.apply(club, alice, selected(e), false))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void apply_crossClubSchedule_rejects() {
        var e = event(true);
        var other =
                clubs.saveAndFlush(
                        Club.builder()
                                .name("다른 모임")
                                .regionLabel("전국")
                                .regionScope("NATIONWIDE")
                                .visibilityStatus("PUBLIC")
                                .membershipPolicy("OPEN")
                                .active(true)
                                .build());

        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(other.getClubId())
                        .featureKey("GUEST_VISIT")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(other.getClubId())
                        .featureKey("SCHEDULE_MANAGE")
                        .enabled(true)
                        .sortOrder(1)
                        .build());

        assertThatThrownBy(() -> service.apply(other.getClubId(), alice, selected(e), false))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void review_deletedSchedule_blocksApprovalAndPreservesSnapshot() {
        var e = event(true);
        var a = service.apply(club, alice, selected(e), false);

        events.delete(e);
        events.flush();

        assertThat(service.detail(club, a.applicationId(), alice, false, false).scheduleChanged())
                .isTrue();
        assertThatThrownBy(
                        () -> service.review(club, a.applicationId(), owner, "approve", command(a)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void notifier_deletedSchedule_advancesRevision() {
        var e = event(true);
        var a = service.apply(club, alice, selected(e), false);

        notifier.changed(e, null);

        assertThat(applications.findById(a.applicationId()).orElseThrow().getRevision())
                .isEqualTo(a.revision() + 1);
    }

    @Test
    void featureDisabled_preservesOwnHistoryAndCancellation() {
        var a = apply();

        activations
                .findByClubIdAndFeatureKey(club, "GUEST_VISIT")
                .ifPresent(
                        x -> {
                            activations.delete(x);
                            activations.flush();
                        });

        assertThat(service.mine(alice, 0).items()).hasSize(1);
        assertThat(service.cancel(club, a.applicationId(), alice, command(a), false).status())
                .isEqualTo("CANCELLED");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void apply_scheduleWithoutDuration_preservesExistingEnd(boolean unknownEnd) {
        var start = now().plusDays(5).toLocalDate().atStartOfDay();
        var e =
                events.saveAndFlush(
                        ClubScheduleEvent.builder()
                                .clubId(club)
                                .authorClubProfileId(1L)
                                .title("날짜로 정한 일정")
                                .categoryKey("GENERAL")
                                .startAt(start)
                                .endAt(unknownEnd ? null : start)
                                .guestApplicationsEnabled(true)
                                .visibilityStatus("MEMBERS")
                                .eventStatus("ACTIVE")
                                .build());

        assertThat(service.apply(club, alice, selected(e), false).endsAt()).isEqualTo(e.getEndAt());
    }

    Input external(String name, String contact) {
        return new Input(
                uuid(),
                null,
                now().plusDays(3).withNano(0),
                now().plusDays(3).plusHours(1).withNano(0),
                "초대한 지인",
                null,
                name,
                contact);
    }

    @Test
    void apply_external_hasNoAccount() {
        var a = service.apply(club, member, external("지인", ""), true);

        assertThat(applications.findById(a.applicationId()).orElseThrow().getProfileId()).isNull();
    }

    @Test
    void apply_external_withoutContact_allowed() {
        assertThat(service.apply(club, member, external("지인", null), true).externalGuest())
                .isTrue();
    }

    @Test
    void apply_external_blankName_rejects() {
        assertThatThrownBy(() -> service.apply(club, member, external("  ", ""), true))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void apply_external_anonymousSelfPath_rejects() {
        assertThatThrownBy(() -> service.apply(club, alice, external("지인", ""), false))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void apply_external_mixedAccountAndName_rejects() {
        var in = external("지인", "");

        assertThatThrownBy(
                        () ->
                                service.apply(
                                        club,
                                        member,
                                        new Input(
                                                in.requestKey(),
                                                user(alice).getProfileId(),
                                                in.startsAt(),
                                                in.endsAt(),
                                                "",
                                                null,
                                                "지인",
                                                ""),
                                        true))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void apply_external_retry_isIdempotent() {
        var in = external("지인", "연락처");
        var a = service.apply(club, member, in, true);

        assertThat(service.apply(club, member, in, true).applicationId())
                .isEqualTo(a.applicationId());
    }

    @Test
    void apply_external_samePersonAndTime_blocksDuplicate() {
        var in = external("지인", "연락처");

        service.apply(club, member, in, true);

        assertThatThrownBy(
                        () ->
                                service.apply(
                                        club,
                                        member,
                                        new Input(
                                                uuid(),
                                                null,
                                                in.startsAt(),
                                                in.endsAt(),
                                                "",
                                                null,
                                                "지인",
                                                "연락처"),
                                        true))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void apply_external_differentPeopleSameTime_allowed() {
        var in = external("지인1", "");

        service.apply(club, member, in, true);

        assertThat(
                        service.apply(
                                        club,
                                        member,
                                        new Input(
                                                uuid(),
                                                null,
                                                in.startsAt(),
                                                in.endsAt(),
                                                "",
                                                null,
                                                "지인2",
                                                ""),
                                        true)
                                .name())
                .isEqualTo("지인2");
    }

    @Test
    void mine_external_visibleToSubmitter() {
        var a = service.apply(club, member, external("지인", ""), true);

        assertThat(service.mine(member, 0).items())
                .extracting(Application::applicationId)
                .contains(a.applicationId());
    }

    @Test
    void detail_external_otherMemberDenied() {
        var a = service.apply(club, member, external("지인", "개인 연락처"), true);

        assertThatThrownBy(() -> service.detail(club, a.applicationId(), owner, false, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void approval_external_deliversGuideToSubmitter() {
        var a = service.apply(club, member, external("지인", "개인 연락처"), true);

        service.review(club, a.applicationId(), owner, "approve", command(a));

        assertThat(service.detail(club, a.applicationId(), member, false, true).meetingGuide())
                .contains("집결");
    }

    @Test
    void cancel_external_approvedSubmitterAllowed() {
        var a = service.apply(club, member, external("지인", ""), true);
        var approved = service.review(club, a.applicationId(), owner, "approve", command(a));

        assertThat(
                        service.cancel(club, a.applicationId(), member, command(approved), true)
                                .status())
                .isEqualTo("CANCELLED");
    }

    @Test
    void cancel_external_otherAccountDenied() {
        var a = service.apply(club, member, external("지인", ""), true);

        assertThatThrownBy(() -> service.cancel(club, a.applicationId(), bob, command(a), false))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void external_scheduleChange_notifiesSubmitter() {
        var e = event(true);
        var a =
                service.apply(
                        club,
                        member,
                        new Input(uuid(), null, null, null, "", e.getEventId(), "지인", ""),
                        true);

        notifier.changed(e, null);

        assertThat(
                        notifications.findAll().stream()
                                .filter(
                                        n ->
                                                n.getProfileId().equals(user(member).getProfileId())
                                                        && n.getResourceId()
                                                                .equals(a.applicationId())
                                                        && "게스트 신청 일정 변경".equals(n.getTitle()))
                                .count())
                .isEqualTo(1);
    }

    @Test
    void external_closedFeature_retainsHistory() {
        var a = service.apply(club, member, external("지인", ""), true);
        var approved = service.review(club, a.applicationId(), owner, "approve", command(a));

        activations.findByClubIdAndFeatureKey(club, "GUEST_VISIT").ifPresent(activations::delete);
        activations.flush();

        assertThat(service.detail(club, a.applicationId(), member, false, false).meetingGuide())
                .isNull();
        assertThat(
                        service.cancel(club, a.applicationId(), member, command(approved), false)
                                .status())
                .isEqualTo("CANCELLED");
    }
}
