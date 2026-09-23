package semo.back.service.feature.club.act;

import auth.common.core.context.UserContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ClubFeatureRepository;
import semo.back.service.database.pub.repository.ClubEventParticipantRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteOptionRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteSelectionRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.club.vo.ClubProfileResponse;
import semo.back.service.feature.club.vo.ClubCreateResponse;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.club.vo.MyClubSummaryResponse;
import semo.back.service.feature.club.vo.UpdateClubSettingsRequest;
import semo.back.service.feature.club.vo.UpdateClubProfileRequest;

import web.common.core.response.base.dto.ResponseDataDTO;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ClubControllerTest {

    @Autowired private ClubController clubController;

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
    void createClubCreatesClubForAuthenticatedUser() {
        UserContext userContext =
                UserContext.builder()
                        .userKey("user-club-002")
                        .userName("Admin User")
                        .role("USER")
                        .build();

        ResponseDataDTO<ClubCreateResponse> response =
                clubController.createClub(
                        new CreateClubRequest(
                                "Semo Running",
                                "러닝 크루를 위한 소개입니다.",
                                "RUNNING",
                                "PRIVATE",
                                "OPEN",
                                null),
                        userContext);

        assertThat(response.getData()).isNotNull();
        assertThat(response.getData().name()).isEqualTo("Semo Running");
        assertThat(response.getData().visibilityStatus()).isEqualTo("PRIVATE");
        assertThat(response.getData().membershipPolicy()).isEqualTo("OPEN");
        assertThat(clubRepository.count()).isOne();
        assertThat(clubMemberRepository.count()).isOne();
    }

    @Test
    void createClubRejectsAnonymousRequest() {
        assertThatThrownBy(
                        () ->
                                clubController.createClub(
                                        new CreateClubRequest(
                                                "Semo Club",
                                                null,
                                                "OTHER",
                                                "PUBLIC",
                                                "APPROVAL",
                                                null),
                                        UserContext.builder().build()))
                .isInstanceOf(SemoException.UnauthorizedException.class)
                .hasMessage("Login required");
    }

    @Test
    void getMyClubsReturnsCreatedClubForAuthenticatedUser() {
        UserContext userContext =
                UserContext.builder()
                        .userKey("user-club-004")
                        .userName("Owner User")
                        .role("USER")
                        .build();

        clubController.createClub(
                new CreateClubRequest(
                        "Semo Cycle", "사이클 모임입니다.", "CYCLING", "PUBLIC", "OPEN", null),
                userContext);

        ResponseDataDTO<List<MyClubSummaryResponse>> response =
                clubController.getMyClubs(userContext);

        assertThat(response.getData()).hasSize(1);
        assertThat(response.getData().getFirst().name()).isEqualTo("Semo Cycle");
    }

    @Test
    void getMyClubReturnsClubForAuthenticatedMember() {
        UserContext userContext =
                UserContext.builder()
                        .userKey("user-club-006")
                        .userName("Owner User")
                        .role("USER")
                        .build();

        ResponseDataDTO<ClubCreateResponse> created =
                clubController.createClub(
                        new CreateClubRequest(
                                "Semo Trail", "트레일 러닝", "RUNNING", "PUBLIC", "APPROVAL", null),
                        userContext);

        ResponseDataDTO<MyClubSummaryResponse> response =
                clubController.getMyClub(created.getData().clubId(), userContext);

        assertThat(response.getData()).isNotNull();
        assertThat(response.getData().clubId()).isEqualTo(created.getData().clubId());
        assertThat(response.getData().name()).isEqualTo("Semo Trail");
    }

    @Test
    void getClubProfileReturnsAppAndClubProfileSections() {
        UserContext userContext =
                UserContext.builder()
                        .userKey("user-club-008")
                        .userName("Club Profile User")
                        .role("USER")
                        .build();

        ResponseDataDTO<ClubCreateResponse> created =
                clubController.createClub(
                        new CreateClubRequest(
                                "Semo Profile Club",
                                "프로필 분리 테스트",
                                "OTHER",
                                "PUBLIC",
                                "APPROVAL",
                                null),
                        userContext);

        ResponseDataDTO<ClubProfileResponse> response =
                clubController.getClubProfile(created.getData().clubId(), userContext);

        assertThat(response.getData()).isNotNull();
        assertThat(response.getData().appProfile().displayName()).isEqualTo("Club Profile User");
        assertThat(response.getData().clubProfile().displayName()).isEqualTo("Club Profile User");
        assertThat(response.getData().clubProfile().roleCode()).isEqualTo("OWNER");
    }

    @Test
    void updateClubProfileRemovesAvatarForAuthenticatedUser() {
        UserContext userContext =
                UserContext.builder()
                        .userKey("user-club-010")
                        .userName("Avatar User")
                        .role("USER")
                        .build();

        ResponseDataDTO<ClubCreateResponse> created =
                clubController.createClub(
                        new CreateClubRequest(
                                "Semo Avatar Club",
                                "프로필 사진 수정 테스트",
                                "OTHER",
                                "PUBLIC",
                                "APPROVAL",
                                null),
                        userContext);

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

        ResponseDataDTO<ClubProfileResponse> response =
                clubController.updateClubProfile(
                        created.getData().clubId(),
                        new UpdateClubProfileRequest(null, null, true),
                        userContext);

        assertThat(response.getData()).isNotNull();
        assertThat(response.getData().clubProfile().avatarFileName()).isNull();
        assertThat(response.getData().clubProfile().avatarImageUrl()).isNull();
    }

    @Test
    void updateClubProfileChangesNicknameForAuthenticatedUser() {
        UserContext userContext =
                UserContext.builder()
                        .userKey("user-club-012")
                        .userName("Nickname User")
                        .role("USER")
                        .build();

        ResponseDataDTO<ClubCreateResponse> created =
                clubController.createClub(
                        new CreateClubRequest(
                                "Semo Nickname Club",
                                "닉네임 수정 테스트",
                                "OTHER",
                                "PUBLIC",
                                "APPROVAL",
                                null),
                        userContext);

        ResponseDataDTO<ClubProfileResponse> response =
                clubController.updateClubProfile(
                        created.getData().clubId(),
                        new UpdateClubProfileRequest("러닝캡틴", null, false),
                        userContext);

        assertThat(response.getData()).isNotNull();
        assertThat(response.getData().clubProfile().displayName()).isEqualTo("러닝캡틴");
    }

    @Test
    void updateClubSettingsChangesRegionForAdmin() {
        UserContext userContext =
                UserContext.builder()
                        .userKey("user-club-014")
                        .userName("Region Admin")
                        .role("USER")
                        .build();

        ResponseDataDTO<ClubCreateResponse> created =
                clubController.createClub(
                        new CreateClubRequest(
                                "Semo Region Club",
                                "지역 수정 테스트",
                                "OTHER",
                                "PUBLIC",
                                "APPROVAL",
                                null),
                        userContext);

        ResponseDataDTO<MyClubSummaryResponse> response =
                clubController.updateClubSettings(
                        created.getData().clubId(),
                        new UpdateClubSettingsRequest(
                                "SPORTS",
                                java.util.List.of("RUNNING"),
                                "LOCAL",
                                "OFFLINE",
                                "11",
                                "11710",
                                null,
                                null),
                        userContext);

        assertThat(response.getData()).isNotNull();
        assertThat(response.getData().activityCategory()).isEqualTo("SPORTS");
        assertThat(response.getData().activityTags()).containsExactly("RUNNING");
        assertThat(response.getData().affiliationType()).isEqualTo("LOCAL");
        assertThat(response.getData().regionDepth1Code()).isEqualTo("11");
        assertThat(response.getData().regionDepth2Code()).isEqualTo("11710");
        assertThat(response.getData().regionLabel()).isEqualTo("서울특별시 송파구");
    }
}
