package semo.back.service.database.pub.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import semo.back.service.database.pub.entity.PersonalProfileBadge;

public interface PersonalProfileBadgeRepository extends Repository<PersonalProfileBadge, Long> {
    <S extends PersonalProfileBadge> List<S> saveAll(Iterable<S> badges);

    @Modifying(flushAutomatically = true)
    @Query("delete from PersonalProfileBadge b where b.profileId = :profileId")
    void deleteByProfileId(Long profileId);

    @Query(
            """
            select new semo.back.service.database.pub.repository.ProfileBadgeRow(
                b.profileId, b.displayOrder, a.challengeId, a.title, a.category, a.tier)
            from PersonalProfileBadge b, PersonalAchievement a
            where b.profileId in :profileIds and a.profileId = b.profileId and a.challengeId = b.challengeId
            order by b.profileId, b.displayOrder
            """)
    List<ProfileBadgeRow> findPublicBadges(Collection<Long> profileIds);

    @Query(
            """
            select new semo.back.service.database.pub.repository.ProfileBadgeOwnerRow(p.clubProfileId, m.profileId)
            from ClubProfile p, ClubMember m
            where p.clubProfileId in :ids and p.clubMemberId = m.clubMemberId
            """)
    List<ProfileBadgeOwnerRow> findClubProfileOwners(Collection<Long> ids);

    @Query(
            """
            select new semo.back.service.database.pub.repository.ProfileBadgeOwnerRow(m.clubMemberId, m.profileId)
            from ClubMember m where m.clubMemberId in :ids
            """)
    List<ProfileBadgeOwnerRow> findClubMemberOwners(Collection<Long> ids);
}
