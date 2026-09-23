package semo.back.service.database.pub.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import semo.back.service.database.pub.entity.ProfileUser;

public interface ProfileUserRepository extends JpaRepository<ProfileUser, Long> {
    @Query(
            "select p from ProfileUser p where p.userKey not like 'withdrawn:%' and locate(lower(:query),lower(p.displayName)) > 0 and not exists (select m from ClubMember m where m.clubId=:clubId and m.profileId=p.profileId) order by p.displayName,p.profileId")
    org.springframework.data.domain.Slice<ProfileUser> findGuestCandidates(
            Long clubId, String query, org.springframework.data.domain.Pageable pageable);

    Optional<ProfileUser> findByUserKey(String userKey);

    /** Serializes account-owned preset writes, including duplicate names and the preset limit. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ProfileUser p where p.userKey = :userKey")
    Optional<ProfileUser> findForUpdateByUserKey(@Param("userKey") String userKey);

    /** A stable account lock order serializes cross-club award thresholds and first inserts. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ProfileUser p where p.profileId in :profileIds order by p.profileId")
    List<ProfileUser> lockAchievementOwners(Collection<Long> profileIds);

    @Query(
            "select distinct m.profileId from ClubMember m where m.clubId = :clubId order by m.profileId")
    List<Long> findAchievementOwnersByClubId(Long clubId);

    @Query(
            "select m.profileId from ClubProfile p join ClubMember m on m.clubMemberId = p.clubMemberId where p.clubProfileId = :clubProfileId and m.clubId = :clubId")
    Optional<Long> findAchievementOwnerByClubProfile(Long clubId, Long clubProfileId);

    @Query(
            "select r.profileId from ClubJoinRequest r where r.clubJoinRequestId = :requestId and r.clubId = :clubId")
    Optional<Long> findAchievementOwnerByJoinRequest(Long clubId, Long requestId);

    @Query(
            "select m.profileId from ClubMember m where m.clubMemberId = :memberId and m.clubId = :clubId")
    Optional<Long> findAchievementOwnerByMembership(Long clubId, Long memberId);

    @Query(
            "select p.profileId from ProfileUser p where p.profileId > :after and p.userKey not like 'withdrawn:%' order by p.profileId")
    List<Long> findAchievementOwnerBatch(
            Long after, org.springframework.data.domain.Pageable pageable);
}
