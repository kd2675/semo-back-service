package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.RaffleEvent;

public interface RaffleEventRepository extends JpaRepository<RaffleEvent, Long> {
    Optional<RaffleEvent> findByRaffleIdAndRequestKey(Long raffleId, String requestKey);

    Optional<RaffleEvent> findFirstByRaffleIdAndEventTypeOrderByEventIdDesc(
            Long raffleId, String eventType);
}
