package semo.back.service.database.pub.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ClubProfile;

public interface ClubProfileRepository extends JpaRepository<ClubProfile, Long> {
    @Query(
            "select p.clubProfileId from ClubProfile p, ClubMember m where p.clubMemberId=m.clubMemberId and m.clubId=:clubId and m.membershipStatus='ACTIVE' and p.clubProfileId>:afterId and not exists(select s.voteSelectionId from ClubScheduleVoteSelection s where s.voteId=:voteId and s.clubProfileId=p.clubProfileId) order by p.clubProfileId")
    List<Long> findUnansweredVoteProfiles(
            Long clubId, Long voteId, Long afterId, org.springframework.data.domain.Pageable page);

    Optional<ClubProfile> findByClubMemberId(Long clubMemberId);

    List<ClubProfile> findByClubMemberIdIn(Collection<Long> clubMemberIds);

    @Query(
            """
            select new semo.back.service.database.pub.repository.ClubMemberDisplayRow(
                profile.clubProfileId, profile.displayName, profile.avatarFileName, member.roleCode, member.membershipStatus)
            from ClubProfile profile, ClubMember member
            where profile.clubMemberId = member.clubMemberId and member.clubId = :clubId
              and profile.clubProfileId in :clubProfileIds
            """)
    List<ClubMemberDisplayRow> findMemberDisplays(Long clubId, Collection<Long> clubProfileIds);

    @Query(
            """
            select new semo.back.service.database.pub.repository.ClubMemberDisplayRow(
                profile.clubProfileId, profile.displayName, profile.avatarFileName, member.roleCode, member.membershipStatus)
            from ClubProfile profile, ClubMember member
            where profile.clubMemberId = member.clubMemberId and member.clubId = :clubId
              and (member.membershipStatus = 'ACTIVE' or exists (
                  select participant.clubEventParticipantId from ClubEventParticipant participant
                  where participant.eventId = :eventId and participant.clubProfileId = profile.clubProfileId))
            """)
    List<ClubMemberDisplayRow> findAttendanceMembers(Long clubId, Long eventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select profile from ClubProfile profile where profile.clubProfileId = :clubProfileId")
    Optional<ClubProfile> findForUpdateByClubProfileId(Long clubProfileId);
}
