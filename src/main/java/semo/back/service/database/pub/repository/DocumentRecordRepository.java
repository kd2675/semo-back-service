package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import semo.back.service.database.pub.entity.DocumentRecord;

public interface DocumentRecordRepository extends JpaRepository<DocumentRecord, Long> {
    @Query(
            "select d from DocumentRecord d where d.clubId = :clubId and (:operator = true or d.statusCode = 'PUBLISHED') order by d.documentId desc")
    Slice<DocumentRecord> findVisible(
            @Param("clubId") Long clubId, @Param("operator") boolean operator, Pageable pageable);

    Optional<DocumentRecord> findByDocumentIdAndClubId(Long documentId, Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DocumentRecord d where d.documentId = :documentId and d.clubId = :clubId")
    Optional<DocumentRecord> findForUpdate(
            @Param("documentId") Long documentId, @Param("clubId") Long clubId);

    long countByClubIdAndDraftPendingTrueAndStatusCodeNot(Long clubId, String statusCode);
}
