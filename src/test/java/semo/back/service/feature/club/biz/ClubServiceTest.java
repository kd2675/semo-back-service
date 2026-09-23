package semo.back.service.feature.club.biz;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import semo.back.service.common.util.ImageFinalizeClient;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubGrowthCoreRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ClubFeatureRepository;
import semo.back.service.database.pub.repository.ClubEventParticipantRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteOptionRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteSelectionRepository;
import semo.back.service.feature.club.vo.ClubCreateResponse;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.club.vo.MyClubSummaryResponse;
import semo.back.service.feature.club.vo.ClubProfileResponse;
import semo.back.service.feature.club.vo.UpdateClubSettingsRequest;
import semo.back.service.feature.club.vo.UpdateClubProfileRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import semo.back.service.common.exception.SemoException;

@SpringBootTest
@ActiveProfiles("test")
class ClubServiceTest {

    @MockitoBean private ImageFinalizeClient imageFinalizeClient;

    @Autowired private ClubService clubService;

    @Autowired private ClubRepository clubRepository;

    @Autowired
    private semo.back.service.database.pub.repository.ClubActivityTagRepository
            clubActivityTagRepository;

    @Autowired private ClubGrowthCoreRepository clubGrowthCoreRepository;

    @Autowired private ClubMemberRepository clubMemberRepository;

    @Autowired private ClubProfileRepository clubProfileRepository;

    @Autowired private ClubFeatureRepository clubFeatureRepository;

    @Autowired private ClubEventParticipantRepository clubEventParticipantRepository;

    @Autowired private ProfileUserRepository profileUserRepository;

    @Autowired private ClubScheduleEventRepository clubScheduleEventRepository;

    @Autowired private ClubScheduleVoteOptionRepository clubScheduleVoteOptionRepository;

    @Autowired private ClubScheduleVoteRepository clubScheduleVoteRepository;

    @Autowired private ClubScheduleVoteSelectionRepository clubScheduleVoteSelectionRepository;

