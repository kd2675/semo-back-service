package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.SponsorshipOperation;

public interface SponsorshipOperationRepository extends JpaRepository<SponsorshipOperation, Long> {
    Optional<SponsorshipOperation> findByClubIdAndOperationKey(Long clubId, String operationKey);
}
