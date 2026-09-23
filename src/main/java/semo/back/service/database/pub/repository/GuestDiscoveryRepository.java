package semo.back.service.database.pub.repository;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.Club;

public interface GuestDiscoveryRepository extends JpaRepository<Club, Long> {
    @Query(
            "select c from Club c where c.active=true and c.visibilityStatus='PUBLIC' and (:clubId is null or c.clubId=:clubId) and exists(select f from ClubFeature f where f.clubId=c.clubId and f.featureKey='GUEST_VISIT' and f.enabled=true) and (locate(lower(:query),lower(c.name))>0 or locate(lower(:query),lower(c.regionLabel))>0 or locate(lower(:query),lower(c.summary))>0) order by c.clubId desc")
    Slice<Club> discover(Long clubId, String query, Pageable pageable);
}