    @BeforeEach
    void setUp() {
        clubGrowthCoreRepository.deleteAll();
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

    @Test
    void createClubCreatesOwnerMembershipAndProfileWhenNeeded() {
        ClubCreateResponse response =
                clubService.createClub(
                        "user-club-001",
                        "Club Owner",
                        new CreateClubRequest(
                                "Semo Tennis",
                                "서울대 테니스 멤버를 위한 클럽입니다.",
                                "TENNIS",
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

        assertThat(response.clubId()).isNotNull();
        assertThat(response.roleCode()).isEqualTo("OWNER");
        assertThat(response.summary()).isEqualTo("서울대 테니스 멤버를 위한 클럽입니다.");
        assertThat(response.categoryKey()).isEqualTo("TENNIS");
        assertThat(response.activityCategory()).isEqualTo("SPORTS");
        assertThat(response.activityTags()).containsExactly("TENNIS");
        assertThat(response.affiliationType()).isEqualTo("INDEPENDENT");
        assertThat(response.regionScope()).isEqualTo("OFFLINE");
        assertThat(response.regionDepth1Code()).isEqualTo("11");
        assertThat(response.regionDepth2Code()).isEqualTo("11710");
        assertThat(response.regionDepth1Name()).isEqualTo("서울특별시");
        assertThat(response.regionDepth2Name()).isEqualTo("송파구");
        assertThat(response.regionLabel()).isEqualTo("서울특별시 송파구");
        assertThat(response.fileName()).isNull();
        assertThat(response.growthCore().tierCode()).isEqualTo("RAW");
        assertThat(response.growthCore().memberCount()).isEqualTo(1);
        assertThat(clubGrowthCoreRepository.findById(response.clubId())).isPresent();
        assertThat(profileUserRepository.count()).isOne();
        assertThat(clubRepository.count()).isOne();
        assertThat(clubMemberRepository.count()).isOne();
        assertThat(clubProfileRepository.count()).isOne();
        assertThat(
                        clubMemberRepository.findByClubIdAndProfileId(
                                response.clubId(),
                                profileUserRepository
                                        .findByUserKey("user-club-001")
                                        .orElseThrow()
                                        .getProfileId()))
                .isPresent();
    }

    @Test
    void getMyClubsReturnsActiveMemberships() {
        clubService.createClub(
                "user-club-003",
                "Club Owner",
                new CreateClubRequest(
                        "Semo Hiking", "등산 모임입니다.", "HIKING", "PUBLIC", "APPROVAL", null));

        var clubs = clubService.getMyClubs("user-club-003");

        assertThat(clubs).hasSize(1);

        MyClubSummaryResponse club = clubs.getFirst();

        assertThat(club.name()).isEqualTo("Semo Hiking");
        assertThat(club.roleCode()).isEqualTo("OWNER");
        assertThat(club.admin()).isTrue();
        assertThat(club.growthCore().memberCount()).isEqualTo(1);
    }

    @Test
    void getMyClubReturnsRequestedClubForMember() {
        ClubCreateResponse created =
                clubService.createClub(
                        "user-club-005",
                        "Club Owner",
                        new CreateClubRequest(
                                "Semo Tennis Crew",
                                "테니스 모임입니다.",
                                "TENNIS",
                                "PUBLIC",
                                "APPROVAL",
                                null));

        MyClubSummaryResponse club = clubService.getMyClub(created.clubId(), "user-club-005");

        assertThat(club.clubId()).isEqualTo(created.clubId());
        assertThat(club.name()).isEqualTo("Semo Tennis Crew");
    }

    @Test
    void getClubProfileReturnsSeparatedAppAndClubProfiles() {
        ClubCreateResponse created =
                clubService.createClub(
                        "user-club-007",
                        "Profile Owner",
                        new CreateClubRequest(
                                "Semo Club Profile",
                                "클럽 프로필 테스트",
                                "OTHER",
                                "PUBLIC",
                                "APPROVAL",
                                null));

        ClubProfileResponse response =
                clubService.getClubProfile(created.clubId(), "user-club-007");

        assertThat(response.appProfile().displayName()).isEqualTo("Profile Owner");
        assertThat(response.clubProfile().displayName()).isEqualTo("Profile Owner");
        assertThat(response.clubProfile().roleCode()).isEqualTo("OWNER");
        assertThat(response.clubProfile().joinedLabel()).isNotBlank();
    }

    @Test
    void updateClubProfileCanRemoveAvatar() {
        ClubCreateResponse created =
                clubService.createClub(
                        "user-club-009",
                        "Avatar Owner",
                        new CreateClubRequest(
                                "Semo Avatar Club",
                                "아바타 제거 테스트",
                                "OTHER",
                                "PUBLIC",
                                "APPROVAL",
                                null));

        ClubProfile current = clubProfileRepository.findAll().getFirst();

        clubProfileRepository.save(
                ClubProfile.builder()
                        .clubProfileId(current.getClubProfileId())
                        .clubMemberId(current.getClubMemberId())
                        .displayName(current.getDisplayName())
                        .tagline(current.getTagline())
                        .introText(current.getIntroText())
                        .avatarFileName("semo/club-profiles/existing-avatar.png")
                        .build());

        ClubProfileResponse response =
                clubService.updateClubProfile(
                        created.clubId(),
                        "user-club-009",
                        new UpdateClubProfileRequest(null, null, true));

        assertThat(response.clubProfile().avatarFileName()).isNull();
        assertThat(response.clubProfile().avatarImageUrl()).isNull();
        assertThat(clubProfileRepository.findAll().getFirst().getAvatarFileName()).isNull();
    }

    @Test
    void updateClubProfileCanChangeDisplayName() {
        ClubCreateResponse created =
                clubService.createClub(
                        "user-club-011",
                        "Nickname Owner",
                        new CreateClubRequest(
                                "Semo Nickname Club",
                                "닉네임 변경 테스트",
                                "OTHER",
                                "PUBLIC",
                                "APPROVAL",
                                null));

        ClubProfileResponse response =
                clubService.updateClubProfile(
                        created.clubId(),
                        "user-club-011",
                        new UpdateClubProfileRequest("테니스왕", null, false));

        assertThat(response.clubProfile().displayName()).isEqualTo("테니스왕");
        assertThat(clubProfileRepository.findAll().getFirst().getDisplayName()).isEqualTo("테니스왕");
    }

    @Test
    void updateClubSettingsCanChangeRegion() {
        ClubCreateResponse created =
                clubService.createClub(
                        "user-club-013",
                        "Region Owner",
                        new CreateClubRequest(
                                "Semo Region Club",
                                "지역 변경 테스트",
                                "OTHER",
                                "SPORTS",
                                java.util.List.of("RUNNING"),
                                "COMPANY",
                                "PUBLIC",
                                "APPROVAL",
                                "NATIONWIDE",
                                null,
                                null,
                                null,
                                null,
                                null));

        MyClubSummaryResponse response =
                clubService.updateClubSettings(
                        created.clubId(),
                        "user-club-013",
                        new UpdateClubSettingsRequest(
                                "CULTURE",
                                java.util.List.of("READING"),
                                "LOCAL",
                                "OFFLINE",
                                "26",
                                "26350",
                                null,
                                null));

        assertThat(response.activityCategory()).isEqualTo("CULTURE");
        assertThat(response.activityTags()).containsExactly("READING");
        assertThat(response.affiliationType()).isEqualTo("LOCAL");
        assertThat(response.regionScope()).isEqualTo("OFFLINE");
        assertThat(response.regionDepth1Code()).isEqualTo("26");
        assertThat(response.regionDepth2Code()).isEqualTo("26350");
        assertThat(response.regionDepth1Name()).isEqualTo("부산광역시");
        assertThat(response.regionDepth2Name()).isEqualTo("해운대구");
        assertThat(response.regionLabel()).isEqualTo("부산광역시 해운대구");
        assertThat(clubRepository.findById(created.clubId()).orElseThrow().getRegionLabel())
                .isEqualTo("부산광역시 해운대구");
    }

    @Test
    void updateClubSettings_nameAndIntroduction_persistsWithoutResettingRegion() {
        var created =
                clubService.createClub(
                        "settings-owner",
                        "Owner",
                        new CreateClubRequest(
                                "원래 이름",
                                "원래 소개",
                                "OTHER",
                                "PUBLIC",
                                "APPROVAL",
                                "OFFLINE",
                                "부산광역시",
                                "해운대구",
                                null));

        clubService.updateClubSettings(
                created.clubId(),
                "settings-owner",
                new UpdateClubSettingsRequest(
                        null, null, null, null, null, null, null, null, "  새 이름  ", "새 소개"));

        var saved = clubRepository.findById(created.clubId()).orElseThrow();

        assertThat(
                        java.util.List.of(
                                saved.getName(),
                                saved.getDescription(),
                                saved.getSummary(),
                                saved.getRegionLabel()))
                .containsExactly("새 이름", "새 소개", "원래 소개", "부산광역시 해운대구");
    }

    @Test
    void updateClubSettings_blankName_rejectsWrite() {
        var created =
                clubService.createClub(
                        "settings-owner",
                        "Owner",
                        new CreateClubRequest("원래 이름", null, "OTHER", "PUBLIC", "OPEN", null));

        assertThatThrownBy(
                        () ->
                                clubService.updateClubSettings(
                                        created.clubId(),
                                        "settings-owner",
                                        new UpdateClubSettingsRequest(
                                                null, null, null, null, null, null, null, null,
                                                "   ", null)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void updateClubSettings_emptyIntroduction_preservesIndependentSummary() {
        var created =
                clubService.createClub(
                        "settings-owner",
                        "Owner",
                        new CreateClubRequest("원래 이름", "지울 소개", "OTHER", "PUBLIC", "OPEN", null));

        clubService.updateClubSettings(
                created.clubId(),
                "settings-owner",
                new UpdateClubSettingsRequest(
                        null, null, null, null, null, null, null, null, null, ""));

        var saved = clubRepository.findById(created.clubId()).orElseThrow();

        assertThat(java.util.Arrays.asList(saved.getDescription(), saved.getSummary()))
                .containsExactly(null, "지울 소개");
    }

    @Test
    void updateClubSettings_newPhoto_finalizesAndPersistsImageAndUrls() {
        var created = createPhotoSettingsClub(null);

        stubImage("temp/new.png", "semo/clubs/new.png");

        var response =
                clubService.updateClubSettings(
                        created.clubId(), "photo-owner", photoSettings("temp/new.png", null));

        assertThat(
                        java.util.List.of(
                                response.fileName(),
                                response.imageUrl(),
                                response.thumbnailUrl(),
                                clubRepository
                                        .findById(created.clubId())
                                        .orElseThrow()
                                        .getImageFileName()))
                .containsExactly(
                        "semo/clubs/new.png",
                        "http://localhost:20380/images/semo/clubs/new.png",
                        "http://localhost:20380/images/semo/clubs/new_thumb.png",
                        "semo/clubs/new.png");
    }

    @Test
    void updateClubSettings_replacementPhoto_changesExistingImage() {
        var created = createPhotoSettingsClub("temp/original.png");

        stubImage("temp/new.png", "semo/clubs/new.png");
        clubService.updateClubSettings(
                created.clubId(), "photo-owner", photoSettings("temp/new.png", false));

        assertThat(clubService.getMyClubs("photo-owner").getFirst().fileName())
                .isEqualTo("semo/clubs/new.png");
    }

    @Test
    void updateClubSettings_omittedImage_preservesExistingPhotoWithoutFinalizing() {
        var created = createPhotoSettingsClub("temp/original.png");

        clearInvocations(imageFinalizeClient);

        var result =
                clubService.updateClubSettings(
                        created.clubId(),
                        "photo-owner",
                        new UpdateClubSettingsRequest(
                                null, null, null, null, null, null, null, null, "새 이름", null));

        assertThat(
                        java.util.List.of(
                                result.fileName(),
                                result.name(),
                                mockingDetails(imageFinalizeClient).getInvocations().size()))
                .containsExactly("semo/clubs/original.png", "새 이름", 0);
    }

    @Test
    void updateClubSettings_removeImage_clearsOnlyClubPhoto() {
        var created = createPhotoSettingsClub("temp/original.png");
        var result =
                clubService.updateClubSettings(
                        created.clubId(), "photo-owner", photoSettings(null, true));

        assertThat(
                        java.util.Arrays.asList(
                                result.fileName(),
                                result.imageUrl(),
                                result.thumbnailUrl(),
                                clubRepository
                                        .findById(created.clubId())
                                        .orElseThrow()
                                        .getImageFileName(),
                                result.name(),
                                result.description()))
                .containsExactly(null, null, null, null, "사진 모임", "기존 소개");
    }

    @Test
    void updateClubSettings_sameFinalizedImage_doesNotRefinalize() {
        var created = createPhotoSettingsClub("temp/original.png");

        clearInvocations(imageFinalizeClient);
        clubService.updateClubSettings(
                created.clubId(), "photo-owner", photoSettings("semo/clubs/original.png", null));

        assertThat(mockingDetails(imageFinalizeClient).getInvocations()).isEmpty();
    }

    @Test
    void updateClubSettings_removeAndReplace_rejectsAmbiguousRequest() {
        var created = createPhotoSettingsClub("temp/original.png");

        assertThatThrownBy(
                        () ->
                                clubService.updateClubSettings(
                                        created.clubId(),
                                        "photo-owner",
                                        photoSettings("temp/new.png", true)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void updateClubSettings_blankImage_rejectsImplicitRemoval() {
        var created = createPhotoSettingsClub("temp/original.png");

        assertThatThrownBy(
                        () ->
                                clubService.updateClubSettings(
                                        created.clubId(),
                                        "photo-owner",
                                        photoSettings("  ", false)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void updateClubSettings_finalizeFailure_preservesAllSavedInformation() {
        var created = createPhotoSettingsClub("temp/original.png");
        when(imageFinalizeClient.finalizeImage("temp/broken.png", "semo/clubs"))
                .thenThrow(new SemoException.ValidationException("사진 서버 연결 실패"));
        Throwable failure =
                catchThrowable(
                        () ->
                                clubService.updateClubSettings(
                                        created.clubId(),
                                        "photo-owner",
                                        new UpdateClubSettingsRequest(
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                "실패할 이름",
                                                "실패할 소개",
                                                "temp/broken.png",
                                                null)));
        var saved = clubRepository.findById(created.clubId()).orElseThrow();

        assertThat(
                        java.util.List.of(
                                failure.getClass(),
                                saved.getName(),
                                saved.getDescription(),
                                saved.getImageFileName()))
                .containsExactly(
                        SemoException.ValidationException.class,
                        "사진 모임",
                        "기존 소개",
                        "semo/clubs/original.png");
    }

    @Test
    void updateClubSettings_regularMember_rejectsBeforeImageFinalization() {
        var created = createPhotoSettingsClub("temp/original.png");
        var member = clubMemberRepository.findAll().getFirst();

        member.updateRoleCode("MEMBER");
        clubMemberRepository.saveAndFlush(member);
        clearInvocations(imageFinalizeClient);

        Throwable failure =
                catchThrowable(
                        () ->
                                clubService.updateClubSettings(
                                        created.clubId(),
                                        "photo-owner",
                                        photoSettings("temp/new.png", null)));

        assertThat(
                        java.util.List.of(
                                failure.getClass(),
                                mockingDetails(imageFinalizeClient).getInvocations().size(),
                                clubRepository
                                        .findById(created.clubId())
                                        .orElseThrow()
                                        .getImageFileName()))
                .containsExactly(
                        SemoException.ForbiddenException.class, 0, "semo/clubs/original.png");
    }

    @Test
    void updateClubSettings_concurrentTextEdit_keepsNewImage() throws Exception {
        var created = createPhotoSettingsClub("temp/original.png");
        var finalizing = new java.util.concurrent.CountDownLatch(1);
        var releaseImage = new java.util.concurrent.CountDownLatch(1);
        when(imageFinalizeClient.finalizeImage("temp/new.png", "semo/clubs"))
                .thenAnswer(
                        invocation -> {
                            finalizing.countDown();

                            if (!releaseImage.await(5, java.util.concurrent.TimeUnit.SECONDS)) {
                                throw new IllegalStateException("Image test timed out");
                            }

                            return new ImageFinalizeClient.FinalizedImage(
                                    "semo/clubs/new.png", "new.png", null, null, false);
                        });

        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var imageWrite =
                    executor.submit(
                            () ->
                                    clubService.updateClubSettings(
                                            created.clubId(),
                                            "photo-owner",
                                            photoSettings("temp/new.png", null)));

            if (!finalizing.await(5, java.util.concurrent.TimeUnit.SECONDS)) {
                throw new IllegalStateException("Image write did not start");
            }

            var textWrite =
                    executor.submit(
                            () ->
                                    clubService.updateClubSettings(
                                            created.clubId(),
                                            "photo-owner",
                                            new UpdateClubSettingsRequest(
                                                    null,
                                                    null,
                                                    null,
                                                    null,
                                                    null,
                                                    null,
                                                    null,
                                                    null,
                                                    "동시 수정 이름",
                                                    null)));

            try {
                textWrite.get(200, java.util.concurrent.TimeUnit.MILLISECONDS);

                throw new IllegalStateException("Text write bypassed the club lock");
            } catch (java.util.concurrent.TimeoutException expected) {
                releaseImage.countDown();
            }

            imageWrite.get(5, java.util.concurrent.TimeUnit.SECONDS);
            textWrite.get(5, java.util.concurrent.TimeUnit.SECONDS);

            var saved = clubService.getMyClub(created.clubId(), "photo-owner");

            assertThat(java.util.List.of(saved.name(), saved.fileName()))
                    .containsExactly("동시 수정 이름", "semo/clubs/new.png");
        } finally {
            releaseImage.countDown();
        }
    }

    private ClubCreateResponse createPhotoSettingsClub(String fileName) {
        if (fileName != null) {
            stubImage(fileName, "semo/clubs/original.png");
        }

        return clubService.createClub(
                "photo-owner",
                "Owner",
                new CreateClubRequest("사진 모임", "기존 소개", "OTHER", "PUBLIC", "OPEN", fileName));
    }

    private void stubImage(String temporary, String finalized) {
        when(imageFinalizeClient.finalizeImage(temporary, "semo/clubs"))
                .thenReturn(
                        new ImageFinalizeClient.FinalizedImage(
                                finalized, "photo.png", null, null, false));
    }

    private UpdateClubSettingsRequest photoSettings(String fileName, Boolean removeImage) {
        return new UpdateClubSettingsRequest(
                null, null, null, null, null, null, null, null, null, null, fileName, removeImage);
    }

    @Test
    void updateClubSettings_participationInfo_persistsAndReturnsPublicGuidance() {
        var created = createPhotoSettingsClub(null);
        var info =
                new semo.back.service.feature.club.vo.ClubParticipationInfo(
                        " 초보 환영 ", "매주 토요일", "장소비 실비 정산");
        var saved =
                clubService.updateClubSettings(
                        created.clubId(),
                        "photo-owner",
                        informationSettings("함께 배우는 모임", info, null, null));
        var stored = clubRepository.findById(created.clubId()).orElseThrow();

        assertThat(
                        java.util.List.of(
                                saved.summary(),
                                stored.getTargetAudience(),
                                stored.getMeetingSchedule(),
                                stored.getFeeGuide()))
                .containsExactly("함께 배우는 모임", "초보 환영", "매주 토요일", "장소비 실비 정산");
    }

    @Test
    void updateClubSettings_partialGuidance_preservesOmittedFieldsAndClearsExplicitBlank() {
        var created = createPhotoSettingsClub(null);

        clubService.updateClubSettings(
                created.clubId(),
                "photo-owner",
                informationSettings(
                        "한 줄",
                        new semo.back.service.feature.club.vo.ClubParticipationInfo(
                                "초보", "토요일", "무료"),
                        null,
                        null));

        var saved =
                clubService.updateClubSettings(
                        created.clubId(),
                        "photo-owner",
                        informationSettings(
                                null,
                                new semo.back.service.feature.club.vo.ClubParticipationInfo(
                                        null, " ", null),
                                null,
                                null));

        assertThat(
                        java.util.Arrays.asList(
                                saved.summary(),
                                saved.participationInfo().targetAudience(),
                                saved.participationInfo().meetingSchedule(),
                                saved.participationInfo().feeGuide()))
                .containsExactly("한 줄", "초보", null, "무료");
    }

    @Test
    void updateClubSettings_blankSummary_clearsOnlySummary() {
        var created = createPhotoSettingsClub(null);
        var saved =
                clubService.updateClubSettings(
                        created.clubId(), "photo-owner", informationSettings("", null, null, null));

        assertThat(java.util.Arrays.asList(saved.summary(), saved.description()))
                .containsExactly(null, "기존 소개");
    }

    @Test
    void updateClubSettings_accessSettings_updatesWithoutChangingMembership() {
        var created = createPhotoSettingsClub(null);
        var saved =
                clubService.updateClubSettings(
                        created.clubId(),
                        "photo-owner",
                        informationSettings(null, null, "PRIVATE", "OPEN"));

        assertThat(
                        java.util.List.of(
                                saved.visibilityStatus(),
                                saved.membershipPolicy(),
                                saved.roleCode()))
                .containsExactly("PRIVATE", "OPEN", "OWNER");
    }

    @Test
    void updateClubSettings_invalidAccess_rejectsBeforeSavingIntroduction() {
        var created = createPhotoSettingsClub(null);

        assertThatThrownBy(
                        () ->
                                clubService.updateClubSettings(
                                        created.clubId(),
                                        "photo-owner",
                                        informationSettings("안 저장됨", null, " ", "ANYONE")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void updateClubSettings_oversizedGuidance_rejectsServiceCall() {
        var created = createPhotoSettingsClub(null);

        assertThatThrownBy(
                        () ->
                                clubService.updateClubSettings(
                                        created.clubId(),
                                        "photo-owner",
                                        informationSettings(
                                                null,
                                                new semo.back.service.feature.club.vo
                                                        .ClubParticipationInfo(
                                                        null, "가".repeat(201), null),
                                                null,
                                                null)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    private UpdateClubSettingsRequest informationSettings(
            String summary,
            semo.back.service.feature.club.vo.ClubParticipationInfo info,
            String visibility,
            String membership) {
        return new UpdateClubSettingsRequest(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                summary,
                info,
                visibility,
                membership);
    }

    @Test
    void updateClubSettings_retiredRegion_preservesLocationWhenEditingIntroduction() {
        var created = createPhotoSettingsClub(null);
        var existing = clubRepository.findById(created.clubId()).orElseThrow();

        // Model a club saved before the administrative reorganization.
        org.springframework.test.util.ReflectionTestUtils.setField(
                existing, "regionScope", "OFFLINE");
        org.springframework.test.util.ReflectionTestUtils.setField(
                existing, "regionDepth1Code", "28");
        org.springframework.test.util.ReflectionTestUtils.setField(
                existing, "regionDepth2Code", "28110");
        org.springframework.test.util.ReflectionTestUtils.setField(
                existing, "regionDepth1Name", "인천광역시");
        org.springframework.test.util.ReflectionTestUtils.setField(
                existing, "regionDepth2Name", "중구");
        clubRepository.saveAndFlush(existing);

        clubService.updateClubSettings(
                created.clubId(), "photo-owner", informationSettings("새 소개", null, null, null));

        var saved = clubService.getMyClub(created.clubId(), "photo-owner");

        assertThat(
                        java.util.List.of(
                                saved.summary(), saved.regionDepth2Code(), saved.regionLabel()))
                .containsExactly("새 소개", "28110", "인천광역시 중구");
    }

    @Test
    void updateClubSettings_introductionOnly_preservesExistingTagRow() {
        var created =
                clubService.createClub(
                        "tag-owner",
                        "Owner",
                        new CreateClubRequest("달리기", "소개", "RUNNING", "PUBLIC", "OPEN", null));
        var tagId =
                clubActivityTagRepository
                        .findByClubId(created.clubId())
                        .getFirst()
                        .getClubActivityTagId();

        clubService.updateClubSettings(
                created.clubId(),
                "tag-owner",
                new UpdateClubSettingsRequest(
                        null, null, null, null, null, null, null, null, "이름 변경", "소개 변경"));

        assertThat(
                        clubActivityTagRepository
                                .findByClubId(created.clubId())
                                .getFirst()
                                .getClubActivityTagId())
                .isEqualTo(tagId);
    }

    @Test
    void updateClubSettings_overlappingTags_preservesKeptRows() {
        var created =
                clubService.createClub(
                        "tag-owner",
                        "Owner",
                        new CreateClubRequest("달리기", "소개", "RUNNING", "PUBLIC", "OPEN", null));
        var tagId =
                clubActivityTagRepository
                        .findByClubId(created.clubId())
                        .getFirst()
                        .getClubActivityTagId();

        clubService.updateClubSettings(
                created.clubId(),
                "tag-owner",
                new UpdateClubSettingsRequest(
                        "SPORTS",
                        java.util.List.of("RUNNING", "HIKING"),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null));

        var rows = clubActivityTagRepository.findByClubId(created.clubId());

        assertThat(
                        java.util.List.of(
                                rows.size(),
                                rows.stream()
                                        .filter(tag -> tag.getTagKey().equals("RUNNING"))
                                        .findFirst()
                                        .orElseThrow()
                                        .getClubActivityTagId()))
                .containsExactly(2, tagId);
    }
}
