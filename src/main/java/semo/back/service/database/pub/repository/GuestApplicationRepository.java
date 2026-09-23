package semo.back.service.database.pub.repository;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.GuestApplication;

import java.time.LocalDateTime;
import java.util.*;

public interface GuestApplicationRepository extends JpaRepository<GuestApplication, Long> {
    List<GuestApplication> findByClubIdAndEventIdAndStatusCodeIn(
            Long clubId, Long eventId, Collection<String> statuses);

    Optional<GuestApplication> findByApplicationIdAndClubId(Long id, Long clubId);

    Optional<GuestApplication> findByClubIdAndRequestKey(Long clubId, String requestKey);

    Optional<GuestApplication> findBySessionIdAndProfileId(Long sessionId, Long profileId);

    @Query(
            "select a from GuestApplication a where a.profileId=:profileId or (a.profileId is null"
                    + " and a.submittedByProfileId=:profileId) order by a.applicationId desc")
    Slice<GuestApplication> findOwned(Long profileId, Pageable pageable);

    @Query(
            "select a from GuestApplication a where a.clubId=:clubId and a.profileId is null and"
                    + " a.submittedByProfileId=:submitter and a.displayName=:name and"
                    + " a.guestContact=:contact and a.startsAt=:startsAt")
    List<GuestApplication> findExternalDuplicates(
            Long clubId, Long submitter, String name, String contact, LocalDateTime startsAt);

    List<GuestApplication> findByClubIdAndProfileIdAndStartsAt(
            Long clubId, Long profileId, LocalDateTime startsAt);

    @Query(
            "select a from GuestApplication a where a.clubId=:clubId and (:admin=true or"
                    + " a.submittedByProfileId=:actor) and (:status='ALL' or a.statusCode=:status)"
                    + " order by a.submittedAt desc,a.applicationId desc")
    Slice<GuestApplication> list(
            Long clubId, Long actor, boolean admin, String status, Pageable pageable);

    @Query(
            "select count(a) from GuestApplication a left join GuestSession s on"
                    + " a.sessionId=s.sessionId where a.clubId=:clubId and a.statusCode=:status and"
                    + " coalesce(a.startsAt,s.startsAt)>:now")
    long pending(Long clubId, String status, LocalDateTime now);

    @Query(
            "select count(a) from GuestApplication a left join GuestSession s on"
                    + " a.sessionId=s.sessionId where a.clubId=:clubId and a.profileId=:profileId and"
                    + " a.statusCode in ('ATTENDED','APPROVED')")
    long reservedVisits(Long clubId, Long profileId);

    long countByClubIdAndSubmittedByProfileIdAndStatusCode(Long clubId, Long actor, String status);
}
