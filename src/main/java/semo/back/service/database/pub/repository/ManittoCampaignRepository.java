package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ManittoCampaign;

public interface ManittoCampaignRepository extends JpaRepository<ManittoCampaign, Long> {
    Optional<ManittoCampaign> findByManittoIdAndClubId(Long id, Long clubId);

    Optional<ManittoCampaign> findByClubIdAndRequestKey(Long clubId, String key);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from ManittoCampaign m where m.clubId=:clubId and m.manittoId=:id")
    Optional<ManittoCampaign> lock(Long clubId, Long id);

    @Query(
            "select m from ManittoCampaign m where m.clubId=:clubId and (:status='ALL' or m.statusCode=:status) and (:query='' or lower(m.title) like :query escape '!' or lower(m.description) like :query escape '!') order by m.manittoId desc")
    Slice<ManittoCampaign> search(Long clubId, String status, String query, Pageable page);

    @Query(
            "select count(m) from ManittoCampaign m where m.clubId=:clubId and ((:admin=true and m.statusCode in ('OPEN','CLOSED','ASSIGNED','ENDED')) or (:admin=false and m.statusCode in ('ASSIGNED','ENDED') and exists(select p from ManittoParticipant p where p.manittoId=m.manittoId and p.profileId=:profileId and p.active=true and p.confirmed=false)))")
    long countPending(Long clubId, Long profileId, boolean admin);
}
