package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import semo.back.service.database.pub.entity.ProfileUser;

/** Bounded aggregates over existing ledgers, scoped to the authenticated account across clubs. */
public interface PersonalAchievementRecordRepository extends Repository<ProfileUser, Long> {
    @Query("""
            select count(distinct case when a.profileId = :profileId then b.profileId else null end) as mentees,
                   count(distinct case when b.profileId = :profileId then a.profileId else null end) as mentors
            from MentoringMatch r
            join MentoringProgram g on g.mentoringProgramId = r.mentoringProgramId and g.clubId = r.clubId
            join ClubProfile p on p.clubProfileId = r.mentorClubProfileId
            join ClubMember a on a.clubMemberId = p.clubMemberId and a.clubId = r.clubId
            join ClubProfile q on q.clubProfileId = r.menteeClubProfileId
            join ClubMember b on b.clubMemberId = q.clubMemberId and b.clubId = r.clubId
            where (a.profileId = :profileId or b.profileId = :profileId) and a.profileId <> b.profileId
              and r.mentorAccepted = true and r.menteeAccepted = true and r.statusCode in ('ACTIVE', 'ENDED')
            """)
    MentoringProgress countMentoringPartners(Long profileId);

    @Query("""
            select count(distinct s.dutyShiftId) from DutyAssignment a
            join DutyShift s on s.dutyShiftId = a.dutyShiftId and s.clubId = a.clubId
            join ClubProfile p on p.clubProfileId = a.clubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = a.clubId
            where m.profileId = :profileId and a.statusCode = 'COMPLETED' and s.statusCode = 'COMPLETED'
              and s.endsAt <= :now
            """)
    long countCompletedDuties(Long profileId, LocalDateTime now);

    @Query("""
            select count(r) from CarpoolRide r
            join ClubProfile p on p.clubProfileId = r.driverClubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = r.clubId
            where m.profileId = :profileId and r.statusCode = 'COMPLETED' and r.arrivesAt <= :now
              and exists (select q.carpoolRequestId from CarpoolRequest q
                  join ClubProfile c on c.clubProfileId = q.riderClubProfileId
                  join ClubMember b on b.clubMemberId = c.clubMemberId and b.clubId = r.clubId
                  where q.carpoolRideId = r.carpoolRideId and q.clubId = r.clubId
                    and q.statusCode = 'COMPLETED' and b.profileId <> :profileId)
            """)
    long countDrivenCarpools(Long profileId, LocalDateTime now);

    @Query("""
            select count(distinct r.carpoolRideId) from CarpoolRequest q
            join CarpoolRide r on r.carpoolRideId = q.carpoolRideId and r.clubId = q.clubId
            join ClubProfile p on p.clubProfileId = q.riderClubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = r.clubId
            join ClubProfile d on d.clubProfileId = r.driverClubProfileId
            join ClubMember b on b.clubMemberId = d.clubMemberId and b.clubId = r.clubId
            where m.profileId = :profileId and b.profileId <> :profileId and q.statusCode = 'COMPLETED'
              and r.statusCode = 'COMPLETED' and r.arrivesAt <= :now
            """)
    long countRiddenCarpools(Long profileId, LocalDateTime now);

    @Query("""
            select count(l) from EquipmentLoan l
            join EquipmentItem i on i.equipmentItemId = l.equipmentItemId and i.clubId = l.clubId
            join ClubProfile p on p.clubProfileId = l.requesterClubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = l.clubId
            where m.profileId = :profileId and l.statusCode = 'RETURNED'
              and l.processedByClubProfileId is not null and l.processedAt <= :now
            """)
    long countReturnedLoans(Long profileId, LocalDateTime now);

    @Query("""
            select count(distinct t.tournamentRecordId) as appearances,
                   count(distinct case when a.placement between 1 and 3 then t.tournamentRecordId else null end) as podiums,
                   count(distinct case when a.placement = 1 then t.tournamentRecordId else null end) as wins
            from TournamentApplication a
            join TournamentRecord t on t.tournamentRecordId = a.tournamentRecordId
            join ClubProfile p on (p.clubProfileId = a.clubProfileId or exists
                (select r.tournamentRosterMemberId from TournamentRosterMember r
                 where r.tournamentApplicationId = a.tournamentApplicationId and r.clubProfileId = p.clubProfileId))
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = t.clubId
            where m.profileId = :profileId and a.applicationStatus = 'APPROVED'
              and a.checkedInAt <= :now and a.checkedInByClubProfileId is not null
              and t.approvalStatus = 'APPROVED' and t.deleted = false and t.cancelledAt is null
              and t.tournamentStatus <> 'CANCELLED' and t.endDate < :today
            """)
    TournamentProgress countTournamentRecords(Long profileId, LocalDate today, LocalDateTime now);

    @Query("""
            select count(distinct v.voteId) from ClubScheduleVoteSelection s
            join ClubScheduleVote v on v.voteId = s.voteId
            join ClubScheduleVoteOption o on o.voteOptionId = s.voteOptionId and o.voteId = v.voteId
            join ClubProfile p on p.clubProfileId = s.clubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = v.clubId
            where m.profileId = :profileId and (v.closedAt <= :now or v.voteEndDate < :today
              or (v.voteEndDate = :today and v.voteEndTime <= :time))
            """)
    long countClosedVotes(Long profileId, LocalDate today, LocalTime time, LocalDateTime now);

    @Query("""
            select count(distinct i.itemId) from LostFoundItem i
            join LostFoundClaim c on c.itemId = i.itemId and c.clubId = i.clubId
                and c.claimantClubProfileId = i.approvedClaimantClubProfileId
            join ClubProfile p on p.clubProfileId = i.foundByClubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = i.clubId
            join ClubProfile q on q.clubProfileId = c.claimantClubProfileId
            join ClubMember b on b.clubMemberId = q.clubMemberId and b.clubId = i.clubId
            where m.profileId = :profileId and b.profileId <> :profileId and i.statusCode in ('HANDED_OVER', 'ARCHIVED')
              and i.handedOverAt <= :now and i.handledByClubProfileId is not null
              and c.statusCode = 'HANDED_OVER' and c.reviewedByClubProfileId is not null
            """)
    long countReturnedFinds(Long profileId, LocalDateTime now);

    interface MentoringProgress { long getMentees(); long getMentors(); }
    interface TournamentProgress { long getAppearances(); long getPodiums(); long getWins(); }
}
