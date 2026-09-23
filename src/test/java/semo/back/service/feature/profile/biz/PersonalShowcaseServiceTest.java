package semo.back.service.feature.profile.biz;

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
import semo.back.service.feature.profile.vo.ShowcaseContracts.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class PersonalShowcaseServiceTest {
    @Autowired private PersonalShowcaseService service;
    @Autowired private PersonalAchievementService achievements;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    private ProfileUser owner;
    private ProfileUser applicant;
    private Club receiving;
    private ClubJoinRequest request;
    private ClubProfile previousProfile;

    @BeforeEach
    void setUp() {
        owner = user("운영자");
        applicant = user("신청자");
        receiving = club("신청 모임");
        membership(receiving, owner, "OWNER");
        previousProfile = membership(club("공개하지 않은 이전 모임"), applicant, "MEMBER");
        request =
                save(
                        ClubJoinRequest.builder()
                                .clubId(receiving.getClubId())
                                .profileId(applicant.getProfileId())
                                .requestStatus("PENDING")
                                .build());
        // Direct fixture writes bypass activity hooks; award before presentation reads.
        achievements.calculate(applicant.getProfileId());
    }

    @Test
    void applicant_legacyRequest_sharesNothingByDefault() {
        var view = view();

        assertThat(List.of(view.shared(), view.trophies().isEmpty(), view.summary() == null))
                .containsExactly(false, true, true);
    }

    @Test
    void applicant_trophiesOnly_excludesActivityTotals() {
        share(List.of("first-club"), false);

        var view = view();

        assertThat(List.of(view.trophies().getFirst().id(), view.summary() == null))
                .containsExactly("first-club", true);
    }

    @Test
    void applicant_statsOnly_doesNotExposeUnselectedAwards() {
        share(List.of(), true);

        var view = view();

        assertThat(List.of(view.trophies().isEmpty(), view.summary().attendanceCount()))
                .containsExactly(true, 0L);
    }

    @Test
    void applicant_nonAdmin_cannotReadAnotherPersonsPresentation() {
        membership(receiving, applicant, "MEMBER");

        assertThatThrownBy(
                        () ->
                                service.getApplicant(
                                        receiving.getClubId(),
                                        request.getClubJoinRequestId(),
                                        applicant.getUserKey()))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void applicant_differentClub_requestIdCannotCrossBoundary() {
        var other = club("다른 심사 모임");

        membership(other, owner, "OWNER");

        assertThatThrownBy(
                        () ->
                                service.getApplicant(
                                        other.getClubId(),
                                        request.getClubJoinRequestId(),
                                        owner.getUserKey()))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void applicant_reviewComplete_closesPresentation() {
        share(List.of("first-club"), true);
        request.approve(owner.getProfileId(), LocalDateTime.now());

        assertThatThrownBy(this::view).isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void applicant_canceled_closesPresentation() {
        share(List.of("first-club"), true);
        request.cancel(LocalDateTime.now());

        assertThatThrownBy(this::view).isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void sharing_revokeOnPrivateInactiveClub_remainsAvailableToApplicant() {
        share(List.of("first-club"), true);
        em.createNativeQuery(
                        "update club set active = false, visibility_status = 'PRIVATE' where club_id = :id")
                .setParameter("id", receiving.getClubId())
                .executeUpdate();

        assertThat(
                        service.updateMyApplication(
                                        receiving.getClubId(),
                                        applicant.getUserKey(),
                                        new ShareSelection(List.of(), false))
                                .preview()
                                .shared())
                .isFalse();
    }

    @Test
    void sharing_anotherAccount_cannotChangeApplicantsConsent() {
        assertThatThrownBy(
                        () ->
                                service.updateMyApplication(
                                        receiving.getClubId(),
                                        owner.getUserKey(),
                                        new ShareSelection(List.of(), true)))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void sharing_unearnedTrophy_isRejected() {
        assertThatThrownBy(() -> share(List.of("hundred-meetings"), false))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void sharing_duplicateIds_areRejected() {
        assertThatThrownBy(() -> share(List.of("first-club", "first-club"), false))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void sharing_moreThanThreeAwards_isRejected() {
        assertThatThrownBy(
                        () ->
                                share(
                                        List.of(
                                                "first-club",
                                                "first-meeting",
                                                "five-meetings",
                                                "ten-meetings"),
                                        false))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void sharing_resubmissionWithoutConsent_clearsOldSelection() {
        share(List.of("first-club"), true);
        request.reject(owner.getProfileId(), LocalDateTime.now());
        request.resubmit("다시 신청");
        service.attachToSubmission(request, null);

        assertThat(view().shared()).isFalse();
    }

    @Test
    void sharing_sourceCorrection_preservesOwnedAward() {
        var event = attendance(LocalDateTime.now().minusDays(1));

        share(List.of("first-meeting"), false);
        em.createNativeQuery(
                        "update club_schedule_event set event_status = 'CANCELLED' where event_id = :id")
                .setParameter("id", event.getEventId())
                .executeUpdate();

        assertThat(view().trophies()).hasSize(1);
    }

    @Test
    void sharing_newDutyMilestone_canBeSelectedWithoutExposingItsLedger() {
        completedDuty();
        share(List.of("first-duty"), false);

        var presentation = view();

        assertThat(
                        List.of(
                                presentation.trophies().getFirst().id(),
                                presentation.trophies().getFirst().category(),
                                presentation.summary() == null))
                .containsExactly("first-duty", "DUTY", true);
    }

    @Test
    void sharing_newDutySourceCorrection_preservesTheSharedTrophy() {
        var shift = completedDuty();

        share(List.of("first-duty"), false);
        em.createNativeQuery(
                        "update duty_shift set status_code = 'CANCELLED' where duty_shift_id = :id")
                .setParameter("id", shift.getDutyShiftId())
                .executeUpdate();

        assertThat(view().trophies()).hasSize(1);
    }

    @Test
    void settings_newDutyTrophyAndMentoringGoal_useTheExpandedCatalogue() {
        completedDuty();

        var selection = new UpdateShowcase(List.of("first-duty"), "first-mentor");

        service.updateSettings(applicant.getUserKey(), selection);

        assertThat(service.getSettings(applicant.getUserKey()))
                .isEqualTo(new ShowcaseSettings(selection.featuredIds(), selection.goalId()));
    }

    @Test
    void settings_newDutySourceCorrection_preservesTheFeaturedTrophy() {
        var shift = completedDuty();

        service.updateSettings(
                applicant.getUserKey(), new UpdateShowcase(List.of("first-duty"), null));
        em.createNativeQuery(
                        "update duty_shift set status_code = 'CANCELLED' where duty_shift_id = :id")
                .setParameter("id", shift.getDutyShiftId())
                .executeUpdate();

        assertThat(service.getSettings(applicant.getUserKey()).featuredIds())
                .containsExactly("first-duty");
    }

    @Test
    void settings_featuredSelectionAndGoal_arePersistedForOwner() {
        service.updateSettings(
                applicant.getUserKey(), new UpdateShowcase(List.of("first-club"), "first-meeting"));

        assertThat(service.getSettings(applicant.getUserKey()))
                .isEqualTo(new ShowcaseSettings(List.of("first-club"), "first-meeting"));
    }

    @Test
    void settings_otherAccount_hasSeparateShelf() {
        service.updateSettings(
                applicant.getUserKey(), new UpdateShowcase(List.of("first-club"), "first-meeting"));

        assertThat(service.getSettings(owner.getUserKey()).featuredIds()).isEmpty();
    }

    @Test
    void consistency_repeatedMonthAndDifferentYears_countDistinctCalendarMonths() {
        attendance(LocalDateTime.of(2024, 1, 1, 10, 0));
        attendance(LocalDateTime.of(2024, 1, 20, 10, 0));
        attendance(LocalDateTime.of(2025, 1, 1, 10, 0));
        attendance(LocalDateTime.of(2025, 3, 1, 10, 0));

        assertThat(achievements.calculate(applicant.getProfileId()).stats().activeMonths())
                .isEqualTo(3);
    }

    @Test
    void attendance_futureVerifiedEvent_doesNotCountBeforeItHappens() {
        attendance(LocalDateTime.now().plusMonths(1));

        assertThat(achievements.calculate(applicant.getProfileId()).stats().attendanceCount())
                .isZero();
    }

    @Test
    void settings_completedGoal_automaticallyFallsBackToNextChallenge() {
        service.updateSettings(
                applicant.getUserKey(), new UpdateShowcase(List.of(), "first-meeting"));
        attendance(LocalDateTime.now().minusDays(1));

        assertThat(service.getSettings(applicant.getUserKey()).goalId()).isNull();
    }

    @Test
    void contribution_reopenedTask_noLongerCountsAsCompleted() {
        var clubId = em.find(ClubMember.class, previousProfile.getClubMemberId()).getClubId();

        save(
                TodoItem.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(previousProfile.getClubProfileId())
                        .assignedClubProfileId(previousProfile.getClubProfileId())
                        .title("다시 진행")
                        .todoType("OPERATIONS")
                        .assignmentMode("DIRECT_ASSIGN")
                        .statusCode("IN_PROGRESS")
                        .build());

        assertThat(achievements.calculate(applicant.getProfileId()).stats().completedTodos())
                .isZero();
    }

    @Test
    void contribution_duplicateAssigneePath_countsOneOwnedCompletedTask() {
        var clubId = em.find(ClubMember.class, previousProfile.getClubMemberId()).getClubId();
        var task =
                save(
                        TodoItem.builder()
                                .clubId(clubId)
                                .createdByClubProfileId(previousProfile.getClubProfileId())
                                .assignedClubProfileId(previousProfile.getClubProfileId())
                                .completedByClubProfileId(previousProfile.getClubProfileId())
                                .completedAt(LocalDateTime.now())
                                .title("같이 마무리")
                                .todoType("OPERATIONS")
                                .assignmentMode("DIRECT_ASSIGN")
                                .statusCode("COMPLETED")
                                .build());

        save(
                TodoItemAssignee.builder()
                        .todoItemId(task.getTodoItemId())
                        .clubProfileId(previousProfile.getClubProfileId())
                        .assignedByClubProfileId(previousProfile.getClubProfileId())
                        .build());

        assertThat(achievements.calculate(applicant.getProfileId()).stats().completedTodos())
                .isEqualTo(1);
    }

    private DutyShift completedDuty() {
        var clubId = em.find(ClubMember.class, previousProfile.getClubMemberId()).getClubId();
        var end = LocalDateTime.now().minusDays(1);
        var shift =
                save(
                        DutyShift.builder()
                                .clubId(clubId)
                                .title("공개하지 않은 당번 내용")
                                .location("비공개 장소")
                                .instructions("")
                                .startsAt(end.minusHours(1))
                                .endsAt(end)
                                .capacity(1)
                                .statusCode("COMPLETED")
                                .build());

        save(
                DutyAssignment.builder()
                        .clubId(clubId)
                        .dutyShiftId(shift.getDutyShiftId())
                        .clubProfileId(previousProfile.getClubProfileId())
                        .displayName("신청자")
                        .statusCode("COMPLETED")
                        .build());
        achievements.calculate(applicant.getProfileId());

        return shift;
    }

    private void share(List<String> ids, boolean summary) {
        service.updateMyApplication(
                receiving.getClubId(), applicant.getUserKey(), new ShareSelection(ids, summary));
    }

    private ApplicantShowcase view() {
        return service.getApplicant(
                receiving.getClubId(), request.getClubJoinRequestId(), owner.getUserKey());
    }

    private ProfileUser user(String name) {
        return save(
                ProfileUser.builder()
                        .userKey(UUID.randomUUID().toString())
                        .displayName(name)
                        .tagline("한 줄 소개")
                        .build());
    }

    private Club club(String name) {
        return save(
                Club.builder()
                        .name(name)
                        .visibilityStatus("PUBLIC")
                        .membershipPolicy("APPROVAL")
                        .regionScope("NATIONWIDE")
                        .regionLabel("전국")
                        .active(true)
                        .build());
    }

    private ClubProfile membership(Club club, ProfileUser user, String role) {
        var member =
                save(
                        ClubMember.builder()
                                .clubId(club.getClubId())
                                .profileId(user.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        return save(
                ClubProfile.builder()
                        .clubMemberId(member.getClubMemberId())
                        .displayName(user.getDisplayName())
                        .build());
    }

    private ClubScheduleEvent attendance(LocalDateTime start) {
        var clubId = em.find(ClubMember.class, previousProfile.getClubMemberId()).getClubId();
        var event =
                save(
                        ClubScheduleEvent.builder()
                                .clubId(clubId)
                                .authorClubProfileId(previousProfile.getClubProfileId())
                                .title("비공개 일정")
                                .categoryKey("OTHER")
                                .startAt(start)
                                .eventStatus("ACTIVE")
                                .visibilityStatus("PRIVATE")
                                .build());

        save(
                ClubEventParticipant.builder()
                        .eventId(event.getEventId())
                        .clubProfileId(previousProfile.getClubProfileId())
                        .participationStatus("GOING")
                        .attendanceStatus("PRESENT")
                        .verifiedByClubProfileId(previousProfile.getClubProfileId())
                        .build());
        achievements.calculate(applicant.getProfileId());

        return event;
    }

    private <T> T save(T row) {
        em.persist(row);
        em.flush();

        return row;
    }
}
