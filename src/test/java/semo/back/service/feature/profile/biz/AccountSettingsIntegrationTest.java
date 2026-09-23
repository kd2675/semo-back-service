package semo.back.service.feature.profile.biz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.ClubJoinRequest;
import semo.back.service.database.pub.entity.PersonalAchievement;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.ClubNotificationRepository;
import semo.back.service.feature.club.biz.ClubMembershipService;
import semo.back.service.feature.club.biz.ClubJoinRequestService;
import semo.back.service.feature.club.biz.ClubAdminMemberService;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.vo.UpdateClubAdminMemberStatusRequest;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.NotificationPreferenceService;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class AccountSettingsIntegrationTest {
    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    @Autowired private ClubMembershipService memberships;
    @Autowired private PersonalWithdrawalService withdrawal;
    @Autowired private NotificationPreferenceService preferences;
    @Autowired private ClubNotificationPublisher publisher;
    @Autowired private ClubNotificationRepository notifications;
    @Autowired private ClubAccessResolver access;
    @Autowired private ClubJoinRequestService joins;
    @Autowired private ClubAdminMemberService adminMembers;
    private Club club;
    private ProfileUser owner;
    private ProfileUser member;
    private ClubMember ownerMembership;
    private ClubMember membership;

    @BeforeEach
    void prepare() {
        club =
                save(
                        Club.builder()
                                .name("설정 검증 모임")
                                .visibilityStatus("PUBLIC")
                                .membershipPolicy("OPEN")
                                .regionScope("NATIONWIDE")
                                .regionLabel("전국")
                                .active(true)
                                .build());
        owner = user("모임장");
        member = user("참여자");
        ownerMembership = member(owner, "OWNER");
        membership = member(member, "ADMIN");
    }

    @Test
    void preference_missingDefaults_returnsEnabled() {
        assertThat(preferences.get(member.getUserKey(), club.getClubId()))
                .isEqualTo(new NotificationPreferenceService.Settings(true, true, true));
    }

    @Test
    void preference_accountOff_overridesClubWithoutErasingChoice() {
        preferences.update(member.getUserKey(), null, false);

        assertThat(preferences.update(member.getUserKey(), club.getClubId(), true))
                .isEqualTo(new NotificationPreferenceService.Settings(true, false, false));
    }

    @Test
    void preference_clubOff_doesNotChangeOtherUserOrAccount() {
        preferences.update(member.getUserKey(), club.getClubId(), false);

        assertThat(
                        List.of(
                                preferences
                                        .get(owner.getUserKey(), club.getClubId())
                                        .effectiveEnabled(),
                                preferences.get(member.getUserKey(), null).enabled()))
                .containsExactly(true, true);
    }

    @Test
    void preference_nonMember_cannotChangeClubDelivery() {
        var outsider = user("외부 사용자");

        assertThatThrownBy(() -> preferences.update(outsider.getUserKey(), club.getClubId(), false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void publisher_optOut_suppressesNewDeliveryPreservesExistingInbox() {
        publish("before");
        preferences.update(member.getUserKey(), club.getClubId(), false);
        publish("after");

        assertThat(notifications.countByProfileIdAndReadAtIsNull(member.getProfileId()))
                .isEqualTo(1);
    }

    @Test
    void membership_withdrawal_preservesTrophyAndRevokesRole() {
        PersonalAchievement trophy =
                save(
                        new PersonalAchievement(
                                member.getProfileId(),
                                "first-club",
                                "첫 모임",
                                "가입 기록",
                                "TROPHY",
                                "JOIN",
                                "JOINED_CLUBS",
                                1,
                                1,
                                "개",
                                1,
                                "모임 가입",
                                LocalDateTime.now()));

        memberships.withdraw(
                club.getClubId(),
                member.getUserKey(),
                new ClubMembershipService.Withdraw(true, null, false));
        em.flush();
        em.clear();

        assertThat(
                        List.of(
                                em.find(ClubMember.class, membership.getClubMemberId())
                                        .getMembershipStatus(),
                                em.find(ClubMember.class, membership.getClubMemberId())
                                        .getRoleCode(),
                                em.find(
                                                PersonalAchievement.class,
                                                trophy.getPersonalAchievementId())
                                        .getChallengeId()))
                .containsExactly("WITHDRAWN", "MEMBER", "first-club");
    }

    @Test
    void publisher_withdrawnMember_doesNotReceiveClubNotifications() {
        memberships.withdraw(
                club.getClubId(),
                member.getUserKey(),
                new ClubMembershipService.Withdraw(true, null, false));
        publish("after-withdrawal");

        assertThat(notifications.countByProfileIdAndReadAtIsNull(member.getProfileId())).isZero();
    }

    @Test
    void membership_withdrawn_cannotReadClub() {
        memberships.withdraw(
                club.getClubId(),
                member.getUserKey(),
                new ClubMembershipService.Withdraw(true, null, false));

        assertThatThrownBy(() -> access.requireActiveMember(club.getClubId(), member.getUserKey()))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void membership_ownerCannotAbandonOtherMembers() {
        assertThatThrownBy(
                        () ->
                                memberships.withdraw(
                                        club.getClubId(),
                                        owner.getUserKey(),
                                        new ClubMembershipService.Withdraw(true, null, true)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void membership_ownerTransferAndWithdrawal_happenTogether() {
        memberships.withdraw(
                club.getClubId(),
                owner.getUserKey(),
                new ClubMembershipService.Withdraw(true, membership.getClubMemberId(), false));

        assertThat(List.of(ownerMembership.getMembershipStatus(), membership.getRoleCode()))
                .containsExactly("WITHDRAWN", "OWNER");
    }

    @Test
    void membership_lastOwner_canCloseEmptyClub() {
        memberships.withdraw(
                club.getClubId(),
                member.getUserKey(),
                new ClubMembershipService.Withdraw(true, null, false));
        memberships.withdraw(
                club.getClubId(),
                owner.getUserKey(),
                new ClubMembershipService.Withdraw(true, null, true));

        assertThat(club.isActive()).isFalse();
    }

    @Test
    void membership_closeEmptyClub_cancelsPendingApplications() {
        memberships.withdraw(
                club.getClubId(),
                member.getUserKey(),
                new ClubMembershipService.Withdraw(true, null, false));

        var pending =
                save(
                        ClubJoinRequest.builder()
                                .clubId(club.getClubId())
                                .profileId(member.getProfileId())
                                .requestStatus("PENDING")
                                .build());

        memberships.withdraw(
                club.getClubId(),
                owner.getUserKey(),
                new ClubMembershipService.Withdraw(true, null, true));

        assertThat(pending.getRequestStatus()).isEqualTo("CANCELED");
    }

    @Test
    void membership_nonOwner_cannotTransferOwnership() {
        assertThatThrownBy(
                        () ->
                                memberships.withdraw(
                                        club.getClubId(),
                                        member.getUserKey(),
                                        new ClubMembershipService.Withdraw(
                                                true, ownerMembership.getClubMemberId(), false)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void membership_noConfirmation_refusesWithdrawal() {
        assertThatThrownBy(
                        () ->
                                memberships.withdraw(
                                        club.getClubId(),
                                        member.getUserKey(),
                                        new ClubMembershipService.Withdraw(false, null, false)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void membership_rejoin_reusesMembershipWithoutRestoringAdminRole() {
        memberships.withdraw(
                club.getClubId(),
                member.getUserKey(),
                new ClubMembershipService.Withdraw(true, null, false));
        joins.submitJoinRequest(club.getClubId(), member.getUserKey(), null);

        assertThat(List.of(membership.getMembershipStatus(), membership.getRoleCode()))
                .containsExactly("ACTIVE", "MEMBER");
    }

    @Test
    void membership_adminCannotChangeWithdrawnUsersRole() {
        memberships.withdraw(
                club.getClubId(),
                member.getUserKey(),
                new ClubMembershipService.Withdraw(true, null, false));

        assertThatThrownBy(
                        () ->
                                adminMembers.updateMemberRole(
                                        club.getClubId(),
                                        membership.getClubMemberId(),
                                        owner.getUserKey(),
                                        new semo.back.service.feature.club.vo
                                                .UpdateClubAdminMemberRoleRequest("ADMIN")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void membership_adminCannotReactivateWithdrawnUser() {
        memberships.withdraw(
                club.getClubId(),
                member.getUserKey(),
                new ClubMembershipService.Withdraw(true, null, false));

        assertThatThrownBy(
                        () ->
                                adminMembers.updateMemberStatus(
                                        club.getClubId(),
                                        membership.getClubMemberId(),
                                        owner.getUserKey(),
                                        new UpdateClubAdminMemberStatusRequest("ACTIVE")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void personalWithdrawal_ownedClub_requiresOwnershipResolution() {
        assertThatThrownBy(() -> withdrawal.withdraw(owner.getUserKey(), true))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void personalWithdrawal_removesIdentityCancelsRequestsAndPrivateSettings() {
        String oldKey = member.getUserKey();

        save(
                ClubJoinRequest.builder()
                        .profileId(member.getProfileId())
                        .clubId(club.getClubId())
                        .requestStatus("PENDING")
                        .requestMessage("내 소개")
                        .build());
        preferences.update(oldKey, club.getClubId(), false);
        withdrawal.withdraw(oldKey, true);
        em.flush();
        em.clear();

        var saved = em.find(ProfileUser.class, member.getProfileId());
        var request =
                em.createQuery(
                                "select r from ClubJoinRequest r where r.profileId = :id",
                                ClubJoinRequest.class)
                        .setParameter("id", member.getProfileId())
                        .getSingleResult();
        var profile =
                em.createQuery(
                                "select p from ClubProfile p where p.clubMemberId = :id",
                                ClubProfile.class)
                        .setParameter("id", membership.getClubMemberId())
                        .getSingleResult();

        assertThat(
                        List.of(
                                saved.getUserKey().startsWith("withdrawn:"),
                                saved.getDisplayName(),
                                request.getRequestStatus(),
                                profile.getDisplayName(),
                                preferences.allows(member.getProfileId(), club.getClubId())))
                .containsExactly(true, "탈퇴한 회원", "CANCELED", "탈퇴한 회원", false);
    }

    private ProfileUser user(String name) {
        return save(
                ProfileUser.builder()
                        .userKey(UUID.randomUUID().toString())
                        .displayName(name)
                        .build());
    }

    private ClubMember member(ProfileUser user, String role) {
        ClubMember joined =
                save(
                        ClubMember.builder()
                                .clubId(club.getClubId())
                                .profileId(user.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        save(
                ClubProfile.builder()
                        .clubMemberId(joined.getClubMemberId())
                        .displayName(user.getDisplayName())
                        .tagline("모임 소개")
                        .build());

        return joined;
    }

    private void publish(String key) {
        publisher.notifyProfile(
                member.getProfileId(),
                new ClubNotificationPublisher.NotificationCommand(
                        club.getClubId(),
                        "FEEDBACK_STATUS",
                        "새 소식",
                        "내용",
                        "FEEDBACK",
                        1L,
                        "/",
                        key));
    }

    private <T> T save(T value) {
        em.persist(value);
        em.flush();

        return value;
    }
}
