package semo.back.service.database.pub.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.ClubProfile;

public interface CourseMemberQuery extends JpaRepository<ClubProfile, Long> {
    @Query(
            "select p from ClubProfile p, ClubMember m where p.clubMemberId = m.clubMemberId and m.clubId = :clubId and m.membershipStatus = 'ACTIVE' and (:search = '' or lower(p.displayName) like :search escape '!') order by p.displayName, p.clubProfileId")
    Slice<ClubProfile> candidates(Long clubId, String search, Pageable page);

    @Query(
            "select count(p) from ClubProfile p, ClubMember m where p.clubMemberId = m.clubMemberId and m.clubId = :clubId and m.membershipStatus = 'ACTIVE' and p.clubProfileId = :profileId")
    long active(Long clubId, Long profileId);
}
