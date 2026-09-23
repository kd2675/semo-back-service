package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.WheelRecord;

public interface WheelRecordRepository extends JpaRepository<WheelRecord, Long> {
    Optional<WheelRecord> findByWheelIdAndClubId(Long wheelId, Long clubId);

    Optional<WheelRecord> findByClubIdAndRequestKey(Long clubId, String requestKey);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from WheelRecord w where w.clubId=:clubId and w.wheelId=:id")
    Optional<WheelRecord> lock(Long clubId, Long id);

    @Query(
            "select w from WheelRecord w where w.clubId=:clubId and (:status='ALL' or w.statusCode=:status) and (:query='' or lower(w.title) like :query escape '!') order by w.wheelId desc")
    Slice<WheelRecord> search(Long clubId, String status, String query, Pageable page);
}
