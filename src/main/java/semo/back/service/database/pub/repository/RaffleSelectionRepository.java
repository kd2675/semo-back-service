package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.RaffleSelection;

public interface RaffleSelectionRepository extends JpaRepository<RaffleSelection, Long> {
    List<RaffleSelection> findByRaffleIdAndCurrentWinnerTrueOrderBySlotNumber(Long raffleId);

    List<RaffleSelection> findByRoundIdInOrderBySlotNumber(Collection<Long> roundIds);

    Optional<RaffleSelection> findBySelectionIdAndRaffleId(Long selectionId, Long raffleId);
}
