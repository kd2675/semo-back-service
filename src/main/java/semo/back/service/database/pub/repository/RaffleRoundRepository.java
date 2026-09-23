package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.RaffleRound;

public interface RaffleRoundRepository extends JpaRepository<RaffleRound, Long> {
    int countByRaffleId(Long raffleId);

    Slice<RaffleRound> findByRaffleIdOrderByRoundNumberDesc(Long raffleId, Pageable page);
}
