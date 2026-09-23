package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import semo.back.service.database.pub.entity.DecisionRecord;

/** Current progress is derived separately from the immutable confirmed decision content. */
public interface DecisionFollowUpRepository extends Repository<DecisionRecord, Long> {
    @Query(
            value =
                    """
            select d.decision_record_id as decisionRecordId,
                   count(t.todo_item_id) as totalCount,
                   sum(case when t.status_code = 'COMPLETED' then 1 else 0 end) as completedCount,
                   sum(case when t.status_code in ('OPEN', 'IN_PROGRESS') and t.due_at < :now then 1 else 0 end) as overdueCount
            from decision_record d
            join todo_item t on t.club_id = d.club_id
              and (t.linked_decision_record_id = d.decision_record_id or exists (
                select 1 from decision_resource_link l
                where l.decision_record_id = d.decision_record_id
                  and l.resource_type = 'TODO_ITEM' and l.relation_type = 'FOLLOW_UP'
                  and l.resource_id = t.todo_item_id
              ))
            where d.club_id = :clubId and d.deleted = false
              and d.decision_record_id in :recordIds and t.status_code <> 'CANCELED'
            group by d.decision_record_id
            """,
            nativeQuery = true)
    List<Progress> findProgress(Long clubId, Collection<Long> recordIds, LocalDateTime now);

    interface Progress {
        Long getDecisionRecordId();

        long getTotalCount();

        long getCompletedCount();

        long getOverdueCount();
    }
}
