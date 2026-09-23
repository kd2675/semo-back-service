package semo.back.service.feature.notification.biz;

import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ProfileNotificationPreference;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ProfileNotificationPreferenceRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, transactionManager = "pubTransactionManager")
public class NotificationPreferenceService {
    private final ProfileNotificationPreferenceRepository preferences;
    private final ProfileUserRepository profiles;
    private final ClubRepository clubs;
    private final ClubMemberRepository memberships;
    private final ClubAccessResolver accessResolver;

    public record Settings(boolean enabled, boolean accountEnabled, boolean effectiveEnabled) {}

    public Settings get(String userKey, Long clubId) {
        validateScope(clubId);

        if (clubId != null) {
            accessResolver.requireActiveMember(clubId, userKey);
        }

        Long profileId =
                profiles.findByUserKey(userKey)
                        .orElseThrow(
                                () -> new SemoException.UnauthorizedException("프로필을 다시 확인해주세요."))
                        .getProfileId();

        return settings(profileId, clubId);
    }

    @Transactional(transactionManager = "pubTransactionManager")
    public Settings update(String userKey, Long clubId, boolean enabled) {
        validateScope(clubId);

        if (clubId != null) {
            clubs.findForUpdate(clubId)
                    .orElseThrow(
                            () ->
                                    new SemoException.ResourceNotFoundException(
                                            "Club", "clubId", clubId));
            accessResolver.requireActiveMember(clubId, userKey);
        }

        Long profileId =
                profiles.findForUpdateByUserKey(userKey)
                        .orElseThrow(
                                () -> new SemoException.UnauthorizedException("프로필을 다시 확인해주세요."))
                        .getProfileId();
        Long scope = clubId == null ? 0L : clubId;
        ProfileNotificationPreference preference =
                preferences
                        .findByProfileIdAndScopeClubId(profileId, scope)
                        .orElseGet(
                                () ->
                                        preferences.save(
                                                ProfileNotificationPreference.builder()
                                                        .profileId(profileId)
                                                        .scopeClubId(scope)
                                                        .enabled(enabled)
                                                        .build()));

        preference.changeEnabled(enabled);

        return settings(profileId, clubId);
    }

    /**
     * 계정과 모임 설정을 합쳐 알림 수신 가능 여부를 판단한다.
     *
     * 처리 규칙: 서비스 탈퇴 계정과 해당 모임 탈퇴자는 제외하고 계정 전체 또는 모임별 설정 중 하나라도 OFF이면 수신하지 않는다.
     */
    public boolean allows(Long profileId, Long clubId) {
        if (clubId != null
                && memberships
                        .findByClubIdAndProfileId(clubId, profileId)
                        .filter(member -> "WITHDRAWN".equals(member.getMembershipStatus()))
                        .isPresent()) {
            return false;
        }

        return profiles.findById(profileId)
                        .filter(profile -> !profile.getUserKey().startsWith("withdrawn:"))
                        .isPresent()
                && !preferences.existsByProfileIdAndScopeClubIdInAndEnabledFalse(
                        profileId, clubId == null ? List.of(0L) : List.of(0L, clubId));
    }

    private Settings settings(Long profileId, Long clubId) {
        boolean account = enabled(profileId, 0L);
        boolean selected = clubId == null ? account : enabled(profileId, clubId);

        return new Settings(selected, account, selected && account);
    }

    private boolean enabled(Long profileId, Long scope) {
        return preferences
                .findByProfileIdAndScopeClubId(profileId, scope)
                .map(ProfileNotificationPreference::isEnabled)
                .orElse(true);
    }

    private void validateScope(Long clubId) {
        if (clubId != null && clubId < 1) {
            throw new SemoException.ValidationException("모임 정보가 올바르지 않습니다.");
        }
    }
}
