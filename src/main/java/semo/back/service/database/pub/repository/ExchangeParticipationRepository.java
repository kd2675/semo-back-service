package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ExchangeParticipation;

public interface ExchangeParticipationRepository
        extends JpaRepository<ExchangeParticipation, Long> {
    Optional<ExchangeParticipation> findByExchangeIdAndClubId(Long id, Long clubId);

    Optional<ExchangeParticipation> findByParticipationIdAndExchangeId(
            Long participationId, Long id);

    Slice<ExchangeParticipation> findByExchangeIdOrderByParticipationIdDesc(Long id, Pageable page);

    boolean existsByExchangeIdAndStatusCodeIn(Long id, Collection<String> status);

    List<ExchangeParticipation> findByExchangeIdAndStatusCodeIn(Long id, Collection<String> status);

    org.springframework.data.domain.Slice<ExchangeParticipation>
            findByExchangeIdAndStatusCodeOrderByParticipationIdAsc(
                    Long exchangeId,
                    String statusCode,
                    org.springframework.data.domain.Pageable page);

    long countByExchangeIdAndStatusCode(Long id, String status);

    @Query(
            "select count(p) from ExchangeParticipation p join ClubExchange e on"
                    + " e.exchangeId=p.exchangeId where p.statusCode='PENDING' and e.statusCode='OPEN'"
                    + " and exists(select c from Club c where c.clubId=e.clubId and c.active=true) and"
                    + " exists(select f from ClubFeature f where f.clubId=e.clubId and"
                    + " f.featureKey='CLUB_EXCHANGE' and f.enabled=true) and exists(select c from Club"
                    + " c where c.clubId=p.clubId and c.active=true) and exists(select f from"
                    + " ClubFeature f where f.clubId=p.clubId and f.featureKey='CLUB_EXCHANGE' and"
                    + " f.enabled=true) and e.startsAt>:now and ((p.direction='APPLICATION' and"
                    + " e.clubId=:clubId) or (p.direction='INVITATION' and p.clubId=:clubId))")
    long pending(Long clubId, LocalDateTime now);
}
