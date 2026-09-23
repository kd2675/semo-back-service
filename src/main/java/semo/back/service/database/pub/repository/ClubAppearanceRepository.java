package semo.back.service.database.pub.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ClubAppearance;

public interface ClubAppearanceRepository extends JpaRepository<ClubAppearance, Long> {
    // A current locking read also sees an insert committed by a preceding club-lock holder on
    // MySQL.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select appearance from ClubAppearance appearance where appearance.clubId = :clubId")
    Optional<ClubAppearance> findForUpdate(Long clubId);
}
