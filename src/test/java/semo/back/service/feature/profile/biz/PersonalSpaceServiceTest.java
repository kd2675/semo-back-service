package semo.back.service.feature.profile.biz;

import java.time.LocalDate;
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
import semo.back.service.database.pub.entity.*;
import semo.back.service.feature.profile.act.ProfileController;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.UpdateProfile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class PersonalSpaceServiceTest {
    @Autowired private PersonalSpaceService service;
    @Autowired private ProfileUserService profiles;
    @Autowired private ProfileController controller;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    private ProfileUser me;

    @BeforeEach
    void setUp() {
        me =
                save(
                        ProfileUser.builder()
                                .userKey(UUID.randomUUID().toString())
                                .displayName("나의 이름")
                                .build());
    }

    @Test
    void nextActions_upcomingSchedule_usesFrontendDetailRoute() {
        var member = member(me, "ACTIVE", LocalDateTime.now());
        Long clubId = clubId(member);
        save(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("SCHEDULE_MANAGE")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
        var event =
                save(
                        ClubScheduleEvent.builder()
                                .clubId(clubId)
                                .authorClubProfileId(member.getClubProfileId())
                                .title("다가오는 일정")
                                .categoryKey("OTHER")
                                .startAt(LocalDateTime.now().plusDays(1))
                                .eventStatus("ACTIVE")
                                .visibilityStatus("MEMBERS")
                                .build());

        assertThat(service.getNextActions(me.getUserKey()))
                .extracting(PersonalSpaceService.NextAction::targetPath)
                .containsExactly("/clubs/" + clubId + "/schedule/" + event.getEventId());
    }

    @Test
    void overview_noClubs_returnsSixtyFourUnachievedChallenges() {
        assertThat(service.getOverview(me.getUserKey()).challenges())
                .hasSize(64)
                .allMatch(c -> c.current() == 0 && !c.achieved());
    }

    @Test
    void overview_pendingMembership_doesNotAwardFirstClub() {
        member(me, "PENDING", null);

        assertThat(service.getOverview(me.getUserKey()).challenges().getFirst().achieved())
                .isFalse();
    }

    @Test
    void overview_formerMember_retainsOwnJoinedRecordWithoutActiveClub() {
        member(me, "LEFT", LocalDateTime.now());

        var overview = service.getOverview(me.getUserKey());

        assertThat(List.of(overview.stats().activeClubs(), overview.stats().joinedClubs()))
                .containsExactly(0L, 1L);
    }

    @Test
    void attendance_rsvpUnverifiedCancelledAndOtherMember_doNotCount() {
        var mine = member(me, "ACTIVE", LocalDateTime.now());
        var other =
                member(
                        save(
                                ProfileUser.builder()
                                        .userKey(UUID.randomUUID().toString())
                                        .displayName("다른 사람")
                                        .build()),
                        "ACTIVE",
                        LocalDateTime.now());

        attendance(mine, "PRESENT", true, "ACTIVE");
        attendance(mine, "LATE", true, "ACTIVE");
        attendance(mine, null, false, "ACTIVE");
        attendance(mine, "PRESENT", false, "ACTIVE");
        attendance(mine, "PRESENT", true, "CANCELLED");
        attendance(other, "PRESENT", true, "ACTIVE");

        assertThat(service.getOverview(me.getUserKey()).stats().attendanceCount()).isEqualTo(2);
    }

    @Test
    void activity_attendanceVerifiedBySomeoneElse_appearsInMyTimeline() {
        attendance(member(me, "ACTIVE", LocalDateTime.now()), "PRESENT", true, "ACTIVE");

        assertThat(service.getActivity(me.getUserKey(), 0).items())
                .extracting(r -> r.kind())
                .contains("ATTENDANCE");
    }

    @Test
    void volunteer_onlyApprovedOwnMinutesCount() {
        var mine = member(me, "ACTIVE", LocalDateTime.now());

        volunteer(mine, "APPROVED", 60);
        volunteer(mine, "SUBMITTED", 600);
        volunteer(mine, "REVERSED", 600);

        var overview = service.getOverview(me.getUserKey());

        assertThat(
                        List.of(
                                overview.stats().volunteerMinutes(),
                                overview.challenges().stream()
                                        .filter(c -> c.id().equals("first-volunteer"))
                                        .findFirst()
                                        .orElseThrow()
                                        .achieved()))
                .containsExactly(60L, true);
    }

    @Test
    void activity_multiplePages_areOwnedStableAndBounded() {
        var mine = member(me, "ACTIVE", LocalDateTime.now());
        var other =
                member(
                        save(
                                ProfileUser.builder()
                                        .userKey(UUID.randomUUID().toString())
                                        .displayName("다른 사람")
                                        .build()),
                        "ACTIVE",
                        LocalDateTime.now());

        for (int i = 0; i < 21; i++) {
            activity(mine, "내 활동 " + i);
        }

        activity(other, "다른 사람의 비공개 기록");

        var first = service.getActivity(me.getUserKey(), 0);
        var second = service.getActivity(me.getUserKey(), 1);

        assertThat(
                        List.of(
                                first.totalCount(),
                                first.items().size(),
                                first.hasNext(),
                                second.items().size(),
                                second.hasNext(),
                                first.items().contains(second.items().getFirst())))
                .containsExactly(22L, 20, true, 2, false, false);
    }

    @Test
    void activity_formerClub_preservesOwnHistoryWithoutAccessLink() {
        var mine = member(me, "LEFT", LocalDateTime.now());

        activity(mine, "내가 남긴 기록");

        assertThat(service.getActivity(me.getUserKey(), 0).items())
                .hasSize(2)
                .allMatch(r -> !r.clubAvailable());
    }

    @Test
    void recognition_usesOriginalApprovalTitleAndShowsRevocation() {
        var mine = member(me, "ACTIVE", LocalDateTime.now());

        recognition(mine, "REVOKED", "처음 받은 수료증");

        var records = service.getRecognitions(me.getUserKey(), 0);

        assertThat(
                        List.of(
                                records.items().getFirst().title(),
                                records.items().getFirst().status(),
                                service.getOverview(me.getUserKey()).stats().recognitionCount()))
                .containsExactly("처음 받은 수료증", "REVOKED", 0L);
    }

    @Test
    void recognition_otherUser_cannotReadMyRecognition() {
        recognition(member(me, "ACTIVE", LocalDateTime.now()), "APPROVED", "나의 수료증");

        var other =
                save(
                        ProfileUser.builder()
                                .userKey(UUID.randomUUID().toString())
                                .displayName("다른 사람")
                                .build());

        assertThat(service.getRecognitions(other.getUserKey(), 0).items()).isEmpty();
    }

    @Test
    void pendingJoins_exceedsRecommendationLimit_keepsEveryOwnRequest() {
        for (int i = 0; i < 21; i++) {
            var profile = member(me, "PENDING", null);

            save(
                    ClubJoinRequest.builder()
                            .clubId(clubId(profile))
                            .profileId(me.getProfileId())
                            .requestStatus("PENDING")
                            .build());
        }

        var second = service.getPendingJoins(me.getUserKey(), 1);

        assertThat(List.of(second.totalCount(), second.items().size(), second.hasNext()))
                .containsExactly(21L, 1, false);
    }

    @Test
    void records_negativePage_isRejected() {
        assertThatThrownBy(() -> service.getActivity(me.getUserKey(), -1))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void pendingJoins_publicClub_returnsSavedTheme() {
        var club = pendingClub("PUBLIC", true);
        var appearance = new ClubAppearance(club.getClubId());

        appearance.apply("reading-library");
        save(appearance);

        assertThat(service.getPendingJoins(me.getUserKey(), 0).items().getFirst().themeKey())
                .isEqualTo("reading-library");
    }

    @Test
    void pendingJoins_withoutAppearance_returnsDefaultTheme() {
        pendingClub("PUBLIC", true);

        assertThat(service.getPendingJoins(me.getUserKey(), 0).items().getFirst().themeKey())
                .isEqualTo("base-semo");
    }

    @Test
    void pendingJoins_privateOrInactiveClub_doesNotExposeSavedTheme() {
        for (var club : List.of(pendingClub("PRIVATE", true), pendingClub("PUBLIC", false))) {
            var appearance = new ClubAppearance(club.getClubId());

            appearance.apply("base-night");
            save(appearance);
        }

        assertThat(service.getPendingJoins(me.getUserKey(), 0).items())
                .allMatch(r -> !r.available() && r.themeKey() == null);
    }

    private Club pendingClub(String visibility, boolean active) {
        var club =
                save(
                        Club.builder()
                                .name("신청한 모임")
                                .visibilityStatus(visibility)
                                .membershipPolicy("APPROVAL")
                                .regionScope("NATIONWIDE")
                                .regionLabel("전국")
                                .active(active)
                                .build());

        save(
                ClubJoinRequest.builder()
                        .clubId(club.getClubId())
                        .profileId(me.getProfileId())
                        .requestStatus("PENDING")
                        .build());

        return club;
    }

    @Test
    void profileEdit_validText_persistsOnlyOwnProfile() {
        profiles.updateProfile(me.getUserKey(), new UpdateProfile("  새 이름  ", "  함께하는 나  "));

        assertThat(service.getOverview(me.getUserKey()).profile().displayName()).isEqualTo("새 이름");
    }

    @Test
    void profileEdit_blankName_isRejected() {
        assertThatThrownBy(
                        () ->
                                profiles.updateProfile(
                                        me.getUserKey(), new UpdateProfile("   ", "소개")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void personalController_withoutIdentity_rejectsRequest() {
        assertThatThrownBy(() -> controller.getSpace(null))
                .isInstanceOf(SemoException.UnauthorizedException.class);
    }

    private ClubProfile member(ProfileUser user, String status, LocalDateTime joined) {
        var club =
                save(
                        Club.builder()
                                .name("기록 모임")
                                .visibilityStatus("PRIVATE")
                                .membershipPolicy("APPROVAL")
                                .regionScope("NATIONWIDE")
                                .regionLabel("전국")
                                .active(true)
                                .build());
        var member =
                save(
                        ClubMember.builder()
                                .clubId(club.getClubId())
                                .profileId(user.getProfileId())
                                .roleCode("MEMBER")
                                .membershipStatus(status)
                                .joinedAt(joined)
                                .build());

        return save(
                ClubProfile.builder()
                        .clubMemberId(member.getClubMemberId())
                        .displayName(user.getDisplayName())
                        .build());
    }

    private Long clubId(ClubProfile profile) {
        return em.find(ClubMember.class, profile.getClubMemberId()).getClubId();
    }

    private <T> T save(T row) {
        em.persist(row);
        em.flush();

        return row;
    }

    private void attendance(
            ClubProfile profile, String status, boolean verified, String eventStatus) {
        var event =
                save(
                        ClubScheduleEvent.builder()
                                .clubId(clubId(profile))
                                .authorClubProfileId(profile.getClubProfileId())
                                .title("모임 일정")
                                .categoryKey("OTHER")
                                .startAt(LocalDateTime.now().minusDays(1))
                                .eventStatus(eventStatus)
                                .visibilityStatus("PUBLIC")
                                .build());

        save(
                ClubEventParticipant.builder()
                        .eventId(event.getEventId())
                        .clubProfileId(profile.getClubProfileId())
                        .participationStatus("GOING")
                        .attendanceStatus(status)
                        .verifiedByClubProfileId(verified ? profile.getClubProfileId() : null)
                        .build());
    }

    private void volunteer(ClubProfile profile, String status, int minutes) {
        save(
                VolunteerTimeClaim.builder()
                        .clubId(clubId(profile))
                        .clubProfileId(profile.getClubProfileId())
                        .memberName("나")
                        .activityTitle("함께 돕기")
                        .description("봉사활동")
                        .startsAt(LocalDateTime.now().minusDays(1))
                        .endsAt(LocalDateTime.now())
                        .recordedMinutes(minutes)
                        .evidenceText("활동 확인")
                        .statusCode(status)
                        .build());
    }

    private void activity(ClubProfile profile, String title) {
        save(
                ClubActivityLog.builder()
                        .clubId(clubId(profile))
                        .actorClubProfileId(profile.getClubProfileId())
                        .actorDisplayName("나")
                        .subject(title)
                        .detailText("직접 남긴 활동입니다.")
                        .statusCode("SUCCESS")
                        .build());
    }

    private void recognition(ClubProfile profile, String status, String title) {
        var claim =
                save(
                        QualificationClaim.builder()
                                .clubId(clubId(profile))
                                .qualificationTypeId(1L)
                                .qualificationCriterionId(1L)
                                .claimantClubProfileId(profile.getClubProfileId())
                                .memberName("나")
                                .applicationKind("INITIAL")
                                .completedOn(LocalDate.now())
                                .evidenceText("이수 완료")
                                .statusCode(status)
                                .recognizedAt(LocalDateTime.now())
                                .validFrom(LocalDate.now())
                                .build());

        save(
                QualificationEvent.builder()
                        .clubId(clubId(profile))
                        .qualificationTypeId(1L)
                        .qualificationClaimId(claim.getQualificationClaimId())
                        .qualificationCriterionId(1L)
                        .criterionRevisionNumber(1)
                        .actorClubProfileId(profile.getClubProfileId())
                        .claimantClubProfileId(profile.getClubProfileId())
                        .actionCode("APPROVE")
                        .fromStatusCode("SUBMITTED")
                        .toStatusCode("APPROVED")
                        .note("인정")
                        .actorName("운영자")
                        .memberName("나")
                        .title(title)
                        .description("원본 소개")
                        .criteriaText("이수")
                        .evidenceText("이수 완료")
                        .recognizedAt(LocalDateTime.now())
                        .build());
    }
}
