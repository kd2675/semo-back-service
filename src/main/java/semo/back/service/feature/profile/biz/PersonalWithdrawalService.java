package semo.back.service.feature.profile.biz;

import java.util.List;
import java.util.TreeSet;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.ClubJoinRequestRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.club.biz.ClubMembershipService;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, transactionManager = "pubTransactionManager")
public class PersonalWithdrawalService {
    private final ProfileUserRepository profiles;
    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final ClubJoinRequestRepository requests;
    private final ClubMembershipService memberships;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager entityManager;

    public record OwnedClub(Long clubId, String clubName) {}

    public record Summary(List<OwnedClub> ownedClubs, long membershipCount) {}

    public Summary summary(String userKey) {
        ProfileUser profile = requireProfile(userKey);
        List<ClubMember> joined = members.findByProfileId(profile.getProfileId());

        return new Summary(
                ownedClubs(joined),
                joined.stream()
                        .filter(member -> !"WITHDRAWN".equals(member.getMembershipStatus()))
                        .count());
    }

    /**
     * 서비스 탈퇴 시 소속을 종료하고 개인 설정을 정리한다.
     *
     * 처리 규칙: 관련 모임을 정렬된 순서로 잠근 뒤 계정을 잠그고 가입 상태 변화를 재검사하며 운영 중인 소유 모임이 있으면 탈퇴를 막는다.
     *
     * 주의: 공유 운영 기록의 외래 키는 유지하면서 계정 식별과 모임 프로필 표시 정보를 비식별화한다.
     */
    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager")
    public void withdraw(String userKey, boolean confirmed) {
        if (!confirmed) {
            throw new SemoException.ValidationException("세모동 탈퇴 안내를 확인해주세요.");
        }

        ProfileUser profile = requireProfile(userKey);
        Long id = profile.getProfileId();
        TreeSet<Long> clubIds = new TreeSet<>();

        members.findByProfileId(id).forEach(member -> clubIds.add(member.getClubId()));
        requests.findByProfileId(id).forEach(request -> clubIds.add(request.getClubId()));
        clubIds.forEach(clubId -> clubs.findForUpdate(clubId));
        profile =
                profiles.findForUpdateByUserKey(userKey)
                        .orElseThrow(
                                () -> new SemoException.UnauthorizedException("이미 탈퇴한 프로필입니다."));

        if (!profile.getProfileId().equals(id)) {
            throw new SemoException.ConflictException("프로필이 변경되었습니다. 다시 확인해주세요.");
        }

        List<ClubMember> joined = members.findByProfileId(id);

        if (joined.stream().anyMatch(member -> !clubIds.contains(member.getClubId()))
                || requests.findByProfileId(id).stream()
                        .anyMatch(request -> !clubIds.contains(request.getClubId()))) {
            throw new SemoException.ConflictException("모임 가입 상태가 바뀌었습니다. 다시 확인해주세요.");
        }
        if (!ownedClubs(joined).isEmpty()) {
            throw new SemoException.ConflictException("운영 중인 모임의 모임장을 넘기거나 혼자인 모임을 종료한 뒤 탈퇴해주세요.");
        }

        joined.forEach(memberships::endMembership);
        entityManager.flush();
        // Keep shared records and stable foreign keys, but remove the service identity and private
        // settings.
        entityManager
                .createQuery(
                        "update ClubProfile p set p.displayName = '탈퇴한 회원', p.tagline = null, p.introText = null, p.avatarFileName = null where p.clubMemberId in (select m.clubMemberId from ClubMember m where m.profileId = :id)")
                .setParameter("id", id)
                .executeUpdate();
        entityManager
                .createQuery(
                        "delete from ClubJoinRequestShowcase s where s.clubJoinRequestId in (select r.clubJoinRequestId from ClubJoinRequest r where r.profileId = :id)")
                .setParameter("id", id)
                .executeUpdate();
        entityManager
                .createQuery(
                        "update ClubJoinRequest r set r.requestMessage = null, r.requestStatus = case when r.requestStatus = 'PENDING' then 'CANCELED' else r.requestStatus end where r.profileId = :id")
                .setParameter("id", id)
                .executeUpdate();
        entityManager
                .createQuery("update ClubMember m set m.joinMessage = null where m.profileId = :id")
                .setParameter("id", id)
                .executeUpdate();
        entityManager
                .createQuery(
                        "delete from PersonalBadgeReceipt r where r.personalAchievementId in (select a.personalAchievementId from PersonalAchievement a where a.profileId = :id)")
                .setParameter("id", id)
                .executeUpdate();
        entityManager
                .createQuery(
                        "delete from ClubMorePreference p where p.clubProfileId in (select c.clubProfileId from ClubProfile c where c.clubMemberId in (select m.clubMemberId from ClubMember m where m.profileId = :id))")
                .setParameter("id", id)
                .executeUpdate();
        entityManager
                .createQuery(
                        "delete from ProfilePushReceipt r where r.subscriptionId in (select s.profilePushSubscriptionId from ProfilePushSubscription s where s.profileId = :id)")
                .setParameter("id", id)
                .executeUpdate();
        entityManager
                .createQuery("delete from ProfilePushSubscription s where s.profileId = :id")
                .setParameter("id", id)
                .executeUpdate();

        for (String entity :
                List.of(
                        "PersonalScrap",
                        "PersonalScrapFolder",
                        "PersonalProfileBadge",
                        "PersonalShowcase",
                        "MenuPreset",
                        "ClubNotification",
                        "ProfileNotificationPreference")) {
            entityManager
                    .createQuery("delete from " + entity + " e where e.profileId = :id")
                    .setParameter("id", id)
                    .executeUpdate();
        }

        profile.setUserKey("withdrawn:" + UUID.randomUUID());
        profile.setDisplayName("탈퇴한 회원");
        profile.setTagline(null);
        profile.setProfileColor(null);
    }

    private ProfileUser requireProfile(String userKey) {
        return profiles.findByUserKey(userKey)
                .orElseThrow(() -> new SemoException.UnauthorizedException("프로필을 다시 확인해주세요."));
    }

    private List<OwnedClub> ownedClubs(List<ClubMember> joined) {
        return joined.stream()
                .filter(
                        member ->
                                "OWNER".equals(member.getRoleCode())
                                        && !"WITHDRAWN".equals(member.getMembershipStatus()))
                .map(member -> clubs.findById(member.getClubId()).orElse(null))
                .filter(club -> club != null && club.isActive())
                .map(club -> new OwnedClub(club.getClubId(), club.getName()))
                .toList();
    }
}
