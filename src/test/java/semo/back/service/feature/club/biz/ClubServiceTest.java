package semo.back.service.feature.club.biz;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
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

import semo.back.service.common.exception.SemoException;

@SpringBootTest
@ActiveProfiles("test")
class ClubServiceTest {

    @Autowired
    private ClubService clubService;

    @Autowired
    private ClubRepository clubRepository;

    @Autowired
    private ClubGrowthCoreRepository clubGrowthCoreRepository;

    @Autowired
    private ClubMemberRepository clubMemberRepository;

    @Autowired
    private ClubProfileRepository clubProfileRepository;

    @Autowired
    private ClubFeatureRepository clubFeatureRepository;

    @Autowired
    private ClubEventParticipantRepository clubEventParticipantRepository;

    @Autowired
    private ProfileUserRepository profileUserRepository;

    @Autowired
    private ClubScheduleEventRepository clubScheduleEventRepository;

    @Autowired
    private ClubScheduleVoteOptionRepository clubScheduleVoteOptionRepository;

    @Autowired
    private ClubScheduleVoteRepository clubScheduleVoteRepository;

    @Autowired
    private ClubScheduleVoteSelectionRepository clubScheduleVoteSelectionRepository;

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
        ClubCreateResponse response = clubService.createClub(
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
                        null
                )
        );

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
        assertThat(clubMemberRepository.findByClubIdAndProfileId(
                response.clubId(),
                profileUserRepository.findByUserKey("user-club-001").orElseThrow().getProfileId()
        )).isPresent();
    }

    @Test
    void getMyClubsReturnsActiveMemberships() {
        clubService.createClub(
                "user-club-003",
                "Club Owner",
                new CreateClubRequest(
                        "Semo Hiking",
                        "등산 모임입니다.",
                        "HIKING",
                        "PUBLIC",
                        "APPROVAL",
                        null
                )
        );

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
        ClubCreateResponse created = clubService.createClub(
                "user-club-005",
                "Club Owner",
                new CreateClubRequest(
                        "Semo Tennis Crew",
                        "테니스 모임입니다.",
                        "TENNIS",
                        "PUBLIC",
                        "APPROVAL",
                        null
                )
        );

        MyClubSummaryResponse club = clubService.getMyClub(created.clubId(), "user-club-005");

        assertThat(club.clubId()).isEqualTo(created.clubId());
        assertThat(club.name()).isEqualTo("Semo Tennis Crew");
    }

    @Test
    void getClubProfileReturnsSeparatedAppAndClubProfiles() {
        ClubCreateResponse created = clubService.createClub(
                "user-club-007",
                "Profile Owner",
                new CreateClubRequest(
                        "Semo Club Profile",
                        "클럽 프로필 테스트",
                        "OTHER",
                        "PUBLIC",
                        "APPROVAL",
                        null
                )
        );

        ClubProfileResponse response = clubService.getClubProfile(created.clubId(), "user-club-007");

        assertThat(response.appProfile().displayName()).isEqualTo("Profile Owner");
        assertThat(response.clubProfile().displayName()).isEqualTo("Profile Owner");
        assertThat(response.clubProfile().roleCode()).isEqualTo("OWNER");
        assertThat(response.clubProfile().joinedLabel()).isNotBlank();
    }

    @Test
    void updateClubProfileCanRemoveAvatar() {
        ClubCreateResponse created = clubService.createClub(
                "user-club-009",
                "Avatar Owner",
                new CreateClubRequest(
                        "Semo Avatar Club",
                        "아바타 제거 테스트",
                        "OTHER",
                        "PUBLIC",
                        "APPROVAL",
                        null
                )
        );

        ClubProfile current = clubProfileRepository.findAll().getFirst();
        clubProfileRepository.save(ClubProfile.builder()
                .clubProfileId(current.getClubProfileId())
                .clubMemberId(current.getClubMemberId())
                .displayName(current.getDisplayName())
                .tagline(current.getTagline())
                .introText(current.getIntroText())
                .avatarFileName("semo/club-profiles/existing-avatar.png")
                .build());

        ClubProfileResponse response = clubService.updateClubProfile(
                created.clubId(),
                "user-club-009",
                new UpdateClubProfileRequest(null, null, true)
        );

        assertThat(response.clubProfile().avatarFileName()).isNull();
        assertThat(response.clubProfile().avatarImageUrl()).isNull();
        assertThat(clubProfileRepository.findAll().getFirst().getAvatarFileName()).isNull();
    }

    @Test
    void updateClubProfileCanChangeDisplayName() {
        ClubCreateResponse created = clubService.createClub(
                "user-club-011",
                "Nickname Owner",
                new CreateClubRequest(
                        "Semo Nickname Club",
                        "닉네임 변경 테스트",
                        "OTHER",
                        "PUBLIC",
                        "APPROVAL",
                        null
                )
        );

        ClubProfileResponse response = clubService.updateClubProfile(
                created.clubId(),
                "user-club-011",
                new UpdateClubProfileRequest("테니스왕", null, false)
        );

        assertThat(response.clubProfile().displayName()).isEqualTo("테니스왕");
        assertThat(clubProfileRepository.findAll().getFirst().getDisplayName()).isEqualTo("테니스왕");
    }

    @Test
    void updateClubSettingsCanChangeRegion() {
        ClubCreateResponse created = clubService.createClub(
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
                        null
                )
        );

        MyClubSummaryResponse response = clubService.updateClubSettings(
                created.clubId(),
                "user-club-013",
                new UpdateClubSettingsRequest("CULTURE", java.util.List.of("READING"), "LOCAL", "OFFLINE", "26", "26350", null, null)
        );

        assertThat(response.activityCategory()).isEqualTo("CULTURE");
        assertThat(response.activityTags()).containsExactly("READING");
        assertThat(response.affiliationType()).isEqualTo("LOCAL");
        assertThat(response.regionScope()).isEqualTo("OFFLINE");
        assertThat(response.regionDepth1Code()).isEqualTo("26");
        assertThat(response.regionDepth2Code()).isEqualTo("26350");
        assertThat(response.regionDepth1Name()).isEqualTo("부산광역시");
        assertThat(response.regionDepth2Name()).isEqualTo("해운대구");
        assertThat(response.regionLabel()).isEqualTo("부산광역시 해운대구");
        assertThat(clubRepository.findById(created.clubId()).orElseThrow().getRegionLabel()).isEqualTo("부산광역시 해운대구");
    }
    @Test
    void updateClubSettings_nameAndIntroduction_persistsWithoutResettingRegion() {
        var created = clubService.createClub("settings-owner", "Owner", new CreateClubRequest(
                "원래 이름", "원래 소개", "OTHER", "PUBLIC", "APPROVAL", "OFFLINE", "부산광역시", "해운대구", null));
        clubService.updateClubSettings(created.clubId(), "settings-owner", new UpdateClubSettingsRequest(
                null, null, null, null, null, null, null, null, "  새 이름  ", "새 소개"));
        var saved = clubRepository.findById(created.clubId()).orElseThrow();
        assertThat(java.util.List.of(saved.getName(), saved.getDescription(), saved.getSummary(), saved.getRegionLabel()))
                .containsExactly("새 이름", "새 소개", "새 소개", "부산광역시 해운대구");
    }

    @Test
    void updateClubSettings_blankName_rejectsWrite() {
        var created = clubService.createClub("settings-owner", "Owner", new CreateClubRequest(
                "원래 이름", null, "OTHER", "PUBLIC", "OPEN", null));
        assertThatThrownBy(() -> clubService.updateClubSettings(created.clubId(), "settings-owner", new UpdateClubSettingsRequest(
                null, null, null, null, null, null, null, null, "   ", null)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void updateClubSettings_emptyIntroduction_clearsDescriptionAndSummary() {
        var created = clubService.createClub("settings-owner", "Owner", new CreateClubRequest(
                "원래 이름", "지울 소개", "OTHER", "PUBLIC", "OPEN", null));
        clubService.updateClubSettings(created.clubId(), "settings-owner", new UpdateClubSettingsRequest(
                null, null, null, null, null, null, null, null, null, ""));
        var saved = clubRepository.findById(created.clubId()).orElseThrow();
        assertThat(java.util.Arrays.asList(saved.getDescription(), saved.getSummary())).containsExactly(null, null);
    }

}
