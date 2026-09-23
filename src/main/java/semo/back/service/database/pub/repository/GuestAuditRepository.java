package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.GuestAudit;

public interface GuestAuditRepository extends JpaRepository<GuestAudit, Long> {
    Slice<GuestAudit> findByClubIdAndApplicationIdOrderByAuditIdDesc(
            Long clubId, Long applicationId, Pageable pageable);

    Slice<GuestAudit> findByClubIdAndSessionIdOrderByAuditIdDesc(
            Long clubId, Long sessionId, Pageable pageable);
}
