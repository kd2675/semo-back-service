package semo.back.service.database.pub.repository;

import java.util.*;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.MarketApplication;

public interface MarketApplicationRepository extends JpaRepository<MarketApplication, Long> {
    Optional<MarketApplication> findByApplicationIdAndItemId(Long id, Long itemId);

    Optional<MarketApplication> findByItemIdAndApplicantProfileId(Long itemId, Long actor);

    List<MarketApplication> findByItemIdAndStatusIn(Long itemId, Collection<String> statuses);

    Slice<MarketApplication> findByItemIdOrderByApplicationIdDesc(Long itemId, Pageable page);

    long countByItemId(Long itemId);

    @Query(
            "select count(a) from MarketApplication a, MarketItem i where a.itemId=i.itemId and i.clubId=:clubId and ((i.sellerProfileId=:actor and a.status='PENDING') or (a.applicantProfileId=:actor and a.status in ('NEEDS_CONFIRMATION','RESERVED','AWAITING_RECEIPT')))")
    long attention(Long clubId, Long actor);
}
