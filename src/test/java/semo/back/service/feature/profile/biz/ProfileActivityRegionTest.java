package semo.back.service.feature.profile.biz;

import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.profile.vo.ActivityRegion;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.UpdateProfile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class ProfileActivityRegionTest {
    @Autowired ProfileUserService profiles;
    @Autowired ProfileUserRepository repository;

    @PersistenceContext(unitName = "pubEntityManager")
    EntityManager entityManager;

    String userKey;

    @BeforeEach
    void setUp() {
        userKey = "region-" + UUID.randomUUID();
        repository.saveAndFlush(
                ProfileUser.builder().userKey(userKey).displayName("활동 멤버").build());
    }

    @Test
    void updateRegion_validDistrict_persistsCanonicalRegion() {
        profiles.updateActivityRegion(userKey, new ActivityRegion("offline", "11", "11110"));
        entityManager.flush();
        entityManager.clear();

        assertThat(profiles.getProfileSummary(userKey).activityRegionLabel())
                .isEqualTo("서울특별시 종로구");
    }

    @Test
    void updateRegion_provinceOnly_acceptsProvinceWideActivity() {
        assertThat(
                        profiles.updateActivityRegion(
                                        userKey, new ActivityRegion("OFFLINE", "11", null))
                                .activityRegionLabel())
                .isEqualTo("서울특별시");
    }

    @ParameterizedTest
    @CsvSource({"ONLINE,온라인", "NATIONWIDE,전국"})
    void updateRegion_nonLocal_clearsPreviousDistrict(String scope, String label) {
        profiles.updateActivityRegion(userKey, new ActivityRegion("OFFLINE", "11", "11110"));

        var result = profiles.updateActivityRegion(userKey, new ActivityRegion(scope, null, null));

        assertThat(result.activityRegion()).isEqualTo(new ActivityRegion(scope, null, null));
    }

    @ParameterizedTest
    @CsvSource({
        "OFFLINE,26,11110",
        "OFFLINE,,11110",
        "OFFLINE,99,",
        "ONLINE,11,",
        "NATIONWIDE,11,",
        ",11,",
        "UNKNOWN,,"
    })
    void updateRegion_invalidCombination_rejectsWithoutChangingSavedRegion(
            String scope, String province, String district) {
        profiles.updateActivityRegion(userKey, new ActivityRegion("ONLINE", null, null));

        assertThatThrownBy(
                        () ->
                                profiles.updateActivityRegion(
                                        userKey, new ActivityRegion(scope, province, district)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void updateRegion_clear_returnsUnsetAfterReload() {
        profiles.updateActivityRegion(userKey, new ActivityRegion("OFFLINE", "11", "11110"));
        profiles.updateActivityRegion(userKey, new ActivityRegion(null, null, null));
        entityManager.flush();
        entityManager.clear();

        assertThat(profiles.getProfileSummary(userKey).activityRegion()).isNull();
    }

    @Test
    void updateProfile_nameOnly_preservesRegion() {
        profiles.updateActivityRegion(userKey, new ActivityRegion("OFFLINE", "11", "11110"));

        assertThat(
                        profiles.updateProfile(userKey, new UpdateProfile("새 이름", "소개"))
                                .activityRegionLabel())
                .isEqualTo("서울특별시 종로구");
    }

    @Test
    void updateRegion_otherAccount_doesNotChangeItsRegion() {
        String other = "other-" + UUID.randomUUID();

        repository.saveAndFlush(ProfileUser.builder().userKey(other).displayName("다른 멤버").build());
        profiles.updateActivityRegion(userKey, new ActivityRegion("OFFLINE", "11", "11110"));

        assertThat(profiles.getProfileSummary(other).activityRegion()).isNull();
    }
}
