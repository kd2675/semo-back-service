package semo.back.service.database.pub.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.ClubMemberPosition;

import java.util.List;

public interface ClubMemberPositionRepository extends JpaRepository<ClubMemberPosition, Long> {
    @org.springframework.data.jpa.repository.Query(
            """
        select count(a) > 0 from ClubMemberPosition a
        join ClubPosition p on p.clubPositionId = a.clubPositionId and p.active = true
        join ClubMember m on m.clubMemberId = a.clubMemberId and m.clubId = p.clubId and m.membershipStatus = 'ACTIVE'
        join ClubProfile cp on cp.clubMemberId = m.clubMemberId
        where a.clubPositionId = :positionId and p.clubId = :clubId and cp.clubProfileId = :profileId
        """)
    boolean holdsPosition(Long clubId, Long positionId, Long profileId);

    @org.springframework.data.jpa.repository.Query(
            """
        select distinct cp.clubProfileId from ClubMemberPosition a
        join ClubPosition p on p.clubPositionId = a.clubPositionId and p.active = true
        join ClubMember m on m.clubMemberId = a.clubMemberId and m.clubId = p.clubId and m.membershipStatus = 'ACTIVE'
        join ClubProfile cp on cp.clubMemberId = m.clubMemberId
        where a.clubPositionId = :positionId and p.clubId = :clubId
        """)
    List<Long> findActiveProfileIds(Long clubId, Long positionId);

    List<ClubMemberPosition> findByClubMemberId(Long clubMemberId);

    List<ClubMemberPosition> findByClubMemberIdIn(List<Long> clubMemberIds);

    List<ClubMemberPosition> findByClubPositionIdIn(List<Long> clubPositionIds);

    void deleteByClubMemberId(Long clubMemberId);

    void deleteByClubPositionId(Long clubPositionId);
}
