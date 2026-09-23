package semo.back.service.database.pub.repository;

import java.util.*;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.MarketReport;

public interface MarketReportRepository extends JpaRepository<MarketReport, Long> {
    @Query("select r.itemId from MarketReport r where r.reportId=:id and r.clubId=:clubId")
    Optional<Long> itemIdForReview(Long id, Long clubId);

    Optional<MarketReport> findByReportIdAndClubId(Long id, Long clubId);

    Optional<MarketReport> findByClubIdAndReporterProfileIdAndRequestKey(
            Long clubId, Long actor, String key);

    boolean existsByItemIdAndReporterProfileIdAndStatus(Long itemId, Long actor, String status);

    Slice<MarketReport> findByClubIdAndStatusOrderByReportIdAsc(
            Long clubId, String status, Pageable page);

    Slice<MarketReport> findByClubIdAndReporterProfileIdOrderByReportIdDesc(
            Long clubId, Long actor, Pageable page);

    long countByClubIdAndStatus(Long clubId, String status);
}
