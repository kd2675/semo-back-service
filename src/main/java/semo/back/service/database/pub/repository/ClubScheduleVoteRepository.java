package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ClubScheduleVote;

public interface ClubScheduleVoteRepository extends JpaRepository<ClubScheduleVote, Long> {
    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from ClubScheduleVote v where v.clubId=:clubId and v.voteId=:voteId")
    Optional<ClubScheduleVote> findForUpdate(Long clubId, Long voteId);

    @Query(
            "select v from ClubScheduleVote v, ScheduleVoteReminder r where r.voteId=v.voteId and r.enabled=true and v.closedAt is null and v.voteId>:afterId and v.voteEndDate>=:today order by v.voteId")
    List<ClubScheduleVote> findReminderCandidates(
            Long afterId, LocalDate today, org.springframework.data.domain.Pageable page);

    Optional<ClubScheduleVote> findByVoteIdAndClubId(Long voteId, Long clubId);

    Optional<ClubScheduleVote> findByLinkedNoticeId(Long linkedNoticeId);

    List<ClubScheduleVote> findByLinkedNoticeIdIn(Collection<Long> linkedNoticeIds);

    List<ClubScheduleVote> findAllByVoteIdIn(Collection<Long> voteIds);

    @Query(
            """
            select v
            from ClubScheduleVote v
            where v.clubId = :clubId
              and v.sharedToBoard = true
            order by v.voteStartDate desc, v.voteStartTime desc, v.voteId desc
            """)
    List<ClubScheduleVote> findAllByClubIdAndSharedToBoardTrue(Long clubId);

    @Query(
            """
            select v
            from ClubScheduleVote v
            where v.clubId = :clubId
              and v.sharedToCalendar = true
            order by v.voteStartDate desc, v.voteStartTime desc, v.voteId desc
            """)
    List<ClubScheduleVote> findAllByClubIdAndSharedToCalendarTrue(Long clubId);

    @Query(
            """
            select v
            from ClubScheduleVote v
            where v.clubId = :clubId
              and v.sharedToCalendar = true
              and v.voteStartDate <= :monthEnd
              and v.voteEndDate >= :monthStart
            order by v.voteStartDate asc, v.voteStartTime asc, v.voteId desc
            """)
    List<ClubScheduleVote> findAllByClubIdForMonth(
            Long clubId, LocalDate monthStart, LocalDate monthEnd);

    @Query(
            """
            select v
            from ClubScheduleVote v
            where v.clubId = :clubId
              and (
                    :queryText is null
                    or lower(v.title) like lower(concat('%', :queryText, '%'))
                  )
            order by v.voteStartDate desc, v.voteStartTime desc, v.voteId desc
            """)
    List<ClubScheduleVote> findAllByClubIdForPollHome(Long clubId, String queryText);

    @Query(
            """
            select count(vote)
            from ClubScheduleVote vote
            where vote.clubId = :clubId
              and vote.closedAt is null
              and (
                    vote.voteStartDate < :today
                    or (
                         vote.voteStartDate = :today
                         and (vote.voteStartTime is null or vote.voteStartTime <= :nowTime)
                       )
                  )
              and (
                    vote.voteEndDate > :today
                    or (
                         vote.voteEndDate = :today
                         and (vote.voteEndTime is null or vote.voteEndTime >= :nowTime)
                       )
                  )
              and not exists (
                    select selection.voteSelectionId
                    from ClubScheduleVoteSelection selection
                    where selection.voteId = vote.voteId
                      and selection.clubProfileId = :clubProfileId
                  )
            """)
    long countPendingSelections(
            Long clubId, Long clubProfileId, LocalDate today, LocalTime nowTime);
}
