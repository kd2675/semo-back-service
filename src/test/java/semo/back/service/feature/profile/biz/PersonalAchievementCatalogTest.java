package semo.back.service.feature.profile.biz;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Definition;

import static org.assertj.core.api.Assertions.assertThat;

class PersonalAchievementCatalogTest {
    static Stream<Definition> definitions() {
        return PersonalAchievementCatalog.DEFINITIONS.stream();
    }

    @Test
    void catalogue_currentFeatures_hasSixtyFourUniqueIds() {
        assertThat(PersonalAchievementCatalog.DEFINITIONS)
                .extracting(Definition::id)
                .hasSize(64)
                .doesNotHaveDuplicates();
    }

    @Test
    void catalogue_categories_hasThirteenActivityDirections() {
        assertThat(definitions().map(Definition::category).distinct()).hasSize(13);
    }

    @Test
    void catalogue_ids_fitExistingShowcaseStorage() {
        assertThat(PersonalAchievementCatalog.DEFINITIONS)
                .allMatch(d -> d.id().matches("[a-z0-9-]{1,60}"));
    }

    @Test
    void catalogue_originalAwards_preserveStoredIdsTypesThresholdsAndTiers() {
        assertThat(
                        definitions()
                                .limit(24)
                                .map(
                                        d ->
                                                d.id()
                                                        + ":"
                                                        + d.rewardType()
                                                        + ":"
                                                        + d.target()
                                                        + ":"
                                                        + d.tier())
                                .toList())
                .containsExactly(
                        "first-club:MEDAL:1:1",
                        "first-meeting:MEDAL:1:1",
                        "five-meetings:TROPHY:5:2",
                        "ten-meetings:TROPHY:10:3",
                        "twenty-meetings:CERTIFICATE:20:4",
                        "fifty-meetings:TROPHY:50:5",
                        "hundred-meetings:CERTIFICATE:100:6",
                        "three-active-months:MEDAL:3:1",
                        "six-active-months:TROPHY:6:2",
                        "twelve-active-months:CERTIFICATE:12:3",
                        "first-volunteer:MEDAL:60:1",
                        "five-volunteer-hours:TROPHY:300:2",
                        "ten-volunteer-hours:TROPHY:600:3",
                        "twenty-volunteer-hours:CERTIFICATE:1200:4",
                        "fifty-volunteer-hours:TROPHY:3000:5",
                        "hundred-volunteer-hours:CERTIFICATE:6000:6",
                        "first-recognition:MEDAL:1:1",
                        "three-recognitions:TROPHY:3:2",
                        "five-recognitions:TROPHY:5:3",
                        "ten-recognitions:CERTIFICATE:10:4",
                        "first-contribution:MEDAL:1:1",
                        "five-contributions:TROPHY:5:2",
                        "ten-contributions:TROPHY:10:3",
                        "thirty-contributions:CERTIFICATE:30:4");
    }

    @ParameterizedTest
    @MethodSource("definitions")
    void achievement_beforeThreshold_isNotEarned(Definition definition) {
        assertThat(definition.evaluate(definition.target() - 1).achieved()).isFalse();
    }

    @ParameterizedTest
    @MethodSource("definitions")
    void achievement_atThreshold_isEarned(Definition definition) {
        assertThat(definition.evaluate(definition.target()).achieved()).isTrue();
    }

    @Test
    void achievement_negativeSource_isClampedWithoutAward() {
        var row = PersonalAchievementCatalog.DEFINITIONS.getFirst().evaluate(-1);

        assertThat(List.of(row.current(), row.achieved())).containsExactly(0L, false);
    }
}
