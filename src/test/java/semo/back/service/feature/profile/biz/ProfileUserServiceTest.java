package semo.back.service.feature.profile.biz;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.profile.vo.ProfileSummaryResponse;
import semo.back.service.feature.profile.vo.ActivityRegion;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ProfileUserServiceTest {

    @Autowired private ProfileUserService profileUserService;

    @Autowired private ProfileUserRepository profileUserRepository;

    @BeforeEach
    void setUp() {
        profileUserRepository.deleteAll();
    }

    @Test
    void initializeProfileCreatesProfileOnlyOnce() {
        ProfileSummaryResponse first =
                profileUserService.initializeProfile("user-001", "Semo User");
        ProfileSummaryResponse second =
                profileUserService.initializeProfile("user-001", "Changed Name");

        assertThat(profileUserRepository.count()).isOne();
        assertThat(second.profileId()).isEqualTo(first.profileId());
        assertThat(second.displayName()).isEqualTo("Semo User");
        assertThat(second.tagline()).isEqualTo("새로운 모임을 시작할 준비가 된 멤버");
        assertThat(second.profileColor()).isNotBlank();
    }

    @Test
    void initializeProfile_newUser_leavesActivityRegionUnset() {
        assertThat(profileUserService.initializeProfile("new-region-user", "새 멤버").activityRegion())
                .isNull();
    }

    @Test
    void initializeProfile_returningUser_preservesActivityRegion() {
        profileUserService.initializeProfile("saved-region-user", "멤버");
        profileUserService.updateActivityRegion(
                "saved-region-user", new ActivityRegion("OFFLINE", "11", "11110"));

        assertThat(
                        profileUserService
                                .initializeProfile("saved-region-user", "다른 이름")
                                .activityRegionLabel())
                .isEqualTo("서울특별시 종로구");
    }

    @Test
    void getProfileSummaryReturnsInitializedProfile() {
        profileUserService.initializeProfile("user-002", "Profile Owner");

        ProfileSummaryResponse summary = profileUserService.getProfileSummary("user-002");

        assertThat(summary.userKey()).isEqualTo("user-002");
        assertThat(summary.displayName()).isEqualTo("Profile Owner");
    }
}
