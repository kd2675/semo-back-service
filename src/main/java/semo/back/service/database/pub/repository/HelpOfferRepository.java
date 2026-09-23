package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.HelpOffer;

public interface HelpOfferRepository extends JpaRepository<HelpOffer, Long> {
    Optional<HelpOffer> findByOfferIdAndHelpRequestId(Long offerId, Long id);

    Optional<HelpOffer> findByHelpRequestIdAndAuthorProfileId(Long id, Long profileId);

    @Query(
            "select o from HelpOffer o where o.helpRequestId=:id and (:all=true or o.authorProfileId=:profileId) order by o.offerId desc")
    Slice<HelpOffer> visible(Long id, Long profileId, boolean all, Pageable page);

    @Query(
            "select o.helpRequestId as requestId,count(o) as total from HelpOffer o where o.helpRequestId in :ids and o.statusCode='APPLIED' group by o.helpRequestId")
    List<Count> counts(List<Long> ids);

    interface Count {
        Long getRequestId();

        long getTotal();
    }
}
