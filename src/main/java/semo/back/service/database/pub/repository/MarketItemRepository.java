package semo.back.service.database.pub.repository;

import java.util.*;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.MarketItem;

public interface MarketItemRepository extends JpaRepository<MarketItem, Long> {
    Optional<MarketItem> findByItemIdAndClubId(Long id, Long clubId);

    Optional<MarketItem> findByClubIdAndRequestKey(Long clubId, String requestKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from MarketItem i where i.itemId=:id and i.clubId=:clubId")
    Optional<MarketItem> lock(Long id, Long clubId);

    @Query(
            "select i from MarketItem i where i.clubId=:clubId and "
                    + "(:admin=true or (i.hidden=false and i.status<>'WITHDRAWN') or i.sellerProfileId=:actor or exists(select a from MarketApplication a where a.itemId=i.itemId and a.applicantProfileId=:actor)) and "
                    + "(:view='ALL' or (:view='SELLING' and i.sellerProfileId=:actor) or (:view='APPLIED' and exists(select a from MarketApplication a where a.itemId=i.itemId and a.applicantProfileId=:actor)) or (:view='HIDDEN' and :admin=true and i.hidden=true)) and "
                    + "(:status='ALL' or i.status=:status) and (:type='ALL' or i.tradeType=:type) and (:category='ALL' or i.category=:category) and "
                    + "(locate(lower(:query),lower(i.title))>0 or locate(lower(:query),lower(i.description))>0) order by i.itemId desc")
    Slice<MarketItem> list(
            Long clubId,
            Long actor,
            boolean admin,
            String view,
            String status,
            String type,
            String category,
            String query,
            Pageable page);
}
