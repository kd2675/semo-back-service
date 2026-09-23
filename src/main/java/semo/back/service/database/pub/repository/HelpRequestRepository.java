package semo.back.service.database.pub.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.HelpRequest;

public interface HelpRequestRepository extends JpaRepository<HelpRequest, Long> {
    Optional<HelpRequest> findByHelpRequestIdAndClubId(Long id, Long clubId);

    Optional<HelpRequest> findByClubIdAndAuthorProfileIdAndRequestKey(
            Long clubId, Long authorId, String key);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from HelpRequest h where h.clubId=:clubId and h.helpRequestId=:id")
    Optional<HelpRequest> lock(Long clubId, Long id);

    @Query(
            """
        select h from HelpRequest h where h.clubId=:clubId
        and (:status='ALL' or h.statusCode=:status)
        and (:scope='ALL' or (:scope='MINE' and h.authorProfileId=:profileId)
             or (:scope='OFFERED' and exists(select o from HelpOffer o where o.helpRequestId=h.helpRequestId and o.authorProfileId=:profileId)))
        and (:query='' or lower(h.title) like :query escape '!' or lower(h.body) like :query escape '!')
        order by h.helpRequestId desc
        """)
    Slice<HelpRequest> search(
            Long clubId, Long profileId, String status, String scope, String query, Pageable page);

    @Query(
            """
        select count(h) from HelpRequest h where h.clubId=:clubId
        and h.statusCode not in ('COMPLETED','CANCELLED')
        and (:admin=true or h.authorProfileId=:profileId or exists(select o from HelpOffer o
             where o.helpRequestId=h.helpRequestId and o.authorProfileId=:profileId and (o.statusCode='SELECTED' or (o.statusCode='APPLIED' and h.statusCode='OPEN'))))
        """)
    long countPending(Long clubId, Long profileId, boolean admin);
}
