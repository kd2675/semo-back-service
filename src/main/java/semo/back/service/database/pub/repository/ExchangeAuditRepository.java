package semo.back.service.database.pub.repository;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ExchangeAudit;

public interface ExchangeAuditRepository extends JpaRepository<ExchangeAudit, Long> {
    @Query(
            "select a from ExchangeAudit a where a.exchangeId=:id and (:host=true or"
                    + " a.clubId=:clubId or a.participationId=:participationId or a.participationId is"
                    + " null) order by a.auditId desc")
    Slice<ExchangeAudit> history(
            Long id, Long clubId, Long participationId, boolean host, Pageable page);
}
