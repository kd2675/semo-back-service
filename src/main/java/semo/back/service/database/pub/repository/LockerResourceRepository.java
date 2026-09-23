package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.LockerResource;

public interface LockerResourceRepository extends JpaRepository<LockerResource, Long> {
    Optional<LockerResource> findByLockerResourceIdAndClubId(Long id, Long clubId);

    @Query(
            "select r from LockerResource r where r.clubId = :clubId and (:admin = true or r.active = true) and (:search = '' or lower(r.resourceLabel) like concat('%', :search, '%') or lower(r.location) like concat('%', :search, '%')) order by r.lockerResourceId")
    Page<LockerResource> findFeed(Long clubId, boolean admin, String search, Pageable pageable);

    @Query(
            "select count(r) from LockerResource r where r.clubId = :clubId and lower(r.resourceLabel) = lower(:label) and (:resourceId is null or r.lockerResourceId <> :resourceId)")
    long countLabelConflict(Long clubId, Long resourceId, String label);
}
