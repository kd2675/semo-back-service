package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.CarpoolOperation;

public interface CarpoolOperationRepository extends JpaRepository<CarpoolOperation, Long> {
    Optional<CarpoolOperation> findByClubIdAndOperationKey(Long clubId, String operationKey);
}
