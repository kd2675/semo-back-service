package semo.back.service.database.pub.repository;

import java.util.*;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.MarketAudit;

public interface MarketAuditRepository extends JpaRepository<MarketAudit, Long> {
    @Query(
            "select a from MarketAudit a where a.itemId=:itemId and (:all=true or a.applicationId is null or a.applicationId=:applicationId) order by a.auditId desc")
    Slice<MarketAudit> history(Long itemId, boolean all, Long applicationId, Pageable page);
}
