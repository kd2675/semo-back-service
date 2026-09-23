package semo.back.service.feature.profile.biz;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.PersonalProfileBadge;
import semo.back.service.database.pub.repository.PersonalAchievementRepository;
import semo.back.service.database.pub.repository.PersonalProfileBadgeRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.profile.vo.ProfileBadgeContracts.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class PersonalProfileBadgeService {
    private final ProfileUserRepository profiles;
    private final PersonalAchievementRepository achievements;
    private final PersonalProfileBadgeRepository badges;

    public FeaturedBadges get(String userKey) {
        Long profileId = profileId(userKey);

        return new FeaturedBadges(forProfile(profileId));
    }

    public List<Badge> forProfile(Long profileId) {
        return read(List.of(profileId)).getOrDefault(profileId, List.of());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public FeaturedBadges update(String userKey, UpdateFeaturedBadges body) {
        var profile = profiles.findForUpdateByUserKey(userKey).orElseThrow(this::unauthorized);
        List<String> ids = body == null ? null : body.badgeIds();

        if (ids == null
                || ids.size() > 3
                || new HashSet<>(ids).size() != ids.size()
                || ids.stream().anyMatch(id -> id == null || !id.matches("[a-z0-9-]{1,60}"))) {
            throw invalidSelection();
        }

        // Clearing public decorations remains possible without consulting activity ledgers.
        if (!ids.isEmpty()) {
            var owned =
                    achievements
                            .findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(
                                    profile.getProfileId())
                            .stream()
                            .map(a -> a.getChallengeId())
                            .toList();

            if (!owned.containsAll(ids)) {
                throw invalidSelection();
            }
        }

        badges.deleteByProfileId(profile.getProfileId());

        var next = new ArrayList<PersonalProfileBadge>();

        for (int i = 0; i < ids.size(); i++) {
            next.add(new PersonalProfileBadge(profile.getProfileId(), i, ids.get(i)));
        }

        if (!next.isEmpty()) {
            badges.saveAll(next);
        }

        return get(userKey);
    }

    /**
     * 계정·모임 프로필·멤버 식별자를 공개 대표 뱃지에 연결한다.
     *
     * 처리 규칙: 대상 종류별 소유 계정을 해석한 뒤 명시적으로 게시된 장식만 반환한다.
     *
     * 주의: 프로필 본문·비공개 진열·활동 이력을 함께 노출하지 않는다.
     */
    public List<LookupResult> lookup(String userKey, Lookup body) {
        profileId(userKey);

        if (body == null
                || body.targets() == null
                || body.targets().isEmpty()
                || body.targets().size() > 100
                || body.targets().stream()
                        .anyMatch(
                                t ->
                                        t == null
                                                || t.type() == null
                                                || t.id() == null
                                                || t.id() <= 0)) {
            throw new SemoException.ValidationException("조회할 프로필을 100개 이내로 지정해주세요.");
        }

        List<Target> targets = body.targets().stream().distinct().toList();
        Map<Target, Long> owners = new HashMap<>();

        for (Target t : targets) {
            if (t.type() == TargetType.PROFILE) {
                owners.put(t, t.id());
            }
        }

        var clubProfiles =
                targets.stream()
                        .filter(t -> t.type() == TargetType.CLUB_PROFILE)
                        .map(Target::id)
                        .toList();
        var members =
                targets.stream()
                        .filter(t -> t.type() == TargetType.CLUB_MEMBER)
                        .map(Target::id)
                        .toList();

        if (!clubProfiles.isEmpty()) {
            badges.findClubProfileOwners(clubProfiles)
                    .forEach(
                            row ->
                                    owners.put(
                                            new Target(TargetType.CLUB_PROFILE, row.targetId()),
                                            row.profileId()));
        }

        if (!members.isEmpty()) {
            badges.findClubMemberOwners(members)
                    .forEach(
                            row ->
                                    owners.put(
                                            new Target(TargetType.CLUB_MEMBER, row.targetId()),
                                            row.profileId()));
        }

        var published = read(owners.values().stream().distinct().toList());

        return targets.stream()
                .map(
                        t ->
                                new LookupResult(
                                        t.type(),
                                        t.id(),
                                        published.getOrDefault(owners.get(t), List.of())))
                .toList();
    }

    private Map<Long, List<Badge>> read(List<Long> ids) {
        Map<Long, List<Badge>> result = new HashMap<>();

        if (ids.isEmpty()) {
            return result;
        }

        for (var row : badges.findPublicBadges(ids)) {
            var items = result.computeIfAbsent(row.profileId(), ignored -> new ArrayList<>());

            if (items.size() < 3) {
                items.add(new Badge(row.id(), row.title(), row.category(), row.tier()));
            }
        }

        return result;
    }

    private Long profileId(String userKey) {
        return profiles.findByUserKey(userKey).orElseThrow(this::unauthorized).getProfileId();
    }

    private SemoException.UnauthorizedException unauthorized() {
        return new SemoException.UnauthorizedException("프로필을 찾을 수 없습니다.");
    }

    private SemoException.ValidationException invalidSelection() {
        return new SemoException.ValidationException("보유한 뱃지를 중복 없이 최대 3개 선택해주세요.");
    }
}
