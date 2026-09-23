package semo.back.service.database.pub.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ClubActivityLog;

/** Bounded aggregate reads; no member directory or activity-feed pagination is used as a total. */
public interface ClubStatisticsRepository extends JpaRepository<ClubActivityLog, Long> {
    interface MemberRow {
        String getStatus();

        String getRole();

        long getCount();
    }

    interface DayRow {
        LocalDate getDay();

        long getCount();
    }

    interface ComparisonRow {
        long getCurrent();

        long getPrevious();
    }

    interface ActivityRow {
        long getCurrentActors();

        long getPreviousActors();

        long getCurrentSuccess();

        long getPreviousSuccess();

        long getCurrentFailures();

        long getPreviousFailures();
    }

    interface AttendanceRow {
        String getStatus();

        long getCount();
    }

    interface TaskRow {
        long getCompleted();

        long getPreviousCompleted();

        long getOpen();

        long getInProgress();

        long getOverdue();
    }

    interface FinanceRow {
        String getCurrency();

        BigDecimal getCollected();

        BigDecimal getPreviousCollected();

        BigDecimal getPendingAmount();

        BigDecimal getOverdueAmount();

        long getPendingCount();

        long getOverdueCount();

        long getUndatedPaidCount();
    }

    @Query(
            """
            select m.membershipStatus as status, m.roleCode as role, count(m) as count
            from ClubMember m where m.clubId = :clubId group by m.membershipStatus, m.roleCode
            """)
    List<MemberRow> members(Long clubId);

    @Query(
            """
            select cast(m.joinedAt as LocalDate) as day, count(m) as count
            from ClubMember m where m.clubId = :clubId and m.membershipStatus <> 'PENDING'
              and m.joinedAt >= :from and m.joinedAt < :to
            group by cast(m.joinedAt as LocalDate)
            """)
    List<DayRow> joins(Long clubId, LocalDateTime from, LocalDateTime to);

    @Query(
            """
            select count(distinct case when a.createDate >= :split and a.statusCode = 'SUCCESS' then a.actorClubMemberId end) as currentActors,
              count(distinct case when a.createDate < :split and a.statusCode = 'SUCCESS' then a.actorClubMemberId end) as previousActors,
              coalesce(sum(case when a.createDate >= :split and a.statusCode = 'SUCCESS' then 1 else 0 end), 0) as currentSuccess,
              coalesce(sum(case when a.createDate < :split and a.statusCode = 'SUCCESS' then 1 else 0 end), 0) as previousSuccess,
              coalesce(sum(case when a.createDate >= :split and a.statusCode = 'FAIL' then 1 else 0 end), 0) as currentFailures,
              coalesce(sum(case when a.createDate < :split and a.statusCode = 'FAIL' then 1 else 0 end), 0) as previousFailures
            from ClubActivityLog a where a.clubId = :clubId and a.createDate >= :from and a.createDate < :to
            """)
    ActivityRow activity(Long clubId, LocalDateTime from, LocalDateTime split, LocalDateTime to);

    @Query(
            """
            select cast(a.createDate as LocalDate) as day, count(a) as count
            from ClubActivityLog a where a.clubId = :clubId and a.statusCode = 'SUCCESS'
              and a.createDate >= :from and a.createDate < :to
            group by cast(a.createDate as LocalDate)
            """)
    List<DayRow> activityDays(Long clubId, LocalDateTime from, LocalDateTime to);

    @Query(
            """
            select coalesce(sum(case when e.startAt >= :split then 1 else 0 end), 0) as current,
              coalesce(sum(case when e.startAt < :split then 1 else 0 end), 0) as previous
            from ClubScheduleEvent e where e.clubId = :clubId and e.eventStatus <> 'CANCELLED'
              and e.startAt >= :from and e.startAt < :to
            """)
    ComparisonRow schedule(Long clubId, LocalDateTime from, LocalDateTime split, LocalDateTime to);

    @Query(
            """
            select coalesce(p.attendanceStatus, 'UNMARKED') as status, count(p) as count
            from ClubEventParticipant p, ClubScheduleEvent e
            where e.clubId = :clubId and e.eventId = p.eventId and e.eventStatus <> 'CANCELLED'
              and e.startAt >= :from and e.startAt < :to and coalesce(e.endAt, e.startAt) < :to
              and p.participationStatus = 'GOING'
            group by coalesce(p.attendanceStatus, 'UNMARKED')
            """)
    List<AttendanceRow> attendance(Long clubId, LocalDateTime from, LocalDateTime to);

    @Query(
            """
            select coalesce(sum(case when t.statusCode = 'COMPLETED' and t.completedAt >= :split and t.completedAt < :to then 1 else 0 end), 0) as completed,
              coalesce(sum(case when t.statusCode = 'COMPLETED' and t.completedAt >= :from and t.completedAt < :split then 1 else 0 end), 0) as previousCompleted,
              coalesce(sum(case when t.statusCode = 'OPEN' then 1 else 0 end), 0) as open,
              coalesce(sum(case when t.statusCode = 'IN_PROGRESS' then 1 else 0 end), 0) as inProgress,
              coalesce(sum(case when t.statusCode in ('OPEN', 'IN_PROGRESS') and t.dueAt < :now then 1 else 0 end), 0) as overdue
            from TodoItem t where t.clubId = :clubId and (t.statusCode in ('OPEN', 'IN_PROGRESS')
              or (t.statusCode = 'COMPLETED' and t.completedAt >= :from and t.completedAt < :to))
            """)
    TaskRow tasks(
            Long clubId,
            LocalDateTime from,
            LocalDateTime split,
            LocalDateTime to,
            LocalDateTime now);

    @Query(
            """
            select p.currencyCode as currency,
              coalesce(sum(case when p.paymentStatusCode = 'PAID' and p.paidAt >= :split and p.paidAt < :to then p.amount else 0 end), 0) as collected,
              coalesce(sum(case when p.paymentStatusCode = 'PAID' and p.paidAt >= :from and p.paidAt < :split then p.amount else 0 end), 0) as previousCollected,
              coalesce(sum(case when p.paymentStatusCode = 'PENDING' then p.amount else 0 end), 0) as pendingAmount,
              coalesce(sum(case when p.paymentStatusCode = 'PENDING' and o.dueAt < :now then p.amount else 0 end), 0) as overdueAmount,
              coalesce(sum(case when p.paymentStatusCode = 'PENDING' then 1 else 0 end), 0) as pendingCount,
              coalesce(sum(case when p.paymentStatusCode = 'PENDING' and o.dueAt < :now then 1 else 0 end), 0) as overdueCount,
              coalesce(sum(case when p.paymentStatusCode = 'PAID' and p.paidAt is null then 1 else 0 end), 0) as undatedPaidCount
            from FinancePayment p, FinanceObligation o
            where p.clubId = :clubId and o.clubId = :clubId and o.financeObligationId = p.financeObligationId
              and o.statusCode in ('OPEN', 'CLOSED') and (p.paymentStatusCode = 'PENDING'
                or (p.paymentStatusCode = 'PAID' and (p.paidAt is null or (p.paidAt >= :from and p.paidAt < :to))))
            group by p.currencyCode order by p.currencyCode
            """)
    List<FinanceRow> finance(
            Long clubId,
            LocalDateTime from,
            LocalDateTime split,
            LocalDateTime to,
            LocalDateTime now);
}
