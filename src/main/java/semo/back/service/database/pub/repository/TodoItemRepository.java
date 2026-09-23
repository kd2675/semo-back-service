package semo.back.service.database.pub.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.TodoItem;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TodoItemRepository extends JpaRepository<TodoItem, Long> {
    @Query(
            """
        select t from TodoItem t where t.recurrenceMode = 'CALENDAR' and t.recurrenceFrequency <> 'NONE'
        and t.nextOccurrenceAt <= :now and t.statusCode <> 'CANCELED'
        and exists (select f.clubFeatureId from ClubFeature f where f.clubId = t.clubId and f.featureKey = 'TODO' and f.enabled = true)
        order by t.nextOccurrenceAt, t.todoItemId
        """)
    List<TodoItem> findCalendarDue(LocalDateTime now, Pageable pageable);

    @Query(
            "select t from TodoItem t where t.clubId = :clubId and t.responsiblePositionId = :positionId order by case when t.statusCode in ('COMPLETED', 'CANCELED') then 1 else 0 end, case when t.dueAt is null then 1 else 0 end, t.dueAt, t.todoItemId desc")
    List<TodoItem> findPositionWork(Long clubId, Long positionId, Pageable pageable);

    @Query(
            "select t from TodoItem t where t.clubId = :clubId and t.responsiblePositionId = :positionId and t.statusCode not in ('COMPLETED', 'CANCELED') order by case when t.dueAt is null then 1 else 0 end, t.dueAt, t.todoItemId desc")
    List<TodoItem> findPositionPending(Long clubId, Long positionId, Pageable pageable);

    @Query(
            "select t from TodoItem t where t.clubId = :clubId and t.responsiblePositionId = :positionId and t.statusCode = 'COMPLETED' and (:beforeId is null or t.todoItemId < :beforeId) order by t.todoItemId desc")
    List<TodoItem> findPositionExamples(
            Long clubId, Long positionId, Long beforeId, Pageable pageable);

    boolean existsByClubIdAndStatusCodeNot(Long clubId, String statusCode);

    List<TodoItem> findByClubIdOrderByTodoItemIdDesc(Long clubId);

    List<TodoItem> findByClubIdOrderByTodoItemIdDesc(Long clubId, Pageable pageable);

    List<TodoItem> findByClubIdAndAssignedClubProfileIdOrderByTodoItemIdDesc(
            Long clubId, Long assignedClubProfileId);

    @Query(
            """
            select t
            from TodoItem t
            where t.clubId = :clubId
              and (
                    exists(select a.clubMemberPositionId from ClubMemberPosition a join ClubProfile cp on cp.clubMemberId = a.clubMemberId
                      join ClubPosition pos on pos.clubPositionId = a.clubPositionId and pos.active = true and pos.clubId = t.clubId
                      where a.clubPositionId = t.responsiblePositionId and cp.clubProfileId = :clubProfileId)
                    or t.assignedClubProfileId = :clubProfileId
                    or exists (
                        select assignee.todoItemAssigneeId
                        from TodoItemAssignee assignee
                        where assignee.todoItemId = t.todoItemId
                          and assignee.clubProfileId = :clubProfileId
                    )
                  )
            order by t.todoItemId desc
            """)
    List<TodoItem> findAssignedTodos(Long clubId, Long clubProfileId);

    List<TodoItem> findTop5ByClubIdAndCompletedByClubProfileIdOrderByTodoItemIdDesc(
            Long clubId, Long completedByClubProfileId);

    Optional<TodoItem> findByTodoItemIdAndClubId(Long todoItemId, Long clubId);

    Optional<TodoItem> findByRecurrenceSourceTodoItemId(Long recurrenceSourceTodoItemId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            """
            select todo
            from TodoItem todo
            where todo.todoItemId = :todoItemId
              and todo.clubId = :clubId
            """)
    Optional<TodoItem> findForUpdate(Long todoItemId, Long clubId);

    @Query(
            """
            select t
            from TodoItem t
            where t.clubId = :clubId
              and t.assignmentMode = 'OPEN_SUPPORT'
              and t.statusCode in ('OPEN', 'IN_PROGRESS')
              and (
                    select count(assignee.todoItemAssigneeId)
                    from TodoItemAssignee assignee
                    where assignee.todoItemId = t.todoItemId
                  ) < t.recruitmentCapacity
            order by
              case when t.dueAt is null then 1 else 0 end,
              t.dueAt asc,
              t.todoItemId desc
            """)
    List<TodoItem> findClaimableTodos(Long clubId, Pageable pageable);

    @Query(
            """
            select count(t)
            from TodoItem t
            where t.clubId = :clubId
              and t.assignmentMode = 'OPEN_SUPPORT'
              and t.statusCode in ('OPEN', 'IN_PROGRESS')
              and (
                    select count(assignee.todoItemAssigneeId)
                    from TodoItemAssignee assignee
                    where assignee.todoItemId = t.todoItemId
                  ) < t.recruitmentCapacity
            """)
    long countClaimableTodos(Long clubId);

    @Query(
            """
            select count(t)
            from TodoItem t
            where t.clubId = :clubId
              and (
                    t.assignedClubProfileId = :clubProfileId
                    or exists (
                        select assignee.todoItemAssigneeId
                        from TodoItemAssignee assignee
                        where assignee.todoItemId = t.todoItemId
                          and assignee.clubProfileId = :clubProfileId
                    )
                  )
              and t.statusCode not in ('COMPLETED', 'CANCELED')
            """)
    long countActiveAssigned(Long clubId, Long clubProfileId);

    @Query(
            """
            select count(t)
            from TodoItem t
            where t.clubId = :clubId
              and (
                    t.assignedClubProfileId = :clubProfileId
                    or exists (
                        select assignee.todoItemAssigneeId
                        from TodoItemAssignee assignee
                        where assignee.todoItemId = t.todoItemId
                          and assignee.clubProfileId = :clubProfileId
                    )
                  )
              and t.statusCode not in ('COMPLETED', 'CANCELED')
              and t.dueAt is not null
              and t.dueAt < :now
            """)
    long countOverdueAssigned(Long clubId, Long clubProfileId, LocalDateTime now);

    @Query(
            """
            select count(t)
            from TodoItem t
            where t.clubId = :clubId
              and t.statusCode not in ('COMPLETED', 'CANCELED')
            """)
    long countActiveForAdmin(Long clubId);

    long countByClubIdAndStatusCode(Long clubId, String statusCode);

    long countByClubIdAndStatusCodeIn(Long clubId, Collection<String> statusCodes);

    @Query(
            """
            select t
            from TodoItem t
            where t.clubId = :clubId
              and t.statusCode in :statusCodes
            order by
              case when t.dueAt is null then 1 else 0 end,
              t.dueAt asc,
              t.todoItemId asc
            """)
    List<TodoItem> findByStatusCodes(
            Long clubId, Collection<String> statusCodes, Pageable pageable);

    @Query(
            """
            select t
            from TodoItem t
            where t.clubId = :clubId
              and t.statusCode in :statusCodes
            order by t.todoItemId desc
            """)
    List<TodoItem> findAllByStatusCodes(Long clubId, Collection<String> statusCodes);

    @Query(
            """
            select count(t)
            from TodoItem t
            where t.clubId = :clubId
              and (
                    (t.dueAt is not null and t.dueAt >= :from and t.dueAt < :toExclusive)
                    or (t.dueAt is null and t.createDate >= :from and t.createDate < :toExclusive)
                  )
            """)
    long countWithinTerm(Long clubId, LocalDateTime from, LocalDateTime toExclusive);

    @Query(
            """
            select count(t)
            from TodoItem t
            where t.clubId = :clubId
              and t.statusCode not in ('COMPLETED', 'CANCELED')
              and t.dueAt is not null
              and t.dueAt < :now
            """)
    long countOverdueForAdmin(Long clubId, LocalDateTime now);

    @Query(
            """
            select t
            from TodoItem t
            where t.clubId = :clubId
              and (:cursorTodoItemId is null or t.todoItemId < :cursorTodoItemId)
              and (
                    :statusFilter is null
                    or :statusFilter = 'ALL'
                    or (
                        :statusFilter = 'OVERDUE'
                        and t.dueAt is not null
                        and t.dueAt < :now
                        and t.statusCode not in :terminalStatuses
                    )
                    or (:statusFilter = 'UNFINISHED' and t.statusCode not in :terminalStatuses)
                    or t.statusCode = :statusFilter
                  )
              and (
                    :assignmentFilter is null
                    or :assignmentFilter = 'ALL'
                    or (
                        :assignmentFilter = 'ASSIGNED'
                        and (
                            t.responsiblePositionId is not null
                            or t.assignedClubProfileId is not null
                            or exists (
                                select assignee.todoItemAssigneeId
                                from TodoItemAssignee assignee
                                where assignee.todoItemId = t.todoItemId
                            )
                        )
                    )
                    or (
                        :assignmentFilter = 'UNASSIGNED'
                        and t.responsiblePositionId is null
                        and t.assignedClubProfileId is null
                        and not exists (
                            select assignee.todoItemAssigneeId
                            from TodoItemAssignee assignee
                            where assignee.todoItemId = t.todoItemId
                        )
                    )
                    or (:assignmentFilter = 'OPEN_SUPPORT' and t.assignmentMode = 'OPEN_SUPPORT')
                    or (:assignmentFilter = 'DIRECT_ASSIGN' and t.assignmentMode = 'DIRECT_ASSIGN')
                  )
              and (
                    :applicationFilter is null
                    or :applicationFilter = 'ALL'
                    or exists (
                        select 1
                        from TodoItemApplication application
                        where application.todoItemId = t.todoItemId
                          and application.applicationStatus = :applicationFilter
                    )
                  )
              and (lower(t.title) like :searchPattern escape '!' or lower(t.description) like :searchPattern escape '!')
              and (:assignmentModeFilter = 'ALL' or t.assignmentMode = :assignmentModeFilter)
              and (:assigneeProfileId is null
                   or t.assignedClubProfileId = :assigneeProfileId
                   or exists (select a.todoItemAssigneeId from TodoItemAssignee a
                              where a.todoItemId = t.todoItemId and a.clubProfileId = :assigneeProfileId)
                   or exists (select a.clubMemberPositionId from ClubMemberPosition a
                              join ClubProfile cp on cp.clubMemberId = a.clubMemberId
                              join ClubPosition pos on pos.clubPositionId = a.clubPositionId and pos.active = true and pos.clubId = t.clubId
                              where a.clubPositionId = t.responsiblePositionId and cp.clubProfileId = :assigneeProfileId))
              and (:dueFilter = 'ALL'
                   or (:dueFilter = 'NO_DUE' and t.dueAt is null)
                   or (:dueFilter = 'TODAY' and t.dueAt >= :dayStart and t.dueAt < :nextDayStart)
                   or (:dueFilter = 'NEXT_7_DAYS' and t.dueAt >= :dayStart and t.dueAt < :weekEnd)
                   or (:dueFilter = 'OVERDUE' and t.dueAt < :now and t.statusCode not in :terminalStatuses))
            order by t.todoItemId desc
            """)
    List<TodoItem> findAdminFeed(
            Long clubId,
            String statusFilter,
            String assignmentFilter,
            String applicationFilter,
            Long cursorTodoItemId,
            LocalDateTime now,
            Collection<String> terminalStatuses,
            String searchPattern,
            String dueFilter,
            String assignmentModeFilter,
            Long assigneeProfileId,
            LocalDateTime dayStart,
            LocalDateTime nextDayStart,
            LocalDateTime weekEnd,
            Pageable pageable);
}
