package semo.back.service.feature.club.biz;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubAppearance;
import semo.back.service.database.pub.repository.ClubAppearanceRepository;
import semo.back.service.database.pub.repository.ClubGrowthCoreRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.feature.appearance.biz.ClubAppearanceService;
import semo.back.service.feature.appearance.vo.ClubAppearanceResponse;
import semo.back.service.feature.appearance.vo.UpdateClubAppearanceRequest;
import semo.back.service.feature.club.vo.CreateClubRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_creation_appearance;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_creation_appearance;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClubCreationAppearanceTest {
    private static final String OWNER = "creation-theme-owner";

    @Autowired private ClubService clubs;
    @Autowired private ClubAppearanceService appearanceService;
    @Autowired private ClubRepository clubRepository;
    @Autowired private semo.back.service.database.pub.repository.ClubPublicNumberRepository numbers;
    @Autowired private ClubMemberRepository members;
    @Autowired private ClubProfileRepository profiles;
    @Autowired private ClubGrowthCoreRepository growth;
    @MockitoSpyBean private ClubAppearanceRepository appearances;

    @AfterEach
    void cleanCreatedClubs() {
        numbers.deleteAll();
        appearances.deleteAll();
        growth.deleteAll();
        profiles.deleteAll();
        members.deleteAll();
        clubRepository.deleteAll();
    }

    private CreateClubRequest request(String themeKey) {
        return new CreateClubRequest(
                "테마와 함께 시작",
                null,
                "OTHER",
                null,
                null,
                null,
                "PUBLIC",
                "APPROVAL",
                null,
                null,
                null,
                null,
                null,
                null,
                themeKey);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "base-semo",
                "base-paper",
                "base-pop",
                "base-garden",
                "base-night",
                "sports-center"
            })
    void createClub_initialTheme_matchesPersistedMemberView(String key) {
        var created = clubs.createClub(OWNER, "운영자", request(key));

        assertThat(appearanceService.get(created.clubId(), OWNER))
                .isEqualTo(
                        new ClubAppearanceResponse(
                                key == null ? "base-semo" : key,
                                key == null || key.equals("base-semo") ? 0 : 1));
    }

    @Test
    void createClub_response_containsCommittedAppearance() {
        var created = clubs.createClub(OWNER, "운영자", request("base-garden"));

        assertThat(created.appearance()).isEqualTo(appearanceService.get(created.clubId(), OWNER));
    }

    @Test
    void createClub_success_assignsPersistedSixteenDigitNumber() {
        var created = clubs.createClub(OWNER, "운영자", request(null));

        assertThat(numbers.findById(created.clubId()).orElseThrow().getPublicNumber())
                .matches("[0-9]{16}");
    }

    @Test
    void createClub_default_doesNotInsertAppearance() {
        clubs.createClub(OWNER, "운영자", request(null));

        assertThat(appearances.count()).isZero();
    }

    @Test
    void updateTheme_afterCreation_usesReturnedRevision() {
        var created = clubs.createClub(OWNER, "운영자", request("base-garden"));

        assertThat(
                        appearanceService.update(
                                created.clubId(),
                                OWNER,
                                new UpdateClubAppearanceRequest(
                                        "base-night", created.appearance().revision())))
                .isEqualTo(new ClubAppearanceResponse("base-night", 2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "retired-theme", "url(evil)"})
    void createClub_unavailableTheme_rejectsBeforeCreation(String key) {
        assertThatThrownBy(() -> clubs.createClub(OWNER, "운영자", request(key)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void createClub_themePersistenceFails_rollsBackClubAndOwner() {
        doThrow(new IllegalStateException("fixture appearance write failure"))
                .when(appearances)
                .saveAndFlush(any(ClubAppearance.class));

        try {
            clubs.createClub(OWNER, "운영자", request("base-garden"));

            throw new AssertionError("Expected the appearance write to fail");
        } catch (IllegalStateException expected) {
            assertThat(
                            Map.of(
                                    "clubs",
                                    clubRepository.count(),
                                    "members",
                                    members.count(),
                                    "profiles",
                                    profiles.count(),
                                    "growth",
                                    growth.count(),
                                    "appearance",
                                    appearances.count(),
                                    "numbers",
                                    numbers.count()))
                    .allSatisfy((table, count) -> assertThat(count).as(table).isZero());
        }
    }
}
