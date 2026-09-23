package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.DutyEvent;

public interface DutyEventRepository extends JpaRepository<DutyEvent, Long> {
    @Query(
            "select e from DutyEvent e where e.dutyShiftId = :shiftId and (:profileId is null or e.actionCode in ('CREATE','UPDATE','COMPLETE_SHIFT','CANCEL_SHIFT') or e.actorClubProfileId = :profileId or e.requesterClubProfileId = :profileId or e.candidateClubProfileId = :profileId) order by e.dutyEventId desc")
    Page<DutyEvent> findVisible(Long shiftId, Long profileId, Pageable pageable);

    long countByDutyShiftId(Long shiftId);

    @Query(
            "select p.clubProfileId from ClubProfile p join ClubMember m on m.clubMemberId = p.clubMemberId where m.clubId = :clubId and m.membershipStatus = 'ACTIVE' and p.clubProfileId > :afterId and (m.roleCode in ('OWNER','ADMIN') or exists (select permission.clubPositionPermissionId from ClubMemberPosition a join ClubPosition position on position.clubPositionId = a.clubPositionId join ClubPositionPermission permission on permission.clubPositionId = position.clubPositionId where a.clubMemberId = m.clubMemberId and position.clubId = :clubId and position.active = true and permission.permissionKey = 'DUTY_MANAGE')) order by p.clubProfileId")
    List<Long> findOperatorProfiles(Long clubId, Long afterId, Pageable pageable);
}
