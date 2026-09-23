package semo.back.service.feature.appearance.biz;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.repository.ClubAppearanceRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.feature.appearance.vo.ClubAppearanceResponse;
import semo.back.service.feature.appearance.vo.UpdateClubAppearanceRequest;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class ClubAppearanceServiceTest {
    private static final String OWNER = "theme-owner";

    @Autowired private ClubAppearanceService service;
    @Autowired private ClubService clubs;
    @Autowired private ClubFeatureService features;
    @Autowired private ClubAppearanceRepository appearances;
    @Autowired private ClubMemberRepository members;
    @Autowired private FeatureCatalogRepository catalogs;
    private Long clubId;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalogs);
        clubId = createClub("테마 클럽");
    }

    private Long createClub(String name) {
        return clubs.createClub(
                        OWNER,
                        "테마 운영자",
                        new CreateClubRequest(name, null, "OTHER", "PUBLIC", "APPROVAL", null))
                .clubId();
    }

    static java.util.stream.Stream<String> themeKeys() {
        return ClubThemeCatalog.KEYS.stream();
    }

    @Test
    void get_untouchedClub_returnsDefaultWithoutWriting() {
        service.get(clubId, OWNER);

        assertThat(appearances.findById(clubId)).isEmpty();
    }

    @Test
    void get_untouchedClub_returnsRevisionZero() {
        assertThat(service.get(clubId, OWNER))
                .isEqualTo(new ClubAppearanceResponse("base-semo", 0));
    }

    @ParameterizedTest
    @MethodSource("themeKeys")
    void update_supportedTheme_persistsSelection(String key) {
        service.update(clubId, OWNER, new UpdateClubAppearanceRequest(key, 0L));

        assertThat(service.get(clubId, OWNER).themeKey()).isEqualTo(key);
    }

    @Test
    void update_unknownKey_rejectsArbitraryContent() {
        assertThatThrownBy(
                        () ->
                                service.update(
                                        clubId,
                                        OWNER,
                                        new UpdateClubAppearanceRequest("url(evil)", 0L)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void update_staleRevision_doesNotOverwrite() {
        service.update(clubId, OWNER, new UpdateClubAppearanceRequest("sports-court", 0L));

        assertThatThrownBy(
                        () ->
                                service.update(
                                        clubId,
                                        OWNER,
                                        new UpdateClubAppearanceRequest("base-pop", 0L)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void update_sameTheme_keepsRevision() {
        var saved = service.update(clubId, OWNER, new UpdateClubAppearanceRequest("base-pop", 0L));

        assertThat(
                        service.update(
                                clubId,
                                OWNER,
                                new UpdateClubAppearanceRequest("base-pop", saved.revision())))
                .isEqualTo(saved);
    }

    @Test
    void update_resetDefault_persistsNewRevision() {
        service.update(clubId, OWNER, new UpdateClubAppearanceRequest("base-pop", 0L));

        assertThat(service.update(clubId, OWNER, new UpdateClubAppearanceRequest("base-semo", 1L)))
                .isEqualTo(new ClubAppearanceResponse("base-semo", 2));
    }

    @Test
    void get_member_canReadSharedTheme() {
        members.findByClubIdAndMembershipStatusOrderByJoinedAtAscClubMemberIdAsc(clubId, "ACTIVE")
                .getFirst()
                .updateRoleCode("MEMBER");

        assertThat(service.get(clubId, OWNER).themeKey()).isEqualTo("base-semo");
    }

    @Test
    void update_member_cannotWrite() {
        members.findByClubIdAndMembershipStatusOrderByJoinedAtAscClubMemberIdAsc(clubId, "ACTIVE")
                .getFirst()
                .updateRoleCode("MEMBER");

        assertThatThrownBy(
                        () ->
                                service.update(
                                        clubId,
                                        OWNER,
                                        new UpdateClubAppearanceRequest("base-pop", 0L)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void get_outsider_cannotRead() {
        assertThatThrownBy(() -> service.get(clubId, "outsider"))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void update_oneClub_doesNotChangeAnother() {
        Long otherClubId = createClub("다른 클럽");

        service.update(clubId, OWNER, new UpdateClubAppearanceRequest("base-pop", 0L));

        assertThat(service.get(otherClubId, OWNER).themeKey()).isEqualTo("base-semo");
    }

    @Test
    void update_theme_preservesEnabledFeatures() {
        var before = features.getClubFeatures(clubId, OWNER);

        service.update(clubId, OWNER, new UpdateClubAppearanceRequest("base-pop", 0L));

        assertThat(features.getClubFeatures(clubId, OWNER)).isEqualTo(before);
    }
}
