package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.time.LocalTime;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import semo.back.service.database.pub.entity.ProfileUser;

/** Bounded aggregates over existing ledgers, scoped to the authenticated account across clubs. */
public interface PersonalAchievementRecordRepository extends Repository<ProfileUser, Long> {
    default MentoringProgress countMentoringPartners(Long profileId) {
        return countMentoringPartnersByProfiles(List.of(profileId)).stream()
                .findFirst()
                .orElse(new EmptyMentoringProgress(profileId));
    }

    default long countCompletedDuties(Long profileId, LocalDateTime now) {
        return countCompletedDutiesByProfiles(List.of(profileId), now).stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    default long countDrivenCarpools(Long profileId, LocalDateTime now) {
        return countDrivenCarpoolsByProfiles(List.of(profileId), now).stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    default long countRiddenCarpools(Long profileId, LocalDateTime now) {
        return countRiddenCarpoolsByProfiles(List.of(profileId), now).stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    default long countReturnedLoans(Long profileId, LocalDateTime now) {
        return countReturnedLoansByProfiles(List.of(profileId), now).stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    default TournamentProgress countTournamentRecords(
            Long profileId, LocalDate today, LocalDateTime now) {
        return countTournamentRecordsByProfiles(List.of(profileId), today, now).stream()
                .findFirst()
                .orElse(new EmptyTournamentProgress(profileId));
    }

    default long countClosedVotes(
            Long profileId, LocalDate today, LocalTime time, LocalDateTime now) {
        return countClosedVotesByProfiles(List.of(profileId), today, time, now).stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    default long countReturnedFinds(Long profileId, LocalDateTime now) {
        return countReturnedFindsByProfiles(List.of(profileId), now).stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    interface MentoringProgress {
        Long getProfileId();

        long getMentees();

        long getMentors();
    }

    interface TournamentProgress {
        Long getProfileId();

        long getAppearances();

        long getPodiums();

        long getWins();
    }

    // Shared bulk queries: activity capture and owner read repair use the same eligibility rules.
    @Query(
            """
            select owner.profileId as profileId, count(distinct case when a.profileId = owner.profileId then b.profileId else null end) as mentees,
                   count(distinct case when b.profileId = owner.profileId then a.profileId else null end) as mentors
            from MentoringMatch r
            join MentoringProgram g on g.mentoringProgramId = r.mentoringProgramId and g.clubId = r.clubId
            join ClubProfile p on p.clubProfileId = r.mentorClubProfileId
            join ClubMember a on a.clubMemberId = p.clubMemberId and a.clubId = r.clubId
            join ClubProfile q on q.clubProfileId = r.menteeClubProfileId
            join ClubMember b on b.clubMemberId = q.clubMemberId and b.clubId = r.clubId
            join ProfileUser owner on (owner.profileId = a.profileId or owner.profileId = b.profileId)
            where owner.profileId in :profileIds and a.profileId <> b.profileId
              and r.mentorAccepted = true and r.menteeAccepted = true and r.statusCode in ('ACTIVE', 'ENDED')
            group by owner.profileId
            """)
    List<MentoringProgress> countMentoringPartnersByProfiles(Collection<Long> profileIds);

    @Query(
            """
            select m.profileId as profileId, count(distinct s.dutyShiftId) as value from DutyAssignment a
            join DutyShift s on s.dutyShiftId = a.dutyShiftId and s.clubId = a.clubId
            join ClubProfile p on p.clubProfileId = a.clubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = a.clubId
            where m.profileId in :profileIds and a.statusCode = 'COMPLETED' and s.statusCode = 'COMPLETED'
              and s.endsAt <= :now
            group by m.profileId
            """)
    List<AchievementProgressRow> countCompletedDutiesByProfiles(
            Collection<Long> profileIds, LocalDateTime now);

    @Query(
            """
            select m.profileId as profileId, count(r) as value from CarpoolRide r
            join ClubProfile p on p.clubProfileId = r.driverClubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = r.clubId
            where m.profileId in :profileIds and r.statusCode = 'COMPLETED' and r.arrivesAt <= :now
              and exists (select q.carpoolRequestId from CarpoolRequest q
                  join ClubProfile c on c.clubProfileId = q.riderClubProfileId
                  join ClubMember b on b.clubMemberId = c.clubMemberId and b.clubId = r.clubId
                  where q.carpoolRideId = r.carpoolRideId and q.clubId = r.clubId
                    and q.statusCode = 'COMPLETED' and b.profileId <> m.profileId)
            group by m.profileId
            """)
    List<AchievementProgressRow> countDrivenCarpoolsByProfiles(
            Collection<Long> profileIds, LocalDateTime now);

    @Query(
            """
            select m.profileId as profileId, count(distinct r.carpoolRideId) as value from CarpoolRequest q
            join CarpoolRide r on r.carpoolRideId = q.carpoolRideId and r.clubId = q.clubId
            join ClubProfile p on p.clubProfileId = q.riderClubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = r.clubId
            join ClubProfile d on d.clubProfileId = r.driverClubProfileId
            join ClubMember b on b.clubMemberId = d.clubMemberId and b.clubId = r.clubId
            where m.profileId in :profileIds and b.profileId <> m.profileId and q.statusCode = 'COMPLETED'
              and r.statusCode = 'COMPLETED' and r.arrivesAt <= :now
            group by m.profileId
            """)
    List<AchievementProgressRow> countRiddenCarpoolsByProfiles(
            Collection<Long> profileIds, LocalDateTime now);

    @Query(
            """
            select m.profileId as profileId, count(l) as value from EquipmentLoan l
            join EquipmentItem i on i.equipmentItemId = l.equipmentItemId and i.clubId = l.clubId
            join ClubProfile p on p.clubProfileId = l.requesterClubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = l.clubId
            where m.profileId in :profileIds and l.statusCode = 'RETURNED'
              and l.processedByClubProfileId is not null and l.processedAt <= :now
            group by m.profileId
            """)
    List<AchievementProgressRow> countReturnedLoansByProfiles(
            Collection<Long> profileIds, LocalDateTime now);

    @Query(
            """
            select m.profileId as profileId, count(distinct t.tournamentRecordId) as appearances,
                   count(distinct case when a.placement between 1 and 3 then t.tournamentRecordId else null end) as podiums,
                   count(distinct case when a.placement = 1 then t.tournamentRecordId else null end) as wins
            from TournamentApplication a
            join TournamentRecord t on t.tournamentRecordId = a.tournamentRecordId
            join ClubProfile p on (p.clubProfileId = a.clubProfileId or exists
                (select r.tournamentRosterMemberId from TournamentRosterMember r
                 where r.tournamentApplicationId = a.tournamentApplicationId and r.clubProfileId = p.clubProfileId))
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = t.clubId
            where m.profileId in :profileIds and a.applicationStatus = 'APPROVED'
              and a.checkedInAt <= :now and a.checkedInByClubProfileId is not null
              and t.approvalStatus = 'APPROVED' and t.deleted = false and t.cancelledAt is null
              and t.tournamentStatus <> 'CANCELLED' and t.endDate < :today
            group by m.profileId
            """)
    List<TournamentProgress> countTournamentRecordsByProfiles(
            Collection<Long> profileIds, LocalDate today, LocalDateTime now);

    @Query(
            """
            select m.profileId as profileId, count(distinct v.voteId) as value from ClubScheduleVoteSelection s
            join ClubScheduleVote v on v.voteId = s.voteId
            join ClubScheduleVoteOption o on o.voteOptionId = s.voteOptionId and o.voteId = v.voteId
            join ClubProfile p on p.clubProfileId = s.clubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = v.clubId
            where m.profileId in :profileIds and (v.closedAt <= :now or v.voteEndDate < :today
              or (v.voteEndDate = :today and v.voteEndTime <= :time))
            group by m.profileId
            """)
    List<AchievementProgressRow> countClosedVotesByProfiles(
            Collection<Long> profileIds, LocalDate today, LocalTime time, LocalDateTime now);

    @Query(
            """
            select m.profileId as profileId, count(distinct i.itemId) as value from LostFoundItem i
            join LostFoundClaim c on c.itemId = i.itemId and c.clubId = i.clubId
                and c.claimantClubProfileId = i.approvedClaimantClubProfileId
            join ClubProfile p on p.clubProfileId = i.foundByClubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = i.clubId
            join ClubProfile q on q.clubProfileId = c.claimantClubProfileId
            join ClubMember b on b.clubMemberId = q.clubMemberId and b.clubId = i.clubId
            where m.profileId in :profileIds and b.profileId <> m.profileId and i.statusCode in ('HANDED_OVER', 'ARCHIVED')
              and i.handedOverAt <= :now and i.handledByClubProfileId is not null
              and c.statusCode = 'HANDED_OVER' and c.reviewedByClubProfileId is not null
            group by m.profileId
            """)
    List<AchievementProgressRow> countReturnedFindsByProfiles(
            Collection<Long> profileIds, LocalDateTime now);

    record EmptyMentoringProgress(Long profileId) implements MentoringProgress {

        public Long getProfileId() {
            return profileId;
        }

        public long getMentees() {
            return 0;
        }

        public long getMentors() {
            return 0;
        }
    }

    record EmptyTournamentProgress(Long profileId) implements TournamentProgress {

        public Long getProfileId() {
            return profileId;
        }

        public long getAppearances() {
            return 0;
        }

        public long getPodiums() {
            return 0;
        }

        public long getWins() {
            return 0;
        }
    }
}
