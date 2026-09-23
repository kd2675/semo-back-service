package semo.back.service.feature.profile.biz;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.profile.vo.ProfileSummaryResponse;
import semo.back.service.feature.profile.vo.ActivityRegion;
import semo.back.service.feature.club.biz.catalog.ClubRegionCatalog;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.UpdateProfile;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfileUserService {
    private static final String DEFAULT_TAGLINE = "새로운 모임을 시작할 준비가 된 멤버";
    private static final String[] DEFAULT_COLORS = {
        "#135BEC", "#0F9D58", "#E57C23", "#D64550", "#6C5CE7", "#00897B"
    };

    private final ProfileUserRepository profileUserRepository;
    private final ClubRegionCatalog regions;

    public ProfileSummaryResponse getProfileSummary(String userKey) {
        ProfileUser profile =
                profileUserRepository
                        .findByUserKey(userKey)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "ProfileUser", "userKey", userKey));

        return toSummary(profile);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    public ProfileSummaryResponse initializeProfile(String userKey, String userName) {
        ProfileUser profile = getOrCreateProfile(userKey, userName);

        return toSummary(profile);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    public Long resolveProfileId(String userKey, String userName) {
        return getOrCreateProfile(userKey, userName).getProfileId();
    }

    public Long getProfileIdByUserKey(String userKey) {
        return profileUserRepository
                .findByUserKey(userKey)
                .map(ProfileUser::getProfileId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "ProfileUser", "userKey", userKey));
    }

    @Transactional(transactionManager = "pubTransactionManager")
    public ProfileSummaryResponse updateProfile(String userKey, UpdateProfile body) {
        if (body == null
                || !StringUtils.hasText(body.displayName())
                || body.displayName().length() > 100
                || (body.tagline() != null && body.tagline().length() > 255)) {
            throw new SemoException.ValidationException("이름은 1~100자, 한 줄 소개는 255자까지 입력해주세요.");
        }

        ProfileUser profile =
                profileUserRepository
                        .findForUpdateByUserKey(userKey)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "ProfileUser", "userKey", userKey));

        profile.setDisplayName(body.displayName().trim());
        profile.setTagline(StringUtils.hasText(body.tagline()) ? body.tagline().trim() : null);

        return toSummary(profile);
    }

    /**
     * 계정 기본 프로필의 활동 지역을 변경하거나 해제한다.
     *
     * 처리 규칙: 지역 범위와 행정 코드 조합을 검증한 뒤 계정 행을 잠그고 지역 필드만 갱신한다.
     *
     * 주의: 오프라인 지역이 아닌 범위에는 지역 코드를 함께 저장할 수 없다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    public ProfileSummaryResponse updateActivityRegion(String userKey, ActivityRegion body) {
        if (body == null) {
            throw new SemoException.ValidationException("활동지역을 선택해주세요.");
        }

        boolean hasScope = StringUtils.hasText(body.regionScope());
        boolean hasCodes =
                StringUtils.hasText(body.regionDepth1Code())
                        || StringUtils.hasText(body.regionDepth2Code());

        if ((!hasScope || !"OFFLINE".equalsIgnoreCase(body.regionScope().trim())) && hasCodes) {
            throw new SemoException.ValidationException("지역 코드는 지역 활동을 선택한 경우에만 지정할 수 있습니다.");
        }

        var region =
                hasScope
                        ? regions.resolve(
                                body.regionScope(),
                                body.regionDepth1Code(),
                                body.regionDepth2Code(),
                                null,
                                null)
                        : null;
        ProfileUser profile =
                profileUserRepository
                        .findForUpdateByUserKey(userKey)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "ProfileUser", "userKey", userKey));

        profile.setActivityRegionScope(region == null ? null : region.regionScope());
        profile.setActivityRegionDepth1Code(region == null ? null : region.regionDepth1Code());
        profile.setActivityRegionDepth2Code(region == null ? null : region.regionDepth2Code());

        return toSummary(profile);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.MANDATORY)
    public void lockActiveProfile(String userKey, Long expectedId) {
        ProfileUser profile =
                profileUserRepository
                        .findForUpdateByUserKey(userKey)
                        .orElseThrow(
                                () -> new SemoException.UnauthorizedException("프로필을 다시 확인해주세요."));

        if (!profile.getProfileId().equals(expectedId)) {
            throw new SemoException.ConflictException("프로필이 변경되었습니다. 다시 시도해주세요.");
        }
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.MANDATORY)
    protected ProfileUser getOrCreateProfile(String userKey, String userName) {
        return profileUserRepository
                .findByUserKey(userKey)
                .orElseGet(
                        () ->
                                profileUserRepository.save(
                                        ProfileUser.builder()
                                                .userKey(userKey)
                                                .displayName(resolveDisplayName(userName, userKey))
                                                .tagline(DEFAULT_TAGLINE)
                                                .profileColor(resolveProfileColor(userKey))
                                                .build()));
    }

    private ProfileSummaryResponse toSummary(ProfileUser profile) {
        var region =
                profile.getActivityRegionScope() == null
                        ? null
                        : regions.resolveStored(
                                profile.getActivityRegionScope(),
                                profile.getActivityRegionDepth1Code(),
                                profile.getActivityRegionDepth2Code(),
                                null,
                                null);

        return new ProfileSummaryResponse(
                profile.getProfileId(),
                profile.getUserKey(),
                profile.getDisplayName(),
                profile.getTagline(),
                profile.getProfileColor(),
                region == null
                        ? null
                        : new ActivityRegion(
                                region.regionScope(),
                                region.regionDepth1Code(),
                                region.regionDepth2Code()),
                region == null ? null : region.regionLabel());
    }

    private String resolveDisplayName(String userName, String userKey) {
        if (StringUtils.hasText(userName)) {
            return userName;
        }

        if (!StringUtils.hasText(userKey)) {
            return "세모동 회원";
        }

        return "User-" + userKey.substring(Math.max(0, userKey.length() - 6));
    }

    private String resolveProfileColor(String userKey) {
        if (!StringUtils.hasText(userKey)) {
            return DEFAULT_COLORS[0];
        }

        int hash = userKey.hashCode() & Integer.MAX_VALUE;

        return DEFAULT_COLORS[hash % DEFAULT_COLORS.length];
    }
}
