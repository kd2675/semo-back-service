package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.GuestSession;

public interface GuestSessionRepository extends JpaRepository<GuestSession, Long> {
    Optional<GuestSession> findBySessionIdAndClubId(Long id, Long clubId);

    Optional<GuestSession> findByClubIdAndRequestKey(Long clubId, String requestKey);

    @Query(
            "select s from GuestSession s where s.clubId=:clubId and (:admin=true or s.statusCode"
                    + " <> 'DRAFT') order by s.startsAt desc, s.sessionId desc")
    Slice<GuestSession> list(Long clubId, boolean admin, Pageable pageable);

    @Query(
            "select s from GuestSession s join Club c on c.clubId=s.clubId where c.active=true and"
                    + " c.visibilityStatus='PUBLIC' and s.publicRecruitment=true and"
                    + " s.statusCode='OPEN' and s.deadlineAt>:now and exists (select f from ClubFeature"
                    + " f where f.clubId=s.clubId and f.featureKey='GUEST_VISIT' and f.enabled=true)"
                    + " and (:clubId is null or s.clubId=:clubId) and (lower(s.title) like"
                    + " lower(concat('%',:query,'%')) or lower(c.name) like"
                    + " lower(concat('%',:query,'%')) or lower(c.regionLabel) like"
                    + " lower(concat('%',:query,'%')) or lower(s.locationSummary) like"
                    + " lower(concat('%',:query,'%'))) and s.startsAt>=:from and s.startsAt<:until"
                    + " order by s.startsAt,s.sessionId")
    Slice<GuestSession> discover(
            Long clubId,
            String query,
            java.time.LocalDateTime now,
            java.time.LocalDateTime from,
            java.time.LocalDateTime until,
            Pageable pageable);
}
