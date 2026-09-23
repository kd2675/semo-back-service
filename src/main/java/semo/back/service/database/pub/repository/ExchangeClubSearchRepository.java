package semo.back.service.database.pub.repository;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.Club;

public interface ExchangeClubSearchRepository extends JpaRepository<Club, Long> {
    @Query(
            "select c from Club c left join ClubPublicNumber n on n.clubId=c.clubId where c.clubId<>:host and c.active=true and"
                    + " c.visibilityStatus='PUBLIC' and exists(select f from ClubFeature f where"
                    + " f.clubId=c.clubId and f.featureKey='CLUB_EXCHANGE' and f.enabled=true) and not"
                    + " exists(select p from ExchangeParticipation p where p.exchangeId=:exchangeId and"
                    + " p.clubId=c.clubId) and (locate(lower(:query),lower(c.name))>0 or"
                    + " n.publicNumber=:clubNumber) order by case when n.publicNumber=:clubNumber then 0 else 1 end,"
                    + " c.name,c.clubId")
    Slice<Club> search(Long host, Long exchangeId, String query, String clubNumber, Pageable page);
}
