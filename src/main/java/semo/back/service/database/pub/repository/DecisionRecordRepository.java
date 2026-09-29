package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.DecisionRecord;

public interface DecisionRecordRepository extends JpaRepository<DecisionRecord, Long> {
    Optional<DecisionRecord> findByDecisionRecordIdAndClubIdAndDeletedFalse(
            Long decisionRecordId, Long clubId);

    long countByClubIdAndDeletedFalseAndStatusCode(Long clubId, String statusCode);

    @Query(
            """
select d from DecisionRecord d
where d.clubId = :clubId and d.deleted = false
  and (:memberOnly = false or (d.visibilityScope = 'MEMBERS' and d.statusCode in ('CONFIRMED', 'SUPERSEDED')))
  and (:kind = 'ALL' or d.recordType = :kind)
  and d.statusCode in :statuses
  and (:query = '' or lower(d.title) like :query escape '!' or lower(d.decisionContent) like :query escape '!')
order by d.confirmedAt desc, d.decisionRecordId desc
""")
    Page<DecisionRecord> findFeed(
            Long clubId,
            boolean memberOnly,
            String kind,
            Collection<String> statuses,
            String query,
            Pageable pageable);

    @Query(
            "select d.decisionRecordId as id, d.title as title from DecisionRecord d where d.clubId"
                    + " = :clubId and d.deleted = false and d.statusCode = 'CONFIRMED' order by"
                    + " d.decisionRecordId desc")
    List<DecisionOption> findReplacementOptions(Long clubId);

    interface DecisionOption {
        Long getId();

        String getTitle();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            """
            select decision
            from DecisionRecord decision
            where decision.decisionRecordId = :decisionRecordId
              and decision.clubId = :clubId
              and decision.deleted = false
            """)
    Optional<DecisionRecord> findForUpdate(Long decisionRecordId, Long clubId);

    @Query(
            """
            select count(decision)
            from DecisionRecord decision
            where decision.clubId = :clubId
              and decision.deleted = false
              and decision.statusCode = 'CONFIRMED'
              and decision.reviewDate is not null
              and decision.reviewDate <= :today
            """)
    long countReviewDue(Long clubId, LocalDate today);

    @Query(
            """
            select decision
            from DecisionRecord decision
            where decision.clubId = :clubId
              and decision.deleted = false
              and decision.statusCode in ('CONFIRMED', 'SUPERSEDED')
            order by decision.confirmedAt desc, decision.decisionRecordId desc
            """)
    List<DecisionRecord> findRecentConfirmed(Long clubId, Pageable pageable);

    @Query(
            """
            select decision
            from DecisionRecord decision
            where decision.clubId = :clubId
              and decision.deleted = false
              and decision.visibilityScope = 'MEMBERS'
              and decision.statusCode in ('CONFIRMED', 'SUPERSEDED')
            order by decision.confirmedAt desc, decision.decisionRecordId desc
            """)
    List<DecisionRecord> findTodoLinkOptions(Long clubId, Pageable pageable);
}
