package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.VolunteerTimeOperation;

public interface VolunteerTimeOperationRepository
        extends JpaRepository<VolunteerTimeOperation, Long> {
    Optional<VolunteerTimeOperation> findByClubIdAndOperationKey(Long clubId, String operationKey);
}
