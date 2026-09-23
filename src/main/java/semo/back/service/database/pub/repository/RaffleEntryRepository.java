package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.RaffleEntry;

public interface RaffleEntryRepository extends JpaRepository<RaffleEntry, Long> {
    Optional<RaffleEntry> findByRaffleIdAndClubProfileId(Long raffleId, Long clubProfileId);

    long countByRaffleIdAndEnteredTrue(Long raffleId);

    Slice<RaffleEntry> findByRaffleIdOrderByEntryIdDesc(Long raffleId, Pageable page);

    @Query(
            "select e from RaffleEntry e,ClubProfile p,ClubMember m where e.raffleId=:id and e.entered=true and e.clubProfileId=p.clubProfileId and p.clubMemberId=m.clubMemberId and m.clubId=:clubId and m.membershipStatus='ACTIVE' and not exists(select s.selectionId from RaffleSelection s where s.raffleId=:id and s.entryId=e.entryId) order by e.entryId")
    List<RaffleEntry> eligible(Long clubId, Long id);

    @Query(
            "select count(e) from RaffleEntry e,ClubProfile p,ClubMember m where e.raffleId=:id and e.entered=true and e.clubProfileId=p.clubProfileId and p.clubMemberId=m.clubMemberId and m.clubId=:clubId and m.membershipStatus='ACTIVE' and not exists(select s.selectionId from RaffleSelection s where s.raffleId=:id and s.entryId=e.entryId)")
    long eligibleCount(Long clubId, Long id);
}
