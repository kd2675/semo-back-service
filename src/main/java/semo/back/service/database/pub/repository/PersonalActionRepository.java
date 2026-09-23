package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import semo.back.service.database.pub.entity.ProfileUser;

public interface PersonalActionRepository extends Repository<ProfileUser, Long> {
    interface ActionRow {
        Long getId();

        Long getClubId();

        String getClubName();

        String getTitle();

        LocalDateTime getDueAt();
    }

    interface VoteRow {
        Long getId();

        Long getClubId();

        String getClubName();

        String getTitle();

        LocalDate getEndDate();

        LocalTime getEndTime();
    }

    String MEMBERSHIP =
            " join ClubMember m on m.clubId = c.clubId and m.profileId = :profileId and m.membershipStatus = 'ACTIVE' "
                    + " join ClubProfile p on p.clubMemberId = m.clubMemberId ";

    @Query(
            "select e.eventId as id, c.clubId as clubId, c.name as clubName, e.title as title, e.startAt as dueAt "
                    + "from ClubScheduleEvent e join Club c on c.clubId = e.clubId "
                    + MEMBERSHIP
                    + "join ClubFeature f on f.clubId = c.clubId and f.featureKey = 'SCHEDULE_MANAGE' and f.enabled = true "
                    + "where c.active = true and e.eventStatus <> 'CANCELLED' and e.startAt >= :now and e.startAt <= :until "
                    + "order by e.startAt, e.eventId")
    List<ActionRow> events(
            Long profileId, LocalDateTime now, LocalDateTime until, Pageable pageable);

    @Query(
            "select t.todoItemId as id, c.clubId as clubId, c.name as clubName, t.title as title, t.dueAt as dueAt "
                    + "from TodoItem t join Club c on c.clubId = t.clubId "
                    + MEMBERSHIP
                    + "join ClubFeature f on f.clubId = c.clubId and f.featureKey = 'TODO' and f.enabled = true "
                    + "where c.active = true and t.statusCode not in ('COMPLETED', 'CANCELED') "
                    + "and (exists(select pa.clubMemberPositionId from ClubMemberPosition pa join ClubPosition pos on pos.clubPositionId = pa.clubPositionId and pos.active = true and pos.clubId = c.clubId where pa.clubMemberId = m.clubMemberId and pa.clubPositionId = t.responsiblePositionId) or t.assignedClubProfileId = p.clubProfileId or exists(select a.todoItemAssigneeId from TodoItemAssignee a where a.todoItemId = t.todoItemId and a.clubProfileId = p.clubProfileId)) "
                    + "order by case when t.dueAt is null then 1 else 0 end, t.dueAt, t.todoItemId")
    List<ActionRow> todos(Long profileId, Pageable pageable);

    @Query(
            "select v.voteId as id, c.clubId as clubId, c.name as clubName, v.title as title, v.voteEndDate as endDate, v.voteEndTime as endTime "
                    + "from ClubScheduleVote v join Club c on c.clubId = v.clubId "
                    + MEMBERSHIP
                    + "join ClubFeature f on f.clubId = c.clubId and f.featureKey = 'POLL' and f.enabled = true "
                    + "where c.active = true and v.closedAt is null "
                    + "and (v.voteStartDate < :today or (v.voteStartDate = :today and (v.voteStartTime is null or v.voteStartTime <= :time))) "
                    + "and (v.voteEndDate > :today or (v.voteEndDate = :today and (v.voteEndTime is null or v.voteEndTime >= :time))) "
                    + "and not exists(select s.voteSelectionId from ClubScheduleVoteSelection s where s.voteId = v.voteId and s.clubProfileId = p.clubProfileId) "
                    + "order by v.voteEndDate, v.voteEndTime, v.voteId")
    List<VoteRow> votes(Long profileId, LocalDate today, LocalTime time, Pageable pageable);
}
