package semo.back.service.feature.profile.biz;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubJoinRequest;
import semo.back.service.database.pub.entity.ClubJoinRequestShowcase;
import semo.back.service.database.pub.entity.PersonalShowcase;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.ClubJoinRequestRepository;
import semo.back.service.database.pub.repository.ClubJoinRequestShowcaseRepository;
import semo.back.service.database.pub.repository.PersonalShowcaseRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.Challenge;
import semo.back.service.feature.profile.vo.ShowcaseContracts.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", isolation = Isolation.READ_COMMITTED)
public class PersonalShowcaseService {
    private final ProfileUserRepository profiles;
    private final PersonalShowcaseRepository settings;
    private final ClubJoinRequestRepository requests;
    private final ClubJoinRequestShowcaseRepository shares;
    private final PersonalAchievementService achievements;
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final PersonalProfileBadgeService profileBadges;

    public ShowcaseSettings getSettings(String userKey) {
        var profile = profile(userKey);
        var row = settings.findById(profile.getProfileId()).orElse(null);

        if (row == null) {
            return new ShowcaseSettings(List.of(), null);
        }

        var challenges = achievements.ownedChallenges(profile.getProfileId());

        return new ShowcaseSettings(
                earnedIds(split(row.getFeaturedChallengeIds()), challenges),
                validGoal(row.getGoalChallengeId(), challenges));
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public ShowcaseSettings updateSettings(String userKey, UpdateShowcase body) {
        var profile =
                profiles.findForUpdateByUserKey(userKey)
                        .orElseThrow(
                                () -> new SemoException.UnauthorizedException("프로필을 찾을 수 없습니다."));
        var challenges = achievements.ownedChallenges(profile.getProfileId());

        validateIds(body.featuredIds(), challenges);
        if (body.goalId() != null
                && !knownGoal(body.goalId())
                && challenges.stream().noneMatch(c -> c.id().equals(body.goalId()))) {
            throw new SemoException.ValidationException("선택한 도전과제를 찾을 수 없습니다.");
        }

        String goal = validGoal(body.goalId(), challenges);
        var row =
                settings.findById(profile.getProfileId())
                        .orElseGet(
                                () ->
                                        PersonalShowcase.builder()
                                                .profileId(profile.getProfileId())
                                                .build());

        row.update(String.join(",", body.featuredIds()), goal);
        settings.save(row);

        return new ShowcaseSettings(List.copyOf(body.featuredIds()), goal);
    }

    /**
     * 가입 신청 제출에 이번에 선택한 트로피·활동 공개 동의를 연결한다.
     *
     * 처리 규칙: 선택이 없으면 빈 트로피와 비공개 동의로 저장하여 재신청이 이전 동의를 자동 상속하지 않게 한다.
     *
     * 주의: 가입 신청 저장 트랜잭션 안에서 호출한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public void attachToSubmission(ClubJoinRequest request, ShareSelection selection) {
        saveSelection(
                request, selection == null ? new ShareSelection(List.of(), false) : selection);
    }

    public MyApplicationShowcase getMyApplication(Long clubId, String userKey) {
        var profile = profile(userKey);
        var request = ownPending(clubId, profile.getProfileId());
        var row = shares.findById(request.getClubJoinRequestId()).orElse(null);
        var view = build(profile, row);

        return new MyApplicationShowcase(
                new ShareSelection(
                        view.trophies().stream().map(SharedTrophy::id).toList(),
                        view.summary() != null),
                view);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public MyApplicationShowcase updateMyApplication(
            Long clubId, String userKey, ShareSelection selection) {
        // Same order as join review and trophy capture: account, then request.
        var profile =
                profiles.findForUpdateByUserKey(userKey)
                        .orElseThrow(
                                () -> new SemoException.UnauthorizedException("프로필을 찾을 수 없습니다."));
        // Acquire the lock on the first read: a prior unlocked entity can retain stale PENDING
        // state in JPA.
        var request =
                requests.findOwnForUpdate(clubId, profile.getProfileId())
                        .orElseThrow(this::missingRequest);

        requirePending(request);

        saveSelection(request, selection);

        return getMyApplication(clubId, userKey);
    }

    public ApplicantShowcase getApplicant(Long clubId, Long requestId, String userKey) {
        accessResolver.requireAdmin(clubId, userKey);
        features.requireFeatureEnabled(clubId, "JOIN_REQUEST", "가입 신청");

        var request =
                requests.findByClubJoinRequestIdAndClubId(requestId, clubId)
                        .orElseThrow(this::missingRequest);

        requirePending(request);

        var profile = profiles.findById(request.getProfileId()).orElseThrow(this::missingRequest);

        return build(profile, shares.findById(requestId).orElse(null));
    }

    private void saveSelection(ClubJoinRequest request, ShareSelection selection) {
        // Empty selection must stay available even if a source ledger cannot be read: revocation
        // always works.
        if (selection == null || selection.trophyIds() == null) {
            throw new SemoException.ValidationException("공개할 트로피를 확인해주세요.");
        }

        if (!selection.trophyIds().isEmpty()) {
            validateIds(
                    selection.trophyIds(), achievements.ownedChallenges(request.getProfileId()));
        }

        var row = shares.findById(request.getClubJoinRequestId()).orElse(null);

        if (row == null && selection.trophyIds().isEmpty() && !selection.shareActivitySummary()) {
            return;
        }

        if (row == null) {
            row =
                    ClubJoinRequestShowcase.builder()
                            .clubJoinRequestId(request.getClubJoinRequestId())
                            .build();
        }

        row.update(String.join(",", selection.trophyIds()), selection.shareActivitySummary());
        shares.saveAndFlush(row);
    }

    private ApplicantShowcase build(ProfileUser profile, ClubJoinRequestShowcase row) {
        if (row == null
                || (split(row.getSharedChallengeIds()).isEmpty()
                        && !row.isShareActivitySummary())) {
            return new ApplicantShowcase(
                    profile.getDisplayName(),
                    profile.getTagline(),
                    false,
                    List.of(),
                    null,
                    null,
                    profileBadges.forProfile(profile.getProfileId()));
        }

        var ids = split(row.getSharedChallengeIds());
        var owned =
                ids.isEmpty()
                        ? List.<Challenge>of()
                        : achievements.ownedChallenges(profile.getProfileId());
        var trophies =
                ids.stream()
                        .map(
                                id ->
                                        owned.stream()
                                                .filter(c -> c.id().equals(id))
                                                .findFirst()
                                                .orElse(null))
                        .filter(Objects::nonNull)
                        .map(
                                c ->
                                        new SharedTrophy(
                                                c.id(),
                                                c.title(),
                                                c.description(),
                                                c.rewardType(),
                                                c.category(),
                                                c.target(),
                                                c.unit(),
                                                c.tier(),
                                                c.evidenceLabel(),
                                                c.earnedAt()))
                        .toList();
        var summary =
                row.isShareActivitySummary()
                        ? achievements.activitySummary(profile.getProfileId())
                        : null;

        return new ApplicantShowcase(
                profile.getDisplayName(),
                profile.getTagline(),
                true,
                trophies,
                summary,
                row.getUpdateDate(),
                profileBadges.forProfile(profile.getProfileId()));
    }

    private ProfileUser profile(String userKey) {
        return profiles.findByUserKey(userKey)
                .orElseThrow(() -> new SemoException.UnauthorizedException("프로필을 찾을 수 없습니다."));
    }

    private ClubJoinRequest ownPending(Long clubId, Long profileId) {
        var request =
                requests.findByClubIdAndProfileId(clubId, profileId)
                        .orElseThrow(this::missingRequest);

        requirePending(request);

        return request;
    }

    private void requirePending(ClubJoinRequest request) {
        if (!"PENDING".equals(request.getRequestStatus())) {
            throw missingRequest();
        }
    }

    private SemoException.ResourceNotFoundException missingRequest() {
        return new SemoException.ResourceNotFoundException("대기 중인 가입 신청", "status", "PENDING");
    }

    private void validateIds(List<String> ids, List<Challenge> challenges) {
        if (ids == null
                || ids.size() > 3
                || new HashSet<>(ids).size() != ids.size()
                || ids.stream().anyMatch(id -> id == null || !id.matches("[a-z0-9-]{1,60}"))
                || earnedIds(ids, challenges).size() != ids.size()) {
            throw new SemoException.ValidationException("보유한 트로피를 중복 없이 최대 3개 선택해주세요.");
        }
    }

    private List<String> earnedIds(List<String> ids, List<Challenge> challenges) {
        return ids.stream()
                .filter(id -> challenges.stream().anyMatch(c -> c.id().equals(id) && c.achieved()))
                .toList();
    }

    private String validGoal(String id, List<Challenge> challenges) {
        return knownGoal(id) && challenges.stream().noneMatch(c -> c.id().equals(id)) ? id : null;
    }

    private boolean knownGoal(String id) {
        return PersonalAchievementCatalog.DEFINITIONS.stream()
                .anyMatch(definition -> definition.id().equals(id));
    }

    private List<String> split(String value) {
        return value == null || value.isBlank() ? List.of() : Arrays.asList(value.split(","));
    }
}
