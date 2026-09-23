package semo.back.service.database.pub.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.CarpoolEvent;

public interface CarpoolEventRepository extends JpaRepository<CarpoolEvent, Long> {
    @Query(
            "select e from CarpoolEvent e where e.carpoolRideId = :rideId and (:profileId is null or e.actionCode in ('CREATE','UPDATE','CANCEL_RIDE','COMPLETE_RIDE') or e.actorClubProfileId = :profileId or e.subjectClubProfileId = :profileId) order by e.carpoolEventId desc")
    Page<CarpoolEvent> findVisible(Long rideId, Long profileId, Pageable pageable);

    long countByCarpoolRideId(Long rideId);
}
