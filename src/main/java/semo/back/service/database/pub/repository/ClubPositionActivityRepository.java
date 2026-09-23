package semo.back.service.database.pub.repository;

import java.util.Collection;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ClubPositionActivity;

public interface ClubPositionActivityRepository extends JpaRepository<ClubPositionActivity, Long> {
    @Query(
            """
        select a from ClubPositionActivity a
        where a.clubId = :clubId and a.clubPositionId = :positionId and a.featureKey in :features
          and (:beforeId is null or a.clubPositionActivityId < :beforeId)
          and (:actorId is null or a.actorClubProfileId = :actorId)
          and (:query = '' or lower(a.detailText) like lower(concat('%', :query, '%')) or lower(a.actorName) like lower(concat('%', :query, '%')))
        order by a.clubPositionActivityId desc
        """)
    Slice<ClubPositionActivity> feed(
            Long clubId,
            Long positionId,
            Collection<String> features,
            Long beforeId,
            Long actorId,
            String query,
            Pageable pageable);
}
