package semo.back.service.feature.club.biz;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import semo.back.service.feature.profile.biz.RecordPersonalAchievements;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;

import semo.back.service.common.exception.SemoException;
import semo.back.service.common.util.ImageFileUrlResolver;
import semo.back.service.common.util.ImageFinalizeClient;
import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubAppearance;
import semo.back.service.database.pub.entity.ClubActivityTag;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.entity.ClubNotice;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.ClubScheduleEvent;
import semo.back.service.database.pub.repository.ClubNoticeBoardFeedRow;
import semo.back.service.database.pub.repository.ClubAppearanceRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubActivityTagRepository;
import semo.back.service.database.pub.repository.ClubNoticeRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ClubJoinRequestRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.appearance.biz.ClubThemeCatalog;
import semo.back.service.feature.appearance.vo.ClubAppearanceResponse;
import semo.back.service.feature.club.biz.catalog.ClubRegionCatalog;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.support.ClubProfileProvisioner;
import semo.back.service.feature.club.biz.support.ClubClassificationSupport;
import semo.back.service.feature.club.vo.ClubCreateResponse;
import semo.back.service.feature.club.vo.ClubParticipationInfo;
import semo.back.service.feature.club.vo.ClubBoardNoticeResponse;
import semo.back.service.feature.club.vo.ClubBoardResponse;
import semo.back.service.feature.club.vo.ClubProfileDetailResponse;
import semo.back.service.feature.club.vo.ClubProfileRecordResponse;
import semo.back.service.feature.club.vo.ClubProfileResponse;
import semo.back.service.feature.club.vo.ClubRegionScope;
import semo.back.service.feature.club.vo.ClubScheduleDayEventsResponse;
import semo.back.service.feature.club.vo.ClubScheduleEventResponse;
import semo.back.service.feature.club.vo.ClubScheduleMonthResponse;
import semo.back.service.feature.club.vo.ClubScheduleResponse;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.club.vo.MyClubSummaryResponse;
import semo.back.service.feature.club.vo.UpdateClubSettingsRequest;
import semo.back.service.feature.club.vo.UpdateClubProfileRequest;
import semo.back.service.feature.growth.biz.ClubGrowthCoreQueryService;
import semo.back.service.feature.growth.vo.ClubGrowthCoreResponse;
import semo.back.service.feature.profile.biz.ProfileUserService;
import semo.back.service.feature.profile.vo.ProfileSummaryResponse;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClubService {
    private final semo.back.service.feature.clubfeature.biz.ClubFeatureService clubFeatureService;

    private static final Set<String> ALLOWED_VISIBILITY_STATUSES = Set.of("PUBLIC", "PRIVATE");
    private static final Set<String> ALLOWED_MEMBERSHIP_POLICIES = Set.of("APPROVAL", "OPEN");
    private static final String ROLE_OWNER = "OWNER";
    private static final Set<String> ADMIN_ROLE_CODES = Set.of("OWNER", "ADMIN");
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String CLUB_IMAGE_TARGET_DIR = "semo/clubs";
    private static final String CLUB_PROFILE_IMAGE_TARGET_DIR = "semo/club-profiles";
    private static final DateTimeFormatter JOINED_LABEL_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter SCHEDULE_MONTH_LABEL_FORMATTER =
            DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SCHEDULE_MONTH_SHORT_LABEL_FORMATTER =
            DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH);
    private static final DateTimeFormatter SCHEDULE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH);

    private final ClubRepository clubRepository;
    private final ClubNumberService clubNumberService;
    private final ClubJoinRequestRepository clubJoinRequestRepository;
    private final ClubAppearanceRepository clubAppearanceRepository;
    private final ClubActivityTagRepository clubActivityTagRepository;
    private final ClubMemberRepository clubMemberRepository;
    private final ClubProfileRepository clubProfileRepository;
    private final ClubNoticeRepository clubNoticeRepository;
    private final ClubScheduleEventRepository clubScheduleEventRepository;
    private final ProfileUserService profileUserService;
    private final ImageFinalizeClient imageFinalizeClient;
    private final ImageFileUrlResolver imageFileUrlResolver;
    private final ClubClassificationSupport clubClassificationSupport;
    private final ClubRegionCatalog clubRegionCatalog;
    private final ClubAccessResolver clubAccessResolver;
    private final ClubProfileProvisioner clubProfileProvisioner;
    private final ClubGrowthCoreQueryService clubGrowthCoreQueryService;

    /**
     * 모임·모임장·모임 프로필과 초기 테마를 한 트랜잭션에서 생성한다.
     *
     * 처리 규칙: 활성 계정을 잠그고 분류·지역·테마를 검증한 뒤 성장 기본값과 소유자 소속을 함께 저장한다.
     *
     * 주의: 생성 후 별도 테마 수정 요청에 의존하지 않으며 기본 테마는 별도 외관 행 없이 표현할 수 있다.
     */
    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordPersonalAchievements(
            value = {Metric.JOINED_CLUBS},
            scope = RecordPersonalAchievements.Scope.ACTOR)
    public ClubCreateResponse createClub(
            String userKey, String userName, CreateClubRequest request) {
        validateRequest(request);

        String themeKey =
                request.themeKey() == null ? ClubThemeCatalog.DEFAULT_THEME : request.themeKey();

        if (!ClubThemeCatalog.KEYS.contains(themeKey)) {
            throw new SemoException.ValidationException("선택한 테마를 사용할 수 없습니다. 다른 테마를 선택해 주세요.");
        }

        Long profileId = profileUserService.resolveProfileId(userKey, userName);

        profileUserService.lockActiveProfile(userKey, profileId);

        LocalDateTime now = LocalDateTime.now();
        ClubClassificationSupport.ResolvedClubClassification resolvedClassification =
                clubClassificationSupport.resolveForWrite(
                        request.activityCategory(),
                        request.activityTags(),
                        request.affiliationType(),
                        request.categoryKey());
        ClubRegionCatalog.ResolvedClubRegion resolvedRegion =
                clubRegionCatalog.resolve(
                        request.regionScope(),
                        request.regionDepth1Code(),
                        request.regionDepth2Code(),
                        request.regionDepth1Name(),
                        request.regionDepth2Name());
        String finalImageFileName = finalizeImageFileName(request.fileName());

        Club club =
                clubRepository.save(
                        Club.builder()
                                .name(request.name().trim())
                                .summary(
                                        request.summary() == null
                                                ? toSummary(request.description())
                                                : informationText(request.summary(), 255, "한 줄 소개"))
                                .description(trimToNull(request.description()))
                                .targetAudience(
                                        informationText(
                                                request.participationInfo() == null
                                                        ? null
                                                        : request.participationInfo()
                                                                .targetAudience(),
                                                300,
                                                "참여 대상 안내"))
                                .meetingSchedule(
                                        informationText(
                                                request.participationInfo() == null
                                                        ? null
                                                        : request.participationInfo()
                                                                .meetingSchedule(),
                                                200,
                                                "정기모임 안내"))
                                .feeGuide(
                                        informationText(
                                                request.participationInfo() == null
                                                        ? null
                                                        : request.participationInfo().feeGuide(),
                                                300,
                                                "회비·비용 안내"))
                                .categoryKey(resolvedClassification.legacyCategoryKey())
                                .activityCategory(resolvedClassification.activityCategory())
                                .affiliationType(resolvedClassification.affiliationType())
                                .visibilityStatus(
                                        normalizeVisibilityStatus(request.visibilityStatus()))
                                .membershipPolicy(
                                        normalizeMembershipPolicy(request.membershipPolicy()))
                                .regionScope(resolvedRegion.regionScope())
                                .regionDepth1Code(resolvedRegion.regionDepth1Code())
                                .regionDepth2Code(resolvedRegion.regionDepth2Code())
                                .regionDepth1Name(resolvedRegion.regionDepth1Name())
                                .regionDepth2Name(resolvedRegion.regionDepth2Name())
                                .regionLabel(resolvedRegion.regionLabel())
                                .imageFileName(finalImageFileName)
                                .active(true)
                                .build());

        clubNumberService.assign(club.getClubId());
        clubGrowthCoreQueryService.initialize(club.getClubId());
        saveActivityTags(club.getClubId(), resolvedClassification.activityTags());

        ClubMember membership =
                clubMemberRepository.save(
                        ClubMember.builder()
                                .clubId(club.getClubId())
                                .profileId(profileId)
                                .roleCode(ROLE_OWNER)
                                .membershipStatus(STATUS_ACTIVE)
                                .joinedAt(now)
                                .lastActivityAt(now)
                                .build());

        clubProfileProvisioner.ensureProfile(membership, userName, null, null);

        ClubGrowthCoreResponse growthCore = clubGrowthCoreQueryService.get(club.getClubId());
        // The newly inserted club is not visible to other transactions yet. Defaults need no extra
        // row.
        ClubAppearance appearance = new ClubAppearance(club.getClubId());

        if (!ClubThemeCatalog.DEFAULT_THEME.equals(themeKey)) {
            appearance.apply(themeKey);
            clubAppearanceRepository.saveAndFlush(appearance);
        }

        return new ClubCreateResponse(
                club.getClubId(),
                club.getName(),
                club.getSummary(),
                club.getDescription(),
                club.getCategoryKey(),
                resolvedClassification.activityCategory(),
                resolvedClassification.activityTags(),
                resolvedClassification.affiliationType(),
                club.getVisibilityStatus(),
                club.getMembershipPolicy(),
                resolvedRegion.regionScope(),
                resolvedRegion.regionDepth1Code(),
                resolvedRegion.regionDepth2Code(),
                resolvedRegion.regionDepth1Name(),
                resolvedRegion.regionDepth2Name(),
                resolvedRegion.regionLabel(),
                ROLE_OWNER,
                finalImageFileName,
                imageFileUrlResolver.resolveImageUrl(finalImageFileName),
                imageFileUrlResolver.resolveThumbnailUrl(finalImageFileName),
                growthCore,
                new ClubAppearanceResponse(appearance.getThemeKey(), appearance.getRevision()),
                ClubParticipationInfo.from(club));
    }

    public List<MyClubSummaryResponse> getMyClubs(String userKey) {
        Long profileId = profileUserService.getProfileIdByUserKey(userKey);
        List<ClubMember> memberships =
                clubMemberRepository.findActiveMemberships(profileId, STATUS_ACTIVE);

        if (memberships.isEmpty()) {
            return List.of();
        }

        List<Long> clubIds = memberships.stream().map(ClubMember::getClubId).distinct().toList();
        Map<Long, Club> clubById = new HashMap<>();

        clubRepository
                .findByClubIdInAndActiveTrue(clubIds)
                .forEach(club -> clubById.put(club.getClubId(), club));

        Map<Long, List<String>> activityTagsByClubId =
                toActivityTagsByClubId(clubActivityTagRepository.findByClubIdIn(clubIds));
        Map<Long, ClubGrowthCoreResponse> growthCoreByClubId =
                clubGrowthCoreQueryService.getByClubIds(clubIds);
        Map<Long, String> themeKeyByClubId = new HashMap<>();

        clubAppearanceRepository
                .findAllById(clubIds)
                .forEach(
                        appearance ->
                                themeKeyByClubId.put(
                                        appearance.getClubId(), appearance.getThemeKey()));

        return memberships.stream()
                .map(
                        membership ->
                                toMyClubSummary(
                                        membership,
                                        clubById.get(membership.getClubId()),
                                        activityTagsByClubId.getOrDefault(
                                                membership.getClubId(), List.of()),
                                        growthCoreByClubId.get(membership.getClubId()),
                                        themeKeyByClubId.getOrDefault(
                                                membership.getClubId(),
                                                ClubThemeCatalog.DEFAULT_THEME)))
                .filter(response -> response != null)
                .toList();
    }

    public MyClubSummaryResponse getMyClub(Long clubId, String userKey) {
        MembershipClubPair pair = getMembershipClubPair(clubId, userKey);
        ClubMember membership = pair.membership();
        Club club = pair.club();

        return toMyClubSummary(
                membership,
                club,
                toTagKeys(clubActivityTagRepository.findByClubId(clubId)),
                clubGrowthCoreQueryService.get(clubId),
                clubAppearanceRepository
                        .findById(clubId)
                        .map(ClubAppearance::getThemeKey)
                        .orElse(ClubThemeCatalog.DEFAULT_THEME));
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "모임관리")
    public MyClubSummaryResponse updateClubSettings(
            Long clubId, String userKey, UpdateClubSettingsRequest request) {
        // Load under the same club lock used by other settings writers before resolving access.
        // An omitted image must preserve the latest saved image, including concurrent edits.
        clubRepository
                .findForUpdate(clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "Club", "clubId", clubId));

        ClubAccessResolver.ClubAccess access = clubAccessResolver.requireAdmin(clubId, userKey);
        Club current = access.club();

        if (request != null
                && request.name() != null
                && (!StringUtils.hasText(request.name()) || request.name().length() > 120)) {
            throw new SemoException.ValidationException("모임 이름은 1~120자여야 합니다.");
        }
        if (request != null
                && request.description() != null
                && request.description().length() > 2000) {
            throw new SemoException.ValidationException("모임 소개는 2000자 이하여야 합니다.");
        }

        ClubParticipationInfo info = request == null ? null : request.participationInfo();
        String summary =
                request == null || request.summary() == null
                        ? current.getSummary()
                        : informationText(request.summary(), 255, "한 줄 소개");
        String audience =
                info == null || info.targetAudience() == null
                        ? current.getTargetAudience()
                        : informationText(info.targetAudience(), 300, "참여 대상 안내");
        String meeting =
                info == null || info.meetingSchedule() == null
                        ? current.getMeetingSchedule()
                        : informationText(info.meetingSchedule(), 200, "정기모임 안내");
        String fees =
                info == null || info.feeGuide() == null
                        ? current.getFeeGuide()
                        : informationText(info.feeGuide(), 300, "회비·비용 안내");
        String visibility =
                request == null || request.visibilityStatus() == null
                        ? current.getVisibilityStatus()
                        : settingChoice(
                                request.visibilityStatus(), ALLOWED_VISIBILITY_STATUSES, "공개 범위");
        String membership =
                request == null || request.membershipPolicy() == null
                        ? current.getMembershipPolicy()
                        : settingChoice(
                                request.membershipPolicy(), ALLOWED_MEMBERSHIP_POLICIES, "가입 방식");

        if (!"OPEN".equals(current.getMembershipPolicy())
                && "OPEN".equals(membership)
                && clubJoinRequestRepository.countByClubIdAndRequestStatus(clubId, "PENDING") > 0) {
            throw new SemoException.ConflictException("대기 중인 가입 신청을 승인하거나 거절한 뒤 바로 가입으로 변경해주세요.");
        }

        boolean updatesRegion =
                request != null
                        && (request.regionScope() != null
                                || request.regionDepth1Code() != null
                                || request.regionDepth2Code() != null
                                || request.regionDepth1Name() != null
                                || request.regionDepth2Name() != null);
        List<String> currentActivityTags =
                toTagKeys(clubActivityTagRepository.findByClubId(clubId));
        ClubClassificationSupport.ResolvedClubClassification resolvedClassification =
                clubClassificationSupport.resolveForWrite(
                        request == null || request.activityCategory() == null
                                ? current.getActivityCategory()
                                : request.activityCategory(),
                        request == null || request.activityTags() == null
                                ? currentActivityTags
                                : request.activityTags(),
                        request == null || request.affiliationType() == null
                                ? current.getAffiliationType()
                                : request.affiliationType(),
                        current.getCategoryKey());
        ClubRegionCatalog.ResolvedClubRegion resolvedRegion =
                updatesRegion
                        ? clubRegionCatalog.resolve(
                                request.regionScope(),
                                request.regionDepth1Code(),
                                request.regionDepth2Code(),
                                request.regionDepth1Name(),
                                request.regionDepth2Name())
                        : resolveStoredRegion(current);
        String imageFileName = resolveClubImageFileName(current.getImageFileName(), request);

        ClubActivityContextHolder.setDetails("모임 기본 정보를 수정했습니다.", "모임 기본 정보 수정에 실패했습니다.");

        clubRepository.save(
                Club.builder()
                        .clubId(current.getClubId())
                        .name(
                                request == null || request.name() == null
                                        ? current.getName()
                                        : request.name().trim())
                        .summary(summary)
                        .targetAudience(audience)
                        .meetingSchedule(meeting)
                        .feeGuide(fees)
                        .description(
                                request == null || request.description() == null
                                        ? current.getDescription()
                                        : trimToNull(request.description()))
                        .categoryKey(resolvedClassification.legacyCategoryKey())
                        .activityCategory(resolvedClassification.activityCategory())
                        .affiliationType(resolvedClassification.affiliationType())
                        .visibilityStatus(visibility)
                        .membershipPolicy(membership)
                        .regionScope(resolvedRegion.regionScope())
                        .regionDepth1Code(resolvedRegion.regionDepth1Code())
                        .regionDepth2Code(resolvedRegion.regionDepth2Code())
                        .regionDepth1Name(resolvedRegion.regionDepth1Name())
                        .regionDepth2Name(resolvedRegion.regionDepth2Name())
                        .regionLabel(resolvedRegion.regionLabel())
                        .imageFileName(imageFileName)
                        .active(current.isActive())
                        .build());

        if (!Set.copyOf(currentActivityTags)
                .equals(Set.copyOf(resolvedClassification.activityTags()))) {
            saveActivityTags(clubId, resolvedClassification.activityTags());
        }

        return getMyClub(clubId, userKey);
    }

    public ClubBoardResponse getClubBoard(Long clubId, String userKey) {
        MembershipClubPair pair = getMembershipClubPair(clubId, userKey);

        if (!clubFeatureService.isFeatureEnabled(clubId, "NOTICE")) {
            return new ClubBoardResponse(
                    pair.club().getClubId(),
                    pair.club().getName(),
                    isAdminRole(pair.membership().getRoleCode()),
                    List.of());
        }

        List<ClubNoticeBoardFeedRow> rows =
                clubNoticeRepository.findBoardFeed(clubId, null, false, null, PageRequest.of(0, 5));
        List<ClubNotice> notices = rows.stream().map(ClubNoticeBoardFeedRow::notice).toList();
        Map<Long, ClubProfile> profileById =
                clubProfileRepository
                        .findAllById(
                                notices.stream()
                                        .map(ClubNotice::getAuthorClubProfileId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(
                                HashMap::new,
                                (map, profile) -> map.put(profile.getClubProfileId(), profile),
                                HashMap::putAll);

        return new ClubBoardResponse(
                pair.club().getClubId(),
                pair.club().getName(),
                isAdminRole(pair.membership().getRoleCode()),
                notices.stream()
                        .map(
                                notice ->
                                        new ClubBoardNoticeResponse(
                                                String.valueOf(notice.getNoticeId()),
                                                "campaign",
                                                notice.getTitle(),
                                                summarizeContent(notice.getContent()),
                                                imageFileUrlResolver.resolveImageUrl(
                                                        notice.getImageFileName()),
                                                imageFileUrlResolver.resolveThumbnailUrl(
                                                        notice.getImageFileName()),
                                                profileById.get(notice.getAuthorClubProfileId())
                                                                == null
                                                        ? "Unknown Member"
                                                        : profileById
                                                                .get(
                                                                        notice
                                                                                .getAuthorClubProfileId())
                                                                .getDisplayName(),
                                                formatBoardTimeAgo(notice.getPublishedAt()),
                                                "social"))
                        .toList());
    }

    public ClubScheduleResponse getClubSchedule(Long clubId, String userKey) {
        MembershipClubPair pair = getMembershipClubPair(clubId, userKey);
        LocalDate now = LocalDate.now();
        List<ClubScheduleMonthResponse> months =
                List.of(
                        toScheduleMonth(clubId, now.withDayOfMonth(1)),
                        toScheduleMonth(clubId, now.plusMonths(1).withDayOfMonth(1)));

        return new ClubScheduleResponse(
                pair.club().getClubId(),
                pair.club().getName(),
                isAdminRole(pair.membership().getRoleCode()),
                months);
    }

    public ClubProfileResponse getClubProfile(Long clubId, String userKey) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        ProfileSummaryResponse appProfile = profileUserService.getProfileSummary(userKey);
        ClubMember membership = access.membership();
        ClubProfile clubProfile = access.clubProfile();
        ClubRegionCatalog.ResolvedClubRegion resolvedRegion = resolveStoredRegion(access.club());

        return new ClubProfileResponse(
                access.club().getClubId(),
                access.club().getName(),
                isAdminRole(membership.getRoleCode()),
                appProfile,
                new ClubProfileDetailResponse(
                        clubProfile.getClubProfileId(),
                        clubProfile.getDisplayName(),
                        clubProfile.getTagline(),
                        clubProfile.getIntroText(),
                        clubProfile.getAvatarFileName(),
                        imageFileUrlResolver.resolveImageUrl(clubProfile.getAvatarFileName()),
                        imageFileUrlResolver.resolveThumbnailUrl(clubProfile.getAvatarFileName()),
                        membership.getRoleCode(),
                        membership.getMembershipStatus(),
                        formatJoinedLabel(membership.getJoinedAt())),
                List.of(
                        new ClubProfileRecordResponse(
                                "club-name", "Club Name", access.club().getName(), "현재 활동 중인 모임"),
                        new ClubProfileRecordResponse(
                                "club-region", "Region", resolvedRegion.regionLabel(), "대표 활동 권역"),
                        new ClubProfileRecordResponse(
                                "club-status",
                                "Membership",
                                membership.getMembershipStatus(),
                                "가입 상태"),
                        new ClubProfileRecordResponse(
                                "club-role", "Club Role", membership.getRoleCode(), "현재 클럽에서의 역할"),
                        new ClubProfileRecordResponse(
                                "club-joined",
                                "Joined",
                                formatJoinedLabel(membership.getJoinedAt()),
                                "클럽 가입 시점")));
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "모임관리")
    public ClubProfileResponse updateClubProfile(
            Long clubId, String userKey, UpdateClubProfileRequest request) {
        MembershipClubPair pair = getMembershipClubPair(clubId, userKey);
        ProfileSummaryResponse appProfile = profileUserService.getProfileSummary(userKey);
        ClubMember membership = pair.membership();
        ClubProfile current =
                clubProfileProvisioner.ensureProfile(
                        membership, appProfile.displayName(), appProfile.tagline(), null);

        String displayName = resolveClubProfileDisplayName(current.getDisplayName(), request);
        String avatarFileName =
                resolveClubProfileAvatarFileName(current.getAvatarFileName(), request);

        ClubActivityContextHolder.setDetails("모임 프로필을 수정했습니다.", "모임 프로필 수정에 실패했습니다.");

        clubProfileRepository.save(
                ClubProfile.builder()
                        .clubProfileId(current.getClubProfileId())
                        .clubMemberId(current.getClubMemberId())
                        .displayName(displayName)
                        .tagline(
                                request.tagline() == null
                                        ? current.getTagline()
                                        : informationText(request.tagline(), 255, "모임 한 줄 소개"))
                        .introText(current.getIntroText())
                        .avatarFileName(avatarFileName)
                        .build());

        return getClubProfile(clubId, userKey);
    }

    private void validateRequest(CreateClubRequest request) {
        if (request == null) {
            throw new SemoException.ValidationException("클럽 생성 요청이 비어 있습니다.");
        }
        if (!StringUtils.hasText(request.name())) {
            throw new SemoException.ValidationException("클럽 이름은 필수입니다.");
        }

        informationText(request.name(), 120, "모임 이름");
        informationText(request.description(), 2000, "모임 소개");
        informationText(request.summary(), 255, "한 줄 소개");

        if (request.participationInfo() != null) {
            informationText(request.participationInfo().targetAudience(), 300, "참여 대상 안내");
            informationText(request.participationInfo().meetingSchedule(), 200, "정기모임 안내");
            informationText(request.participationInfo().feeGuide(), 300, "회비·비용 안내");
        }

        clubClassificationSupport.resolveForWrite(
                request.activityCategory(),
                request.activityTags(),
                request.affiliationType(),
                request.categoryKey());

        if (!ALLOWED_VISIBILITY_STATUSES.contains(
                normalizeVisibilityStatus(request.visibilityStatus()))) {
            throw new SemoException.ValidationException("지원하지 않는 공개 범위입니다.");
        }
        if (!ALLOWED_MEMBERSHIP_POLICIES.contains(
                normalizeMembershipPolicy(request.membershipPolicy()))) {
            throw new SemoException.ValidationException("지원하지 않는 가입 방식입니다.");
        }
    }

    private String settingChoice(String value, Set<String> allowed, String label) {
        String normalized = value.trim().toUpperCase(Locale.ROOT);

        if (!allowed.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 " + label + "입니다.");
        }

        return normalized;
    }

    private String informationText(String value, int limit, String label) {
        if (value != null && value.length() > limit) {
            throw new SemoException.ValidationException(label + "는 " + limit + "자 이하여야 합니다.");
        }

        return trimToNull(value);
    }

    private String normalizeVisibilityStatus(String visibilityStatus) {
        if (!StringUtils.hasText(visibilityStatus)) {
            return "PUBLIC";
        }

        return visibilityStatus.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeMembershipPolicy(String membershipPolicy) {
        if (!StringUtils.hasText(membershipPolicy)) {
            return "APPROVAL";
        }

        return membershipPolicy.trim().toUpperCase(Locale.ROOT);
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }

        return value.trim();
    }

    private String toSummary(String description) {
        String normalized = trimToNull(description);

        if (normalized == null) {
            return null;
        }

        return normalized.length() <= 255 ? normalized : normalized.substring(0, 255);
    }

    private String finalizeImageFileName(String fileName) {
        String normalized = trimToNull(fileName);

        if (normalized == null) {
            return null;
        }

        return imageFinalizeClient.finalizeImage(normalized, CLUB_IMAGE_TARGET_DIR).fileName();
    }

    private String resolveClubImageFileName(
            String currentFileName, UpdateClubSettingsRequest request) {
        if (request == null) {
            return currentFileName;
        }

        if (Boolean.TRUE.equals(request.removeImage())) {
            if (request.fileName() != null) {
                throw new SemoException.ValidationException("대표 사진 변경과 제거를 동시에 요청할 수 없습니다.");
            }

            return null;
        }

        if (request.fileName() == null) {
            return currentFileName;
        }

        String normalized = trimToNull(request.fileName());

        if (normalized == null || normalized.length() > 255) {
            throw new SemoException.ValidationException("변경할 대표 사진 파일이 올바르지 않습니다.");
        }

        if (normalized.equals(currentFileName)) {
            return currentFileName;
        }

        return finalizeImageFileName(normalized);
    }

    private String resolveClubProfileAvatarFileName(
            String currentFileName, UpdateClubProfileRequest request) {
        if (request == null) {
            return currentFileName;
        }

        if (Boolean.TRUE.equals(request.removeAvatar())) {
            return null;
        }

        String normalized = trimToNull(request.avatarFileName());

        if (normalized == null) {
            return currentFileName;
        }

        return imageFinalizeClient
                .finalizeImage(normalized, CLUB_PROFILE_IMAGE_TARGET_DIR)
                .fileName();
    }

    private String resolveClubProfileDisplayName(
            String currentDisplayName, UpdateClubProfileRequest request) {
        if (request == null) {
            return currentDisplayName;
        }

        if (request.displayName() == null) {
            return currentDisplayName;
        }

        String normalized = trimToNull(request.displayName());

        if (normalized == null) {
            throw new SemoException.ValidationException("닉네임은 비워둘 수 없습니다.");
        }
        if (normalized.length() > 100) {
            throw new SemoException.ValidationException("닉네임은 100자 이하여야 합니다.");
        }

        return normalized;
    }

    private MyClubSummaryResponse toMyClubSummary(
            ClubMember membership,
            Club club,
            List<String> storedActivityTags,
            ClubGrowthCoreResponse growthCore,
            String themeKey) {
        if (club == null) {
            return null;
        }

        String roleCode = membership.getRoleCode();
        String fileName = club.getImageFileName();
        ClubClassificationSupport.ResolvedClubClassification resolvedClassification =
                clubClassificationSupport.resolveStored(
                        club.getActivityCategory(),
                        storedActivityTags,
                        club.getAffiliationType(),
                        club.getCategoryKey());
        ClubRegionCatalog.ResolvedClubRegion resolvedRegion = resolveStoredRegion(club);

        return new MyClubSummaryResponse(
                club.getClubId(),
                club.getName(),
                club.getSummary(),
                club.getDescription(),
                club.getCategoryKey(),
                resolvedClassification.activityCategory(),
                resolvedClassification.activityTags(),
                resolvedClassification.affiliationType(),
                resolvedRegion.regionScope(),
                resolvedRegion.regionDepth1Code(),
                resolvedRegion.regionDepth2Code(),
                resolvedRegion.regionDepth1Name(),
                resolvedRegion.regionDepth2Name(),
                resolvedRegion.regionLabel(),
                roleCode,
                isAdminRole(roleCode),
                fileName,
                imageFileUrlResolver.resolveImageUrl(fileName),
                imageFileUrlResolver.resolveThumbnailUrl(fileName),
                growthCore,
                themeKey,
                club.getVisibilityStatus(),
                club.getMembershipPolicy(),
                ClubParticipationInfo.from(club));
    }

    private void saveActivityTags(Long clubId, List<String> activityTags) {
        List<ClubActivityTag> current = clubActivityTagRepository.findByClubId(clubId);
        List<String> desired = activityTags == null ? List.of() : activityTags;
        Set<String> desiredKeys = Set.copyOf(desired);
        Set<String> currentKeys =
                current.stream().map(ClubActivityTag::getTagKey).collect(Collectors.toSet());

        // Keep unchanged rows. Hibernate can insert before queued deletes, so replacing the
        // whole collection violates the (club_id, tag_key) unique key on ordinary text edits.
        clubActivityTagRepository.deleteAll(
                current.stream().filter(tag -> !desiredKeys.contains(tag.getTagKey())).toList());
        clubActivityTagRepository.saveAll(
                desired.stream()
                        .filter(activityTag -> !currentKeys.contains(activityTag))
                        .map(
                                activityTag ->
                                        ClubActivityTag.builder()
                                                .clubId(clubId)
                                                .tagKey(activityTag)
                                                .build())
                        .toList());
    }

    private Map<Long, List<String>> toActivityTagsByClubId(List<ClubActivityTag> activityTags) {
        Map<Long, List<String>> result = new HashMap<>();

        activityTags.stream()
                .collect(
                        java.util.stream.Collectors.groupingBy(
                                ClubActivityTag::getClubId,
                                java.util.stream.Collectors.mapping(
                                        ClubActivityTag::getTagKey,
                                        java.util.stream.Collectors.toList())))
                .forEach(result::put);

        return result;
    }

    private List<String> toTagKeys(List<ClubActivityTag> activityTags) {
        return activityTags.stream().map(ClubActivityTag::getTagKey).toList();
    }

    private ClubRegionCatalog.ResolvedClubRegion resolveStoredRegion(Club club) {
        return clubRegionCatalog.resolveStored(
                club.getRegionScope() == null
                        ? ClubRegionScope.NATIONWIDE.name()
                        : club.getRegionScope(),
                club.getRegionDepth1Code(),
                club.getRegionDepth2Code(),
                club.getRegionDepth1Name(),
                club.getRegionDepth2Name());
    }

    private MembershipClubPair getMembershipClubPair(Long clubId, String userKey) {
        Long profileId = profileUserService.getProfileIdByUserKey(userKey);
        ClubMember membership =
                clubMemberRepository
                        .findByClubIdAndProfileId(clubId, profileId)
                        .filter(
                                clubMember ->
                                        STATUS_ACTIVE.equals(clubMember.getMembershipStatus()))
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "ClubMember", "clubId", clubId));
        Club club =
                clubRepository
                        .findById(clubId)
                        .filter(Club::isActive)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "Club", "clubId", clubId));

        return new MembershipClubPair(membership, club);
    }

    private boolean isAdminRole(String roleCode) {
        return ADMIN_ROLE_CODES.contains(roleCode);
    }

    private ClubScheduleMonthResponse toScheduleMonth(Long clubId, LocalDate month) {
        LocalDate firstDay = month.withDayOfMonth(1);
        LocalDate lastDay = firstDay.withDayOfMonth(firstDay.lengthOfMonth());
        LocalDate firstDayOfNextMonth = firstDay.plusMonths(1);
        int leadingBlankDays =
                firstDay.getDayOfWeek() == DayOfWeek.SUNDAY
                        ? 0
                        : firstDay.getDayOfWeek().getValue();

        Map<Integer, List<ClubScheduleEventResponse>> eventsByDay = new HashMap<>();

        clubScheduleEventRepository
                .findScheduledBetween(
                        clubId, firstDay.atStartOfDay(), firstDayOfNextMonth.atStartOfDay())
                .forEach(
                        event -> {
                            LocalDate startDate =
                                    event.getStartAt().toLocalDate().isBefore(firstDay)
                                            ? firstDay
                                            : event.getStartAt().toLocalDate();
                            LocalDate endDate = resolveScheduleEndDate(event, lastDay);

                            for (LocalDate current = startDate;
                                    !current.isAfter(endDate);
                                    current = current.plusDays(1)) {
                                int day = current.getDayOfMonth();

                                eventsByDay
                                        .computeIfAbsent(
                                                day, ignored -> new java.util.ArrayList<>())
                                        .add(
                                                new ClubScheduleEventResponse(
                                                        String.valueOf(event.getEventId()),
                                                        toScheduleIcon(event.getCategoryKey()),
                                                        event.getTitle(),
                                                        event.getLocationLabel() != null
                                                                ? event.getLocationLabel()
                                                                : toSummary(event.getDescription()),
                                                        event.getStartAt()
                                                                .format(SCHEDULE_TIME_FORMATTER),
                                                        formatDurationLabel(
                                                                event.getStartAt(),
                                                                event.getEndAt()),
                                                        toScheduleTone(event.getCategoryKey())));
                            }
                        });

        List<ClubScheduleDayEventsResponse> days =
                eventsByDay.entrySet().stream()
                        .sorted(Map.Entry.comparingByKey())
                        .map(
                                entry ->
                                        new ClubScheduleDayEventsResponse(
                                                entry.getKey(), entry.getValue()))
                        .toList();

        return new ClubScheduleMonthResponse(
                "%d-%02d".formatted(firstDay.getYear(), firstDay.getMonthValue()),
                firstDay.format(SCHEDULE_MONTH_LABEL_FORMATTER),
                firstDay.format(SCHEDULE_MONTH_SHORT_LABEL_FORMATTER),
                firstDay.getYear(),
                firstDay.getMonthValue(),
                leadingBlankDays,
                firstDay.lengthOfMonth(),
                month.equals(LocalDate.now().withDayOfMonth(1))
                        ? LocalDate.now().getDayOfMonth()
                        : 1,
                days);
    }

    private LocalDate resolveScheduleEndDate(ClubScheduleEvent event, LocalDate monthLastDay) {
        if (event.getEndAt() == null) {
            return event.getStartAt().toLocalDate().isAfter(monthLastDay)
                    ? monthLastDay
                    : event.getStartAt().toLocalDate();
        }

        LocalDate endDate = event.getEndAt().toLocalDate();

        if (endDate.isAfter(monthLastDay)) {
            return monthLastDay;
        }

        return endDate;
    }

    private String formatDurationLabel(LocalDateTime startAt, LocalDateTime endAt) {
        if (startAt == null || endAt == null || !endAt.isAfter(startAt)) {
            return null;
        }

        long minutes = java.time.Duration.between(startAt, endAt).toMinutes();

        return minutes + " Min";
    }

    private String summarizeContent(String content) {
        String normalized = trimToNull(content);

        if (normalized == null) {
            return "";
        }

        return normalized.length() <= 140 ? normalized : normalized.substring(0, 140) + "...";
    }

    private String toScheduleIcon(String categoryKey) {
        return switch (categoryKey) {
            case "TOURNAMENT", "MATCH" -> "sports_tennis";
            case "SOCIAL" -> "groups";
            default -> "calendar_month";
        };
    }

    private String toScheduleTone(String categoryKey) {
        return switch (categoryKey) {
            case "MATCH" -> "amber";
            case "SOCIAL" -> "slate";
            default -> "primary";
        };
    }

    private String formatBoardTimeAgo(LocalDateTime value) {
        if (value == null) {
            return "";
        }

        java.time.Duration duration = java.time.Duration.between(value, LocalDateTime.now());
        long minutes = Math.max(duration.toMinutes(), 0);

        if (minutes < 1) {
            return "just now";
        }

        if (minutes < 60) {
            return minutes + "m ago";
        }

        long hours = duration.toHours();

        if (hours < 24) {
            return hours + "h ago";
        }

        long days = duration.toDays();

        return days + "d ago";
    }

    private String formatJoinedLabel(LocalDateTime joinedAt) {
        if (joinedAt == null) {
            return "-";
        }

        return joinedAt.format(JOINED_LABEL_FORMATTER);
    }

    private record MembershipClubPair(ClubMember membership, Club club) {}
}
