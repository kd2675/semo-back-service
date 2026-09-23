package semo.back.service.feature.club.biz;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubJoinRequest;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.ClubEventParticipantRepository;
import semo.back.service.database.pub.repository.ClubFeatureRepository;
import semo.back.service.database.pub.repository.ClubJoinRequestRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ClubAppearanceRepository;
import semo.back.service.feature.appearance.biz.ClubAppearanceService;
import semo.back.service.feature.appearance.vo.UpdateClubAppearanceRequest;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteOptionRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteSelectionRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.club.vo.ClubDiscoverResponse;
import semo.back.service.feature.club.vo.ClubJoinActionResponse;
import semo.back.service.feature.club.vo.ClubJoinRequestInboxResponse;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.club.vo.ReviewClubJoinRequestRequest;
import semo.back.service.feature.club.vo.SubmitClubJoinRequestRequest;
import semo.back.service.feature.club.vo.UpdateClubSettingsRequest;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ClubJoinRequestServiceTest {

    @Autowired private PublicClubDiscoveryService publicDiscovery;

    @Test
    void publicDiscovery_search_returnsOnlyPublicClubs() {
        clubService.createClub(
                "public-owner",
                "Owner",
                new CreateClubRequest("검색 공개", "독서 모임", "OTHER", "PUBLIC", "OPEN", null));
        clubService.createClub(
                "private-owner",
                "Owner",
                new CreateClubRequest("검색 비공개", "숨긴 모임", "OTHER", "PRIVATE", "APPROVAL", null));

        assertThat(publicDiscovery.search("검색", 0).clubs())
                .extracting(item -> item.name())
                .containsExactly("검색 공개");
    }

    @Test
    void publicDiscovery_privateDetail_returnsNotFound() {
        Long id =
                clubService
                        .createClub(
                                "private-owner",
                                "Owner",
                                new CreateClubRequest(
                                        "비공개", null, "OTHER", "PRIVATE", "APPROVAL", null))
                        .clubId();

        assertThatThrownBy(() -> publicDiscovery.get(id))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void publicDiscovery_secondPage_keepsTotalAndDoesNotRepeatFirstPage() {
        for (int i = 0; i < 13; i++) {
            clubService.createClub(
                    "page-owner",
                    "Owner",
                    new CreateClubRequest("검색 " + i, null, "OTHER", "PUBLIC", "OPEN", null));
        }

        var first = publicDiscovery.search("검색", 0);
        var second = publicDiscovery.search("검색", 1);

        assertThat(
                        java.util.List.of(
                                first.clubs().size(),
                                first.hasNext(),
                                second.clubs().size(),
                                second.hasNext(),
                                second.totalCount(),
                                first.clubs().containsAll(second.clubs())))
                .containsExactly(12, true, 1, false, 13L, false);
    }

    @Test
    void publicDiscovery_invalidPage_isRejected() {
        assertThatThrownBy(() -> publicDiscovery.search("", -1))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void publicDiscovery_longSearch_isRejected() {
        assertThatThrownBy(() -> publicDiscovery.search("a".repeat(101), 0))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void publicDiscovery_summary_doesNotExposeMemberOrApplicationFields() {
        assertThat(
                        java.util.Arrays.stream(
                                        semo.back.service.feature.club.vo.PublicClubSummaryResponse
                                                .class
                                                .getRecordComponents())
                                .map(java.lang.reflect.RecordComponent::getName))
                .containsExactly(
                        "clubId",
                        "name",
                        "description",
                        "activityCategory",
                        "activityTags",
                        "regionLabel",
                        "membershipPolicy",
                        "activeMemberCount",
                        "imageUrl",
                        "thumbnailUrl",
                        "themeKey",
                        "summary",
                        "affiliationType",
                        "participationInfo");
    }

    @Autowired private ClubJoinRequestService clubJoinRequestService;

    @Autowired private ClubService clubService;

    @Autowired private ClubAppearanceService clubAppearanceService;

    @Autowired private ClubAppearanceRepository clubAppearanceRepository;

    @Autowired private ClubJoinRequestRepository clubJoinRequestRepository;

    @Autowired private ClubRepository clubRepository;

    @Autowired private ClubMemberRepository clubMemberRepository;

    @Autowired private ClubProfileRepository clubProfileRepository;

    @Autowired private ClubFeatureRepository clubFeatureRepository;

    @Autowired private ClubEventParticipantRepository clubEventParticipantRepository;

    @Autowired private ClubScheduleEventRepository clubScheduleEventRepository;

    @Autowired private ClubScheduleVoteOptionRepository clubScheduleVoteOptionRepository;

    @Autowired private ClubScheduleVoteRepository clubScheduleVoteRepository;

    @Autowired private ClubScheduleVoteSelectionRepository clubScheduleVoteSelectionRepository;

    @Autowired private ProfileUserRepository profileUserRepository;

    @BeforeEach
    void setUp() {
        cleanup();
    }

    @AfterEach
    void tearDown() {
        cleanup();
    }

    @Test
    void getJoinPreview_publicClub_showsCurrentRequestWithoutJoining() {
        Long clubId =
                clubService
                        .createClub(
                                "preview-owner",
                                "Owner",
                                new CreateClubRequest(
                                        "공개 가입 모임", null, "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();

        createProfileUser("preview-applicant", "신청자");
        clubJoinRequestService.submitJoinRequest(
                clubId, "preview-applicant", new SubmitClubJoinRequestRequest("반갑습니다"));

        var preview = clubJoinRequestService.getJoinPreview(clubId, "preview-applicant");

        assertThat(
                        java.util.Arrays.asList(
                                preview.club().name(),
                                preview.club().joinStatus(),
                                preview.membershipStatus()))
                .containsExactly("공개 가입 모임", "PENDING", null);
    }

    @Test
    void getJoinPreview_existingMember_returnsOwnMembership() {
        Long clubId =
                clubService
                        .createClub(
                                "preview-owner",
                                "Owner",
                                new CreateClubRequest(
                                        "가입한 모임", null, "OTHER", "PUBLIC", "OPEN", null))
                        .clubId();

        assertThat(
                        clubJoinRequestService
                                .getJoinPreview(clubId, "preview-owner")
                                .membershipStatus())
                .isEqualTo("ACTIVE");
    }

    @Test
    void getJoinPreview_privateClub_doesNotExposeDiscoveryData() {
        Long clubId =
                clubService
                        .createClub(
                                "preview-owner",
                                "Owner",
                                new CreateClubRequest(
                                        "비공개 모임", null, "OTHER", "PRIVATE", "OPEN", null))
                        .clubId();

        createProfileUser("preview-outsider", "외부 사용자");

        assertThatThrownBy(() -> clubJoinRequestService.getJoinPreview(clubId, "preview-outsider"))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void getJoinPreview_missingProfile_rejectsUnknownIdentity() {
        assertThatThrownBy(() -> clubJoinRequestService.getJoinPreview(1L, "unknown-preview-user"))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void submitJoinRequestCreatesPendingRequestForApprovalClub() {
        Long clubId =
                clubService
                        .createClub(
                                "owner-join-001",
                                "Owner Join",
                                new CreateClubRequest(
                                        "Approval Club", null, "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        ProfileUser applicant = createProfileUser("applicant-join-001", "가입 신청자");

        ClubJoinActionResponse response =
                clubJoinRequestService.submitJoinRequest(
                        clubId,
                        applicant.getUserKey(),
                        new SubmitClubJoinRequestRequest("테니스 모임 활동에 참여하고 싶습니다."));

        Optional<ClubJoinRequest> storedRequest =
                clubJoinRequestRepository.findByClubIdAndProfileId(
                        clubId, applicant.getProfileId());

        assertThat(response.actionType()).isEqualTo("REQUESTED");
        assertThat(response.joinStatus()).isEqualTo("PENDING");
        assertThat(storedRequest).isPresent();
        assertThat(storedRequest.orElseThrow().getRequestStatus()).isEqualTo("PENDING");
        assertThat(storedRequest.orElseThrow().getRequestMessage())
                .isEqualTo("테니스 모임 활동에 참여하고 싶습니다.");
        assertThat(clubMemberRepository.findByClubIdAndProfileId(clubId, applicant.getProfileId()))
                .isEmpty();
    }

    @Test
    void submitJoinRequestJoinsImmediatelyForOpenClub() {
        Long clubId =
                clubService
                        .createClub(
                                "owner-join-002",
                                "Owner Open",
                                new CreateClubRequest(
                                        "Open Club", null, "RUNNING", "PUBLIC", "OPEN", null))
                        .clubId();
        ProfileUser applicant = createProfileUser("applicant-join-002", "즉시 가입자");

        ClubJoinActionResponse response =
                clubJoinRequestService.submitJoinRequest(
                        clubId,
                        applicant.getUserKey(),
                        new SubmitClubJoinRequestRequest("바로 가입 테스트"));

        ClubMember membership =
                clubMemberRepository
                        .findByClubIdAndProfileId(clubId, applicant.getProfileId())
                        .orElseThrow();

        assertThat(response.actionType()).isEqualTo("JOINED");
        assertThat(response.joinStatus()).isEqualTo("ACTIVE");
        assertThat(response.clubMemberId()).isEqualTo(membership.getClubMemberId());
        assertThat(membership.getMembershipStatus()).isEqualTo("ACTIVE");
        assertThat(clubProfileRepository.findByClubMemberId(membership.getClubMemberId()))
                .isPresent();
        assertThat(
                        clubJoinRequestRepository.findByClubIdAndProfileId(
                                clubId, applicant.getProfileId()))
                .isEmpty();
    }

    @Test
    void cancelMyJoinRequestMarksPendingRequestCanceled() {
        Long clubId =
                clubService
                        .createClub(
                                "owner-join-003",
                                "Owner Cancel",
                                new CreateClubRequest(
                                        "Cancel Club", null, "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        ProfileUser applicant = createProfileUser("applicant-join-003", "취소 신청자");

        clubJoinRequestService.submitJoinRequest(
                clubId, applicant.getUserKey(), new SubmitClubJoinRequestRequest("가입 취소 테스트"));

        ClubJoinActionResponse response =
                clubJoinRequestService.cancelMyJoinRequest(clubId, applicant.getUserKey());

        ClubJoinRequest storedRequest =
                clubJoinRequestRepository
                        .findByClubIdAndProfileId(clubId, applicant.getProfileId())
                        .orElseThrow();

        assertThat(response.actionType()).isEqualTo("CANCELED");
        assertThat(response.joinStatus()).isEqualTo("CANCELED");
        assertThat(storedRequest.getRequestStatus()).isEqualTo("CANCELED");
    }

    @Test
    void cancelMyJoinRequest_privateClub_cancelsOwnPendingApplication() {
        var application = createPrivatePendingApplication();

        clubJoinRequestService.cancelMyJoinRequest(application.clubId(), "withdraw-applicant");

        assertThat(
                        clubJoinRequestRepository
                                .findById(application.clubJoinRequestId())
                                .orElseThrow()
                                .getRequestStatus())
                .isEqualTo("CANCELED");
    }

    @Test
    void cancelMyJoinRequest_privateClub_rejectsAnotherAccount() {
        var application = createPrivatePendingApplication();

        createProfileUser("withdraw-outsider", "다른 사용자");

        assertThatThrownBy(
                        () ->
                                clubJoinRequestService.cancelMyJoinRequest(
                                        application.clubId(), "withdraw-outsider"))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void cancelMyJoinRequest_alreadyApproved_doesNotOverwriteReview() {
        var application = createPrivatePendingApplication();

        clubJoinRequestService.reviewJoinRequest(
                application.clubId(),
                application.clubJoinRequestId(),
                "withdraw-owner",
                new ReviewClubJoinRequestRequest("APPROVED"));

        assertThatThrownBy(
                        () ->
                                clubJoinRequestService.cancelMyJoinRequest(
                                        application.clubId(), "withdraw-applicant"))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void reviewJoinRequest_alreadyCanceled_doesNotCreateMembership() {
        var application = createPrivatePendingApplication();

        clubJoinRequestService.cancelMyJoinRequest(application.clubId(), "withdraw-applicant");

        assertThatThrownBy(
                        () ->
                                clubJoinRequestService.reviewJoinRequest(
                                        application.clubId(),
                                        application.clubJoinRequestId(),
                                        "withdraw-owner",
                                        new ReviewClubJoinRequestRequest("APPROVED")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    private ClubJoinActionResponse createPrivatePendingApplication() {
        Long clubId =
                clubService
                        .createClub(
                                "withdraw-owner",
                                "운영자",
                                new CreateClubRequest(
                                        "공개 전환 모임", null, "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();

        createProfileUser("withdraw-applicant", "신청자");

        var application =
                clubJoinRequestService.submitJoinRequest(
                        clubId, "withdraw-applicant", new SubmitClubJoinRequestRequest("가입 인사"));

        clubService.updateClubSettings(
                clubId,
                "withdraw-owner",
                new UpdateClubSettingsRequest(
                        null, null, null, null, null, null, null, null, null, null, null, null,
                        null, null, "PRIVATE", null));

        return application;
    }

    @Test
    void reviewJoinRequestApprovesApplicantAndCreatesMembership() {
        Long clubId =
                clubService
                        .createClub(
                                "owner-join-004",
                                "Owner Approver",
                                new CreateClubRequest(
                                        "Review Club", null, "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        ProfileUser owner = profileUserRepository.findByUserKey("owner-join-004").orElseThrow();
        ProfileUser applicant = createProfileUser("applicant-join-004", "승인 신청자");

        clubJoinRequestService.submitJoinRequest(
                clubId, applicant.getUserKey(), new SubmitClubJoinRequestRequest("승인 부탁드립니다."));

        ClubJoinRequest joinRequest =
                clubJoinRequestRepository
                        .findByClubIdAndProfileId(clubId, applicant.getProfileId())
                        .orElseThrow();

        ClubJoinActionResponse response =
                clubJoinRequestService.reviewJoinRequest(
                        clubId,
                        joinRequest.getClubJoinRequestId(),
                        owner.getUserKey(),
                        new ReviewClubJoinRequestRequest("APPROVED"));

        ClubJoinRequest reviewedRequest =
                clubJoinRequestRepository
                        .findById(joinRequest.getClubJoinRequestId())
                        .orElseThrow();
        ClubMember membership =
                clubMemberRepository
                        .findByClubIdAndProfileId(clubId, applicant.getProfileId())
                        .orElseThrow();

        assertThat(response.actionType()).isEqualTo("APPROVED");
        assertThat(response.joinStatus()).isEqualTo("ACTIVE");
        assertThat(reviewedRequest.getRequestStatus()).isEqualTo("APPROVED");
        assertThat(reviewedRequest.getReviewedByProfileId()).isEqualTo(owner.getProfileId());
        assertThat(membership.getMembershipStatus()).isEqualTo("ACTIVE");
        assertThat(clubProfileRepository.findByClubMemberId(membership.getClubMemberId()))
                .isPresent();
    }

    @Test
    void getDiscoverClubsExcludesJoinedClubsAndReflectsPendingRequestStatus() {
        clubService.createClub(
                "discover-user-001",
                "Discover Owner",
                new CreateClubRequest(
                        "My Tennis Club", null, "TENNIS", "PUBLIC", "APPROVAL", null));

        Long pendingClubId =
                clubService
                        .createClub(
                                "owner-discover-002",
                                "Owner Candidate",
                                new CreateClubRequest(
                                        "Tennis Friends",
                                        "비슷한 테니스 모임",
                                        "TENNIS",
                                        "PUBLIC",
                                        "APPROVAL",
                                        null))
                        .clubId();

        Long openClubId =
                clubService
                        .createClub(
                                "owner-discover-003",
                                "Owner Open",
                                new CreateClubRequest(
                                        "Running Crew", "러닝 모임", "RUNNING", "PUBLIC", "OPEN", null))
                        .clubId();

        clubService.createClub(
                "owner-discover-004",
                "Owner Private",
                new CreateClubRequest(
                        "Private Tennis", "비공개 모임", "TENNIS", "PRIVATE", "APPROVAL", null));

        clubJoinRequestService.submitJoinRequest(
                pendingClubId,
                "discover-user-001",
                new SubmitClubJoinRequestRequest("같은 카테고리라 신청합니다."));

        ClubDiscoverResponse response =
                clubJoinRequestService.getDiscoverClubs("discover-user-001", null);

        assertThat(response.recommended()).isTrue();
        assertThat(response.recommendationLabel()).isEqualTo("내 클럽과 비슷한 활동 태그 우선");
        assertThat(response.clubs()).hasSize(2);
        assertThat(response.clubs()).noneMatch(club -> "My Tennis Club".equals(club.name()));
        assertThat(response.clubs()).noneMatch(club -> "Private Tennis".equals(club.name()));
        assertThat(response.clubs().getFirst().clubId()).isEqualTo(pendingClubId);
        assertThat(response.clubs().getFirst().joinStatus()).isEqualTo("PENDING");
        assertThat(response.clubs().getFirst().recommendedByCategory()).isTrue();
        assertThat(response.clubs().getFirst().recommendedByTags()).isTrue();
        assertThat(
                        response.clubs().stream()
                                .anyMatch(
                                        club ->
                                                club.clubId().equals(openClubId)
                                                        && "NONE".equals(club.joinStatus())))
                .isTrue();
    }

    @Test
    void getDiscoverClubsCanSearchByRegionLabel() {
        clubService.createClub(
                "owner-discover-101",
                "Region Owner",
                new CreateClubRequest(
                        "Han River Runners",
                        "서울 동남권 러닝 모임",
                        "RUNNING",
                        null,
                        null,
                        null,
                        "PUBLIC",
                        "APPROVAL",
                        "OFFLINE",
                        "11",
                        "11710",
                        "서울특별시",
                        "송파구",
                        null));
        createProfileUser("discover-user-101", "지역 검색 사용자");

        ClubDiscoverResponse response =
                clubJoinRequestService.getDiscoverClubs("discover-user-101", "서울");

        assertThat(response.query()).isEqualTo("서울");
        assertThat(response.clubs()).hasSize(1);
        assertThat(response.clubs().getFirst().name()).isEqualTo("Han River Runners");
        assertThat(response.clubs().getFirst().regionDepth1Code()).isEqualTo("11");
        assertThat(response.clubs().getFirst().regionDepth2Code()).isEqualTo("11710");
        assertThat(response.clubs().getFirst().regionLabel()).isEqualTo("서울특별시 송파구");
        assertThat(response.clubs().getFirst().activityCategory()).isEqualTo("SPORTS");
        assertThat(response.clubs().getFirst().activityTags()).containsExactly("RUNNING");
    }

    @Test
    void getAdminJoinRequestInbox_regularMember_throwsForbidden() {
        Long clubId =
                clubService
                        .createClub(
                                "owner-join-201",
                                "Owner Queue",
                                new CreateClubRequest(
                                        "Queue Club", null, "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();

        createActiveMember(clubId, "member-join-201", "열람 멤버");

        ProfileUser applicant = createProfileUser("applicant-join-201", "신규 신청자");

        clubJoinRequestService.submitJoinRequest(
                clubId, applicant.getUserKey(), new SubmitClubJoinRequestRequest("가입 대기열 테스트"));

        assertThatThrownBy(
                        () ->
                                clubJoinRequestService.getAdminJoinRequestInbox(
                                        clubId, "member-join-201"))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void getAdminJoinRequestInboxMarksAdminViewer() {
        Long clubId =
                clubService
                        .createClub(
                                "owner-join-202",
                                "Owner Queue Admin",
                                new CreateClubRequest(
                                        "Queue Admin Club",
                                        null,
                                        "OTHER",
                                        "PUBLIC",
                                        "APPROVAL",
                                        null))
                        .clubId();
        ProfileUser applicant = createProfileUser("applicant-join-202", "관리자 확인 신청자");

        clubJoinRequestService.submitJoinRequest(
                clubId, applicant.getUserKey(), new SubmitClubJoinRequestRequest("운영진 검토 부탁드립니다."));

        ClubJoinRequestInboxResponse response =
                clubJoinRequestService.getAdminJoinRequestInbox(clubId, "owner-join-202");

        assertThat(response.admin()).isTrue();
        assertThat(response.pendingRequestCount()).isEqualTo(1);
        assertThat(response.latestRequestedAtLabel()).isNotBlank();
    }

    @Test
    void getDiscoverClubs_distinctSavedThemes_returnsEachClubsTheme() {
        Long tennis =
                clubService
                        .createClub(
                                "theme-owner-a",
                                "Owner A",
                                new CreateClubRequest(
                                        "Theme Tennis", null, "TENNIS", "PUBLIC", "OPEN", null))
                        .clubId();
        Long night =
                clubService
                        .createClub(
                                "theme-owner-b",
                                "Owner B",
                                new CreateClubRequest(
                                        "Theme Night", null, "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();

        clubAppearanceService.update(
                tennis, "theme-owner-a", new UpdateClubAppearanceRequest("sports-center", 0L));
        clubAppearanceService.update(
                night, "theme-owner-b", new UpdateClubAppearanceRequest("base-night", 0L));
        createProfileUser("theme-discoverer", "Discoverer");

        var themes =
                clubJoinRequestService
                        .getDiscoverClubs("theme-discoverer", "Theme")
                        .clubs()
                        .stream()
                        .collect(Collectors.toMap(club -> club.clubId(), club -> club.themeKey()));

        assertThat(themes).isEqualTo(Map.of(tennis, "sports-center", night, "base-night"));
    }

    @Test
    void getDiscoverClubs_noAppearanceRow_returnsDefaultTheme() {
        clubService.createClub(
                "theme-default-owner",
                "Owner",
                new CreateClubRequest("Default Theme Club", null, "OTHER", "PUBLIC", "OPEN", null));
        createProfileUser("theme-default-viewer", "Viewer");

        assertThat(
                        clubJoinRequestService
                                .getDiscoverClubs("theme-default-viewer", null)
                                .clubs()
                                .getFirst()
                                .themeKey())
                .isEqualTo("base-semo");
    }

    @Test
    void getDiscoverClubs_themeChanged_returnsLatestSavedTheme() {
        Long clubId =
                clubService
                        .createClub(
                                "theme-update-owner",
                                "Owner",
                                new CreateClubRequest(
                                        "Updated Theme Club",
                                        null,
                                        "OTHER",
                                        "PUBLIC",
                                        "OPEN",
                                        null))
                        .clubId();

        createProfileUser("theme-update-viewer", "Viewer");
        clubAppearanceService.update(
                clubId, "theme-update-owner", new UpdateClubAppearanceRequest("sports-center", 0L));
        clubJoinRequestService.getDiscoverClubs("theme-update-viewer", "Updated");
        clubAppearanceService.update(
                clubId,
                "theme-update-owner",
                new UpdateClubAppearanceRequest("reading-library", 1L));

        assertThat(
                        clubJoinRequestService
                                .getDiscoverClubs("theme-update-viewer", "Updated")
                                .clubs()
                                .getFirst()
                                .themeKey())
                .isEqualTo("reading-library");
    }

    private void cleanup() {
        clubAppearanceRepository.deleteAll();
        clubJoinRequestRepository.deleteAll();
        clubScheduleVoteSelectionRepository.deleteAll();
        clubScheduleVoteOptionRepository.deleteAll();
        clubScheduleVoteRepository.deleteAll();
        clubEventParticipantRepository.deleteAll();
        clubScheduleEventRepository.deleteAll();
        clubFeatureRepository.deleteAll();
        clubProfileRepository.deleteAll();
        clubMemberRepository.deleteAll();
        clubRepository.deleteAll();
        profileUserRepository.deleteAll();
    }

    private ProfileUser createProfileUser(String userKey, String displayName) {
        return profileUserRepository.save(
                ProfileUser.builder()
                        .userKey(userKey)
                        .displayName(displayName)
                        .tagline(displayName + " 소개")
                        .profileColor("#135bec")
                        .build());
    }

    private void createActiveMember(Long clubId, String userKey, String displayName) {
        ProfileUser profileUser = createProfileUser(userKey, displayName);
        ClubMember member =
                clubMemberRepository.save(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(profileUser.getProfileId())
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now().minusDays(3))
                                .lastActivityAt(LocalDateTime.now().minusHours(4))
                                .build());

        clubProfileRepository.save(
                ClubProfile.builder()
                        .clubMemberId(member.getClubMemberId())
                        .displayName(displayName)
                        .tagline(displayName + " 태그라인")
                        .introText(null)
                        .avatarFileName(null)
                        .build());
    }
}
