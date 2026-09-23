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

import semo.back.service.database.pub.entity.DocumentVersion;

public interface DocumentVersionRepository extends JpaRepository<DocumentVersion, Long> {
    Optional<DocumentVersion> findByDocumentIdAndClubIdAndVersionNumber(
            Long documentId, Long clubId, int versionNumber);

    Slice<DocumentVersion> findByDocumentIdAndClubIdOrderByVersionNumberDesc(
            Long documentId, Long clubId, Pageable pageable);
}
