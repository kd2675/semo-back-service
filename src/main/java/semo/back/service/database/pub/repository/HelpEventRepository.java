package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.HelpEvent;

public interface HelpEventRepository extends JpaRepository<HelpEvent, Long> {
    Optional<HelpEvent> findByHelpRequestIdAndRequestKey(Long id, String key);

    @Query(
            "select e from HelpEvent e where e.helpRequestId=:id and (:all=true or e.actorProfileId=:profileId or (:participant=true and e.eventType not in ('OFFERED','WITHDRAWN'))) order by e.eventId desc")
    Slice<HelpEvent> visible(
            Long id, Long profileId, boolean all, boolean participant, Pageable page);
}
