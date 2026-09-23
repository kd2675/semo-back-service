package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.RaffleCampaign;

public interface RaffleCampaignRepository extends JpaRepository<RaffleCampaign, Long> {
    Optional<RaffleCampaign> findByRaffleIdAndClubIdAndDeletedFalse(Long raffleId, Long clubId);

    Optional<RaffleCampaign> findByClubIdAndRequestKey(Long clubId, String requestKey);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RaffleCampaign r where r.clubId=:clubId and r.raffleId=:id")
    Optional<RaffleCampaign> lock(Long clubId, Long id);

    @Query(
            "select r from RaffleCampaign r where r.clubId=:clubId and r.deleted=false and (:admin=true or r.statusCode<>'DRAFT') and (:status='ALL' or r.statusCode=:status) and (:query='' or lower(r.title) like :query escape '!') order by r.raffleId desc")
    Slice<RaffleCampaign> search(
            Long clubId, boolean admin, String status, String query, Pageable page);

    long countByClubIdAndDeletedFalseAndStatusCodeIn(Long clubId, Collection<String> statuses);

    @Query(
            "select count(r) from RaffleCampaign r where r.clubId=:clubId and r.deleted=false and ((r.statusCode='OPEN' and not exists(select e.entryId from RaffleEntry e where e.raffleId=r.raffleId and e.clubProfileId=:profileId and e.entered=true)) or exists(select s.selectionId from RaffleSelection s,RaffleEntry e where s.raffleId=r.raffleId and s.entryId=e.entryId and e.clubProfileId=:profileId and s.currentWinner=true and s.confirmedAt is null))")
    long pending(Long clubId, Long profileId);
}
