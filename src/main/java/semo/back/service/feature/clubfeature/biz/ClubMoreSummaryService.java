package semo.back.service.feature.clubfeature.biz;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.database.pub.entity.ClubMorePreference;
import semo.back.service.database.pub.repository.ClubMorePreferenceRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.vo.ClubFeatureResponse;
import semo.back.service.feature.clubfeature.vo.ClubMoreFeatureStatusResponse;
import semo.back.service.feature.clubfeature.vo.ClubMoreSummaryResponse;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
public class ClubMoreSummaryService {
    private static final Map<String, Set<ClubCapability>> ADMIN_TOOL_VIEW_PERMISSIONS =
            adminToolViewPermissions();

    private final ClubAccessResolver clubAccessResolver;
    private final ClubFeatureService clubFeatureService;
    private final ClubPositionPermissionEvaluator clubPositionPermissionEvaluator;
    private final ClubMorePreferenceRepository clubMorePreferenceRepository;
    private final ClubMoreWorkQueueService clubMoreWorkQueueService;

    /**
     * 사용자·운영자 더보기 메뉴와 각 처리 건수를 권한에 맞춰 구성한다.
     *
     * 처리 규칙: 활성 기능과 위임 권한으로 운영 도구 범위를 제한하고 사용자 대기·지연 건수와 운영 건수를 별도로 합산한다.
     * 조회 서비스의 짧은 트랜잭션을 사용하며 기능별 집계 중 외부 트랜잭션으로 연결을 점유하지 않는다.
     */
    public ClubMoreSummaryResponse getSummary(Long clubId, String userKey) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        List<ClubFeatureResponse> features = clubFeatureService.getClubFeatures(clubId, userKey);
        Set<ClubCapability> capabilities =
                access.isAdmin()
                        ? Set.of()
                        : clubPositionPermissionEvaluator.getCapabilitiesForMember(
                                clubId, access.membership().getClubMemberId());
        List<String> adminToolFeatureKeys =
                features.stream()
                        .filter(ClubFeatureResponse::enabled)
                        .map(ClubFeatureResponse::featureKey)
                        .filter(
                                featureKey ->
                                        access.isAdmin()
                                                || hasAdminToolViewPermission(
                                                        featureKey, capabilities))
                        .toList();
        Set<String> adminToolFeatureKeySet = Set.copyOf(adminToolFeatureKeys);
        Map<String, ClubMorePreference> preferencesByFeatureKey =
                clubMorePreferenceRepository
                        .findByClubIdAndClubProfileId(
                                clubId, access.clubProfile().getClubProfileId())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        ClubMorePreference::getFeatureKey, Function.identity()));
        Map<String, ClubMoreWorkQueueService.FeatureQueueCounts> queueCounts =
                clubMoreWorkQueueService.getQueueCounts(
                        clubId,
                        access.clubProfile().getClubProfileId(),
                        features,
                        adminToolFeatureKeySet);
        List<ClubMoreFeatureStatusResponse> featureStatuses =
                features.stream()
                        .filter(ClubFeatureResponse::enabled)
                        .map(
                                feature ->
                                        toFeatureStatus(
                                                feature,
                                                adminToolFeatureKeySet,
                                                preferencesByFeatureKey.get(feature.featureKey()),
                                                queueCounts.getOrDefault(
                                                        feature.featureKey(),
                                                        ClubMoreWorkQueueService.FeatureQueueCounts
                                                                .empty())))
                        .toList();

        return new ClubMoreSummaryResponse(
                access.club().getClubId(),
                access.club().getName(),
                access.isAdmin(),
                capabilities.stream().map(ClubCapability::permissionKey).sorted().toList(),
                adminToolFeatureKeys,
                featureStatuses.stream()
                        .mapToInt(ClubMoreFeatureStatusResponse::userPendingCount)
                        .sum(),
                featureStatuses.stream()
                        .mapToInt(ClubMoreFeatureStatusResponse::userOverdueCount)
                        .sum(),
                featureStatuses.stream()
                        .mapToInt(ClubMoreFeatureStatusResponse::adminPendingCount)
                        .sum(),
                featureStatuses.stream()
                        .mapToInt(ClubMoreFeatureStatusResponse::adminOverdueCount)
                        .sum(),
                featureStatuses,
                features);
    }

    private ClubMoreFeatureStatusResponse toFeatureStatus(
            ClubFeatureResponse feature,
            Set<String> adminToolFeatureKeys,
            ClubMorePreference preference,
            ClubMoreWorkQueueService.FeatureQueueCounts queueCounts) {
        boolean userAccessible = !"ADMIN_ONLY".equals(feature.navigationScope());
        boolean adminAccessible = adminToolFeatureKeys.contains(feature.featureKey());

        return new ClubMoreFeatureStatusResponse(
                feature.featureKey(),
                userAccessible,
                adminAccessible,
                userAccessible ? queueCounts.userPendingCount() : 0,
                userAccessible ? queueCounts.userOverdueCount() : 0,
                adminAccessible ? queueCounts.adminPendingCount() : 0,
                adminAccessible ? queueCounts.adminOverdueCount() : 0,
                preference != null && preference.isFavorite(),
                preference == null ? null : preference.getLastUsedAt(),
                queueCounts.available());
    }

    @Transactional(readOnly = true)
    public boolean canUseAdminTools(ClubAccessResolver.ClubAccess access) {
        if (access.isAdmin()) {
            return true;
        }

        var capabilities =
                clubPositionPermissionEvaluator.getCapabilitiesForMember(
                        access.club().getClubId(), access.membership().getClubMemberId());

        return ADMIN_TOOL_VIEW_PERMISSIONS.keySet().stream()
                .anyMatch(
                        key ->
                                hasAdminToolViewPermission(key, capabilities)
                                        && clubFeatureService.isFeatureEnabled(
                                                access.club().getClubId(), key));
    }

    private boolean hasAdminToolViewPermission(
            String featureKey, Set<ClubCapability> capabilities) {
        return ADMIN_TOOL_VIEW_PERMISSIONS.getOrDefault(featureKey, Set.of()).stream()
                .anyMatch(capabilities::contains);
    }

    private static Map<String, Set<ClubCapability>> adminToolViewPermissions() {
        Map<String, Set<ClubCapability>> permissions = new LinkedHashMap<>();

        permissions.put(
                "NOTICE",
                Set.of(
                        ClubCapability.NOTICE_CREATE,
                        ClubCapability.NOTICE_UPDATE_SELF,
                        ClubCapability.NOTICE_DELETE_SELF));
        permissions.put(
                "SCHEDULE_MANAGE",
                Set.of(
                        ClubCapability.SCHEDULE_CREATE,
                        ClubCapability.SCHEDULE_UPDATE_SELF,
                        ClubCapability.SCHEDULE_DELETE_SELF));
        permissions.put(
                "POLL",
                Set.of(
                        ClubCapability.POLL_CREATE,
                        ClubCapability.POLL_UPDATE_SELF,
                        ClubCapability.POLL_DELETE_SELF));
        permissions.put("FINANCE", Set.of(ClubPositionPermissionEvaluator.PERMISSION_FINANCE_VIEW));
        permissions.put("TODO", Set.of(ClubPositionPermissionEvaluator.PERMISSION_TODO_VIEW));
        permissions.put(
                "TOURNAMENT_RECORD",
                Set.of(
                        ClubPositionPermissionEvaluator.PERMISSION_TOURNAMENT_REVIEW,
                        ClubPositionPermissionEvaluator.PERMISSION_TOURNAMENT_DELETE_ANY));
        permissions.put(
                "BRACKET",
                Set.of(
                        ClubPositionPermissionEvaluator.PERMISSION_BRACKET_REVIEW,
                        ClubPositionPermissionEvaluator.PERMISSION_BRACKET_DELETE_ANY));
        permissions.put(
                "ATTENDANCE", Set.of(ClubPositionPermissionEvaluator.PERMISSION_ATTENDANCE_MANAGE));
        permissions.put(
                "HANDOVER",
                Set.of(
                        ClubPositionPermissionEvaluator.PERMISSION_HANDOVER_VIEW,
                        ClubPositionPermissionEvaluator.PERMISSION_HANDOVER_MANAGE));
        permissions.put(
                "DECISION_LOG",
                Set.of(
                        ClubPositionPermissionEvaluator.PERMISSION_DECISION_VIEW,
                        ClubPositionPermissionEvaluator.PERMISSION_DECISION_MANAGE));
        permissions.put("SHIFT_DUTY", Set.of(ClubCapability.DUTY_VIEW, ClubCapability.DUTY_MANAGE));
        permissions.put(
                "CARPOOL", Set.of(ClubCapability.CARPOOL_VIEW, ClubCapability.CARPOOL_MANAGE));
        permissions.put(
                "MENTORING",
                Set.of(ClubCapability.MENTORING_VIEW, ClubCapability.MENTORING_MANAGE));
        permissions.put(
                "MEMBERSHIP_BENEFIT",
                Set.of(ClubCapability.BENEFIT_VIEW, ClubCapability.BENEFIT_MANAGE));
        permissions.put(
                "SPONSORSHIP",
                Set.of(ClubCapability.SPONSORSHIP_VIEW, ClubCapability.SPONSORSHIP_MANAGE));
        permissions.put(
                "VOLUNTEER_HOURS",
                Set.of(ClubCapability.VOLUNTEER_VIEW, ClubCapability.VOLUNTEER_MANAGE));
        permissions.put(
                "LOCKER_ALLOCATION",
                Set.of(ClubCapability.LOCKER_VIEW, ClubCapability.LOCKER_MANAGE));
        permissions.put(
                "ACTIVITY_QUALIFICATION",
                Set.of(ClubCapability.QUALIFICATION_VIEW, ClubCapability.QUALIFICATION_MANAGE));
        permissions.put(
                "FACILITY_MAINTENANCE",
                Set.of(ClubCapability.MAINTENANCE_VIEW, ClubCapability.MAINTENANCE_MANAGE));
        permissions.put(
                "CONSUMABLE_STOCK",
                Set.of(ClubCapability.CONSUMABLE_VIEW, ClubCapability.CONSUMABLE_MANAGE));
        permissions.put(
                "EQUIPMENT_RENTAL",
                Set.of(ClubCapability.EQUIPMENT_VIEW, ClubCapability.EQUIPMENT_MANAGE));
        permissions.put(
                "SPACE_RESERVATION",
                Set.of(ClubCapability.RESERVATION_VIEW, ClubCapability.RESERVATION_MANAGE));
        permissions.put(
                "MEMBER_MARKET", Set.of(ClubCapability.MARKET_VIEW, ClubCapability.MARKET_MANAGE));
        permissions.put(
                "CLUB_EXCHANGE",
                Set.of(ClubCapability.EXCHANGE_VIEW, ClubCapability.EXCHANGE_MANAGE));
        permissions.put(
                "GUEST_VISIT", Set.of(ClubCapability.GUEST_VIEW, ClubCapability.GUEST_MANAGE));
        permissions.put(
                "ACTIVITY_ALBUM", Set.of(ClubCapability.ALBUM_VIEW, ClubCapability.ALBUM_MANAGE));
        permissions.put(
                "TRAINING_COURSE",
                Set.of(ClubCapability.COURSE_VIEW, ClubCapability.COURSE_MANAGE));
        permissions.put(
                "RANDOM_WHEEL", Set.of(ClubCapability.WHEEL_VIEW, ClubCapability.WHEEL_MANAGE));
        permissions.put(
                "FREE_RAFFLE", Set.of(ClubCapability.RAFFLE_VIEW, ClubCapability.RAFFLE_MANAGE));
        permissions.put(
                "MANITTO", Set.of(ClubCapability.MANITTO_VIEW, ClubCapability.MANITTO_MANAGE));
        permissions.put(
                "HELP_REQUEST", Set.of(ClubCapability.HELP_VIEW, ClubCapability.HELP_MANAGE));
        permissions.put("MEMBER_QA", Set.of(ClubCapability.QA_VIEW, ClubCapability.QA_MANAGE));
        permissions.put("SURVEY", Set.of(ClubCapability.SURVEY_VIEW, ClubCapability.SURVEY_MANAGE));
        permissions.put("CLUB_RULES", Set.of(ClubCapability.RULE_VIEW, ClubCapability.RULE_MANAGE));
        permissions.put(
                "DOCUMENT_LIBRARY",
                Set.of(ClubCapability.DOCUMENT_VIEW, ClubCapability.DOCUMENT_MANAGE));
        permissions.put(
                "GROUP_BUY",
                Set.of(ClubCapability.GROUP_BUY_VIEW, ClubCapability.GROUP_BUY_MANAGE));
        permissions.put(
                "LOST_FOUND",
                Set.of(ClubCapability.LOST_FOUND_VIEW, ClubCapability.LOST_FOUND_MANAGE));

        return Map.copyOf(permissions);
    }
}
