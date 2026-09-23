package semo.back.service.feature.profile.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.PersonalAchievementRecordRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class PersonalAchievementRecordsTest {
    @Autowired private PersonalAchievementRecordRepository records;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    private ProfileUser me, other;
    private Club club;
    private ClubProfile mine, peer;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        me = account();
        other = account();
        club = club();
        mine = member(club, me);
        peer = member(club, other);
    }

    @ParameterizedTest
    @CsvSource({
        "ACTIVE,true,true,1",
        "ENDED,true,true,1",
        "PROPOSED,true,false,0",
        "DECLINED,true,true,0",
        "CANCELLED,true,true,0",
        "ACTIVE,true,false,0"
    })
    void mentoring_onlyMutuallyAcceptedConnections_count(
            String status, boolean mentorAccepted, boolean menteeAccepted, long expected) {
        mentoring(club, mine, peer, status, mentorAccepted, menteeAccepted);

        assertThat(records.countMentoringPartners(me.getProfileId()).getMentees())
                .isEqualTo(expected);
    }

    @Test
    void mentoring_roles_useTheCorrectCounterpart() {
        mentoring(club, peer, mine, "ACTIVE", true, true);

        var progress = records.countMentoringPartners(me.getProfileId());

        assertThat(List.of(progress.getMentors(), progress.getMentees())).containsExactly(1L, 0L);
    }

    @Test
    void mentoring_samePersonAcrossProgramsAndClubs_countsOnce() {
        mentoring(club, mine, peer, "ENDED", true, true);
        mentoring(club, mine, peer, "ACTIVE", true, true);

        var second = club();

        mentoring(second, member(second, me), member(second, other), "ACTIVE", true, true);

        assertThat(records.countMentoringPartners(me.getProfileId()).getMentees()).isEqualTo(1);
    }

    @Test
    void mentoring_accountCannotMentorItselfThroughDifferentProfiles() {
        mentoring(club, mine, mine, "ACTIVE", true, true);

        assertThat(records.countMentoringPartners(me.getProfileId()).getMentees()).isZero();
    }

    @ParameterizedTest
    @CsvSource({
        "COMPLETED,COMPLETED,-1,1",
        "ACTIVE,COMPLETED,-1,0",
        "RELEASED,COMPLETED,-1,0",
        "COMPLETED,CANCELLED,-1,0",
        "COMPLETED,OPEN,-1,0",
        "COMPLETED,COMPLETED,1,0"
    })
    void duty_requiresBothCompletionStatesAndElapsedTime(
            String assignmentStatus, String shiftStatus, int days, long expected) {
        duty(mine, assignmentStatus, shiftStatus, now.plusDays(days));

        assertThat(records.countCompletedDuties(me.getProfileId(), now)).isEqualTo(expected);
    }

    @Test
    void duty_otherMember_isExcluded() {
        duty(peer, "COMPLETED", "COMPLETED", now.minusDays(1));

        assertThat(records.countCompletedDuties(me.getProfileId(), now)).isZero();
    }

    @Test
    void duty_crossClubAssignment_isExcluded() {
        var foreign = member(club(), me);

        duty(foreign, "COMPLETED", "COMPLETED", now.minusDays(1));

        assertThat(records.countCompletedDuties(me.getProfileId(), now)).isZero();
    }

    @Test
    void carpool_emptyCompletedRide_doesNotRewardDriver() {
        ride(mine, "COMPLETED", now.minusHours(1));

        assertThat(records.countDrivenCarpools(me.getProfileId(), now)).isZero();
    }

    @ParameterizedTest
    @CsvSource({
        "COMPLETED,COMPLETED,-1,1",
        "COMPLETED,CANCELLED,-1,0",
        "COMPLETED,REQUESTED,-1,0",
        "OPEN,COMPLETED,-1,0",
        "CANCELLED,COMPLETED,-1,0",
        "COMPLETED,COMPLETED,1,0"
    })
    void carpool_driverRequiresCompletedPassengerAndElapsedRide(
            String rideStatus, String requestStatus, int days, long expected) {
        request(ride(mine, rideStatus, now.plusDays(days)), peer, requestStatus);

        assertThat(records.countDrivenCarpools(me.getProfileId(), now)).isEqualTo(expected);
    }

    @Test
    void carpool_passengerDoesNotReceiveDriverCredit() {
        request(ride(peer, "COMPLETED", now.minusHours(1)), mine, "COMPLETED");

        assertThat(
                        List.of(
                                records.countRiddenCarpools(me.getProfileId(), now),
                                records.countDrivenCarpools(me.getProfileId(), now)))
                .containsExactly(1L, 0L);
    }

    @Test
    void carpool_duplicatePassengerRecords_countOneRide() {
        var ride = ride(peer, "COMPLETED", now.minusHours(1));

        request(ride, mine, "COMPLETED");
        request(ride, mine, "COMPLETED");

        assertThat(records.countRiddenCarpools(me.getProfileId(), now)).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({
        "RETURNED,true,-1,1",
        "BORROWED,true,-1,0",
        "APPROVED,true,-1,0",
        "CANCELLED,true,-1,0",
        "RETURNED,false,-1,0",
        "RETURNED,true,1,0"
    })
    void equipment_onlyProcessedOwnReturns_count(
            String status, boolean processed, int days, long expected) {
        loan(mine, status, processed ? peer.getClubProfileId() : null, now.plusDays(days));

        assertThat(records.countReturnedLoans(me.getProfileId(), now)).isEqualTo(expected);
    }

    @Test
    void equipment_otherBorrower_isExcluded() {
        loan(peer, "RETURNED", mine.getClubProfileId(), now.minusDays(1));

        assertThat(records.countReturnedLoans(me.getProfileId(), now)).isZero();
    }

    @Test
    void tournament_ownerAndRosterPaths_doNotDoubleCount() {
        var application =
                tournament(
                        mine,
                        "APPROVED",
                        "APPROVED",
                        now.toLocalDate().minusDays(1),
                        true,
                        1,
                        false,
                        false);

        roster(application, mine);

        var progress = records.countTournamentRecords(me.getProfileId(), now.toLocalDate(), now);

        assertThat(List.of(progress.getAppearances(), progress.getPodiums(), progress.getWins()))
                .containsExactly(1L, 1L, 1L);
    }

    @Test
    void tournament_registeredTeamMember_receivesTeamRecord() {
        roster(
                tournament(
                        peer,
                        "APPROVED",
                        "APPROVED",
                        now.toLocalDate().minusDays(1),
                        true,
                        2,
                        false,
                        false),
                mine);

        var progress = records.countTournamentRecords(me.getProfileId(), now.toLocalDate(), now);

        assertThat(List.of(progress.getAppearances(), progress.getPodiums(), progress.getWins()))
                .containsExactly(1L, 1L, 0L);
    }

    @ParameterizedTest
    @CsvSource({
        "APPROVED,APPLIED,-1,true,false,false",
        "PENDING,APPROVED,-1,true,false,false",
        "APPROVED,APPROVED,0,true,false,false",
        "APPROVED,APPROVED,1,true,false,false",
        "APPROVED,APPROVED,-1,false,false,false",
        "APPROVED,APPROVED,-1,true,true,false",
        "APPROVED,APPROVED,-1,true,false,true"
    })
    void tournament_unconfirmedFutureUncheckedOrCancelled_isExcluded(
            String approval,
            String status,
            int days,
            boolean checked,
            boolean cancelled,
            boolean deleted) {
        tournament(
                mine,
                approval,
                status,
                now.toLocalDate().plusDays(days),
                checked,
                1,
                cancelled,
                deleted);

        assertThat(
                        records.countTournamentRecords(me.getProfileId(), now.toLocalDate(), now)
                                .getAppearances())
                .isZero();
    }

    @Test
    void tournament_otherUnrelatedMember_isExcluded() {
        tournament(
                peer,
                "APPROVED",
                "APPROVED",
                now.toLocalDate().minusDays(1),
                true,
                1,
                false,
                false);

        assertThat(
                        records.countTournamentRecords(me.getProfileId(), now.toLocalDate(), now)
                                .getAppearances())
                .isZero();
    }

    @Test
    void tournament_correctedResult_removesPodiumAndWin() {
        var application =
                tournament(
                        mine,
                        "APPROVED",
                        "APPROVED",
                        now.toLocalDate().minusDays(1),
                        true,
                        1,
                        false,
                        false);

        application.updateOperations(now.minusDays(1), peer.getClubProfileId(), 4, "corrected");
        em.flush();

        var progress = records.countTournamentRecords(me.getProfileId(), now.toLocalDate(), now);

        assertThat(List.of(progress.getAppearances(), progress.getPodiums(), progress.getWins()))
                .containsExactly(1L, 0L, 0L);
    }

    @Test
    void voting_multipleChoicesInClosedVote_countOneVote() {
        var vote = vote(now.toLocalDate().minusDays(1), null, null);

        choice(vote, mine);
        choice(vote, mine);

        assertThat(votes()).isEqualTo(1);
    }

    @Test
    void voting_openVoteAndOtherAccount_doNotCount() {
        choice(vote(now.toLocalDate().plusDays(1), null, null), mine);
        choice(vote(now.toLocalDate().minusDays(1), null, null), peer);

        assertThat(votes()).isZero();
    }

    @Test
    void voting_nullEndTime_doesNotCloseAtStartOfLastDay() {
        choice(vote(now.toLocalDate(), null, null), mine);

        assertThat(votes()).isZero();
    }

    @Test
    void voting_operatorClosedVote_countsBeforeScheduledEnd() {
        choice(vote(now.toLocalDate().plusDays(1), null, now.minusMinutes(1)), mine);

        assertThat(votes()).isEqualTo(1);
    }

    @Test
    void voting_endTimePassedOnSameDay_counts() {
        choice(vote(now.toLocalDate(), LocalTime.NOON, null), mine);

        assertThat(
                        records.countClosedVotes(
                                me.getProfileId(),
                                now.toLocalDate(),
                                LocalTime.of(13, 0),
                                now.toLocalDate().atTime(13, 0)))
                .isEqualTo(1);
    }

    @Test
    void voting_deletedSelection_removesCredit() {
        var selection = choice(vote(now.toLocalDate().minusDays(1), null, null), mine);

        em.remove(selection);
        em.flush();

        assertThat(votes()).isZero();
    }

    @ParameterizedTest
    @CsvSource({
        "HANDED_OVER,HANDED_OVER,true,1",
        "ARCHIVED,HANDED_OVER,true,1",
        "ARCHIVED,APPROVED,false,0",
        "CLAIM_APPROVED,APPROVED,false,0",
        "HANDED_OVER,APPROVED,true,0"
    })
    void reunion_requiresConfirmedPhysicalHandover(
            String itemStatus, String claimStatus, boolean handedOver, long expected) {
        found(mine, itemStatus, claimStatus, handedOver);

        assertThat(records.countReturnedFinds(me.getProfileId(), now)).isEqualTo(expected);
    }

    @Test
    void reunion_personWhoLostTheItem_doesNotReceiveFinderCredit() {
        found(peer, "HANDED_OVER", "HANDED_OVER", true);

        assertThat(records.countReturnedFinds(me.getProfileId(), now)).isZero();
    }

    private long votes() {
        return records.countClosedVotes(
                me.getProfileId(), now.toLocalDate(), now.toLocalTime(), now);
    }

    private ProfileUser account() {
        return save(
                ProfileUser.builder()
                        .userKey(UUID.randomUUID().toString())
                        .displayName("fixture")
                        .build());
    }

    private Club club() {
        return save(
                Club.builder()
                        .name("private fixture")
                        .visibilityStatus("PRIVATE")
                        .membershipPolicy("APPROVAL")
                        .regionScope("NATIONWIDE")
                        .regionLabel("Korea")
                        .active(true)
                        .build());
    }

    private ClubProfile member(Club source, ProfileUser person) {
        var member =
                save(
                        ClubMember.builder()
                                .clubId(source.getClubId())
                                .profileId(person.getProfileId())
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(now.minusYears(1))
                                .build());

        return save(
                ClubProfile.builder()
                        .clubMemberId(member.getClubMemberId())
                        .displayName("fixture")
                        .build());
    }

    private void mentoring(
            Club source,
            ClubProfile mentor,
            ClubProfile mentee,
            String status,
            boolean a,
            boolean b) {
        var program =
                save(
                        MentoringProgram.builder()
                                .clubId(source.getClubId())
                                .title("private topic")
                                .description("private")
                                .statusCode("OPEN")
                                .pairCapacity(10)
                                .mentorCapacity(10)
                                .build());
        var mentorEnrollment =
                save(
                        MentoringEnrollment.builder()
                                .clubId(source.getClubId())
                                .mentoringProgramId(program.getMentoringProgramId())
                                .clubProfileId(mentor.getClubProfileId())
                                .memberName("mentor")
                                .roleCode("MENTOR")
                                .note("")
                                .statusCode("ENROLLED")
                                .build());
        var menteeEnrollment =
                save(
                        MentoringEnrollment.builder()
                                .clubId(source.getClubId())
                                .mentoringProgramId(program.getMentoringProgramId())
                                .clubProfileId(mentee.getClubProfileId())
                                .memberName("mentee")
                                .roleCode("MENTEE")
                                .note("")
                                .statusCode("ENROLLED")
                                .build());

        save(
                MentoringMatch.builder()
                        .clubId(source.getClubId())
                        .mentoringProgramId(program.getMentoringProgramId())
                        .mentorEnrollmentId(mentorEnrollment.getMentoringEnrollmentId())
                        .menteeEnrollmentId(menteeEnrollment.getMentoringEnrollmentId())
                        .mentorClubProfileId(mentor.getClubProfileId())
                        .menteeClubProfileId(mentee.getClubProfileId())
                        .mentorName("mentor")
                        .menteeName("mentee")
                        .note("")
                        .statusCode(status)
                        .mentorAccepted(a)
                        .menteeAccepted(b)
                        .responseDueDate(now.toLocalDate().plusDays(1))
                        .build());
    }

    private void duty(
            ClubProfile person, String assignmentStatus, String shiftStatus, LocalDateTime end) {
        var shift =
                save(
                        DutyShift.builder()
                                .clubId(club.getClubId())
                                .title("shift")
                                .location("private")
                                .instructions("")
                                .startsAt(end.minusHours(1))
                                .endsAt(end)
                                .capacity(3)
                                .statusCode(shiftStatus)
                                .build());

        save(
                DutyAssignment.builder()
                        .clubId(club.getClubId())
                        .dutyShiftId(shift.getDutyShiftId())
                        .clubProfileId(person.getClubProfileId())
                        .displayName("person")
                        .statusCode(assignmentStatus)
                        .build());
    }

    private CarpoolRide ride(ClubProfile driver, String status, LocalDateTime end) {
        return save(
                CarpoolRide.builder()
                        .clubId(club.getClubId())
                        .driverClubProfileId(driver.getClubProfileId())
                        .driverName("driver")
                        .title("ride")
                        .originArea("private")
                        .destinationArea("private")
                        .instructions("")
                        .meetingDetails("private")
                        .departsAt(end.minusHours(1))
                        .arrivesAt(end)
                        .passengerSeats(4)
                        .statusCode(status)
                        .build());
    }

    private void request(CarpoolRide ride, ClubProfile rider, String status) {
        save(
                CarpoolRequest.builder()
                        .clubId(club.getClubId())
                        .carpoolRideId(ride.getCarpoolRideId())
                        .riderClubProfileId(rider.getClubProfileId())
                        .riderName("rider")
                        .note("")
                        .statusCode(status)
                        .build());
    }

    private void loan(
            ClubProfile borrower, String status, Long processor, LocalDateTime processedAt) {
        var item =
                save(
                        EquipmentItem.builder()
                                .clubId(club.getClubId())
                                .name("item")
                                .active(true)
                                .build());

        save(
                EquipmentLoan.builder()
                        .clubId(club.getClubId())
                        .equipmentItemId(item.getEquipmentItemId())
                        .requesterClubProfileId(borrower.getClubProfileId())
                        .statusCode(status)
                        .dueAt(now.minusDays(2))
                        .purpose("fixture")
                        .processedByClubProfileId(processor)
                        .processedAt(processedAt)
                        .build());
    }

    private TournamentApplication tournament(
            ClubProfile entrant,
            String approval,
            String status,
            LocalDate end,
            boolean checked,
            Integer placement,
            boolean cancelled,
            boolean deleted) {
        var tournament =
                save(
                        TournamentRecord.builder()
                                .clubId(club.getClubId())
                                .authorClubProfileId(peer.getClubProfileId())
                                .title("private tournament")
                                .tournamentStatus(cancelled ? "CANCELLED" : "APPLICATION_OPEN")
                                .approvalStatus(approval)
                                .applicationStartAt(now.minusDays(8))
                                .applicationEndAt(now.minusDays(7))
                                .startDate(end.minusDays(1))
                                .endDate(end)
                                .matchFormat("TEAM")
                                .feeCurrencyCode("KRW")
                                .cancelledAt(cancelled ? now.minusDays(1) : null)
                                .deleted(deleted)
                                .build());

        return save(
                TournamentApplication.builder()
                        .tournamentRecordId(tournament.getTournamentRecordId())
                        .clubProfileId(entrant.getClubProfileId())
                        .applicationStatus(status)
                        .checkedInAt(checked ? now.minusDays(1) : null)
                        .checkedInByClubProfileId(checked ? peer.getClubProfileId() : null)
                        .placement(placement)
                        .build());
    }

    private void roster(TournamentApplication application, ClubProfile person) {
        save(
                TournamentRosterMember.builder()
                        .tournamentApplicationId(application.getTournamentApplicationId())
                        .clubProfileId(person.getClubProfileId())
                        .rosterRoleCode("MEMBER")
                        .sortOrder(0)
                        .build());
    }

    private ClubScheduleVote vote(LocalDate end, LocalTime endTime, LocalDateTime closedAt) {
        return save(
                ClubScheduleVote.builder()
                        .clubId(club.getClubId())
                        .authorClubProfileId(peer.getClubProfileId())
                        .title("private choice")
                        .voteStartDate(end.minusDays(2))
                        .voteEndDate(end)
                        .voteEndTime(endTime)
                        .closedAt(closedAt)
                        .build());
    }

    private ClubScheduleVoteSelection choice(ClubScheduleVote vote, ClubProfile person) {
        var option =
                save(
                        ClubScheduleVoteOption.builder()
                                .voteId(vote.getVoteId())
                                .optionLabel("secret")
                                .sortOrder(0)
                                .build());

        return save(
                ClubScheduleVoteSelection.builder()
                        .voteId(vote.getVoteId())
                        .voteOptionId(option.getVoteOptionId())
                        .clubProfileId(person.getClubProfileId())
                        .build());
    }

    private void found(
            ClubProfile finder, String itemStatus, String claimStatus, boolean handedOver) {
        var claimant = finder.getClubProfileId().equals(mine.getClubProfileId()) ? peer : mine;
        var item =
                save(
                        LostFoundItem.builder()
                                .clubId(club.getClubId())
                                .foundByClubProfileId(finder.getClubProfileId())
                                .title("private item")
                                .description("private")
                                .foundPlace("private")
                                .foundDate(now.toLocalDate().minusDays(2))
                                .statusCode(itemStatus)
                                .approvedClaimantClubProfileId(claimant.getClubProfileId())
                                .handledByClubProfileId(finder.getClubProfileId())
                                .handedOverAt(handedOver ? now.minusHours(1) : null)
                                .build());

        save(
                LostFoundClaim.builder()
                        .clubId(club.getClubId())
                        .itemId(item.getItemId())
                        .claimantClubProfileId(claimant.getClubProfileId())
                        .evidence("private")
                        .contactHint("private")
                        .statusCode(claimStatus)
                        .reviewedByClubProfileId(finder.getClubProfileId())
                        .reviewedAt(now.minusHours(1))
                        .build());
    }

    private <T> T save(T entity) {
        em.persist(entity);
        em.flush();

        return entity;
    }
}
