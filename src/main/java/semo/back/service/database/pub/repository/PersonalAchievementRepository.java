package semo.back.service.database.pub.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import semo.back.service.database.pub.entity.PersonalAchievement;

/** No application update/delete operation: ownership only grows. */
public interface PersonalAchievementRepository extends Repository<PersonalAchievement, Long> {
    List<PersonalAchievement> findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(
            Long profileId);

    List<PersonalAchievement> findByProfileIdIn(Collection<Long> profileIds);

    <S extends PersonalAchievement> List<S> saveAll(Iterable<S> awards);

    @Query(
            """
            select a from PersonalAchievement a where a.profileId = :profileId
              and not exists (select r.personalAchievementId from PersonalBadgeReceipt r
                              where r.personalAchievementId = a.personalAchievementId)
            order by a.earnedAt desc, a.personalAchievementId desc
            """)
    Page<PersonalAchievement> findUnseenByProfileId(Long profileId, Pageable pageable);
}
