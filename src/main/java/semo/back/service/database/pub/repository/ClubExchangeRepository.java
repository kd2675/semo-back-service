package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ClubExchange;

public interface ClubExchangeRepository extends JpaRepository<ClubExchange, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ClubExchange e where e.exchangeId=:id")
    Optional<ClubExchange> lock(Long id);

    Optional<ClubExchange> findByClubIdAndRequestKey(Long clubId, String key);

    @Query(
            "select e from ClubExchange e where exists(select c from Club c where c.clubId=e.clubId"
                    + " and c.active=true) and exists(select f from ClubFeature f where"
                    + " f.clubId=e.clubId and f.featureKey='CLUB_EXCHANGE' and f.enabled=true) and"
                    + " ((:view='DISCOVER' and e.clubId<>:clubId and e.statusCode='OPEN' and"
                    + " e.startsAt>:now) or (:view='HOSTED' and e.clubId=:clubId) or (:view='LINKED'"
                    + " and exists(select p from ExchangeParticipation p where"
                    + " p.exchangeId=e.exchangeId and p.clubId=:clubId and (:admin=true or"
                    + " p.statusCode='CONFIRMED')))) and (locate(lower(:query),lower(e.title))>0 or"
                    + " locate(lower(:query),lower(e.location))>0) order by e.startsAt,e.exchangeId")
    Slice<ClubExchange> list(
            Long clubId,
            String view,
            boolean admin,
            String query,
            LocalDateTime now,
            Pageable page);
}
