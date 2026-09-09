package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.LockerOperation;

public interface LockerOperationRepository extends JpaRepository<LockerOperation, Long> {
    Optional<LockerOperation> findByClubIdAndOperationKey(Long clubId, String operationKey);
}
