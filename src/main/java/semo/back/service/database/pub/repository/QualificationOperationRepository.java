package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.QualificationOperation;

public interface QualificationOperationRepository
        extends JpaRepository<QualificationOperation, Long> {
    Optional<QualificationOperation> findByClubIdAndOperationKey(Long clubId, String operationKey);
}
