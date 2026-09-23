package semo.back.service.feature.manitto.biz;

import java.util.*;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.manitto.vo.ManittoDtos.Pair;

import static org.assertj.core.api.Assertions.*;

class ManittoMatcherTest {
    @Test
    void matching_allFourPersonExclusionGraphs_agreesWithExhaustiveSearch() {
        var ids = List.of(1L, 2L, 3L, 4L);
        var allPairs = new ArrayList<Pair>();

        for (int i = 0; i < 4; i++) {
            for (int j = i + 1; j < 4; j++) {
                allPairs.add(new Pair(ids.get(i), ids.get(j)));
            }
        }

        for (int mask = 0; mask < (1 << allPairs.size()); mask++) {
            var exclusions = new ArrayList<Pair>();

            for (int i = 0; i < allPairs.size(); i++) {
                if ((mask & (1 << i)) != 0) {
                    exclusions.add(allPairs.get(i));
                }
            }

            if (possible(ids, exclusions, 0, new HashSet<>())) {
                for (int attempt = 0; attempt < 10; attempt++) {
                    var result = ManittoMatcher.match(ids, exclusions);

                    assertThat(result.values())
                            .as("all receivers, mask=%s", mask)
                            .containsExactlyInAnyOrderElementsOf(ids);

                    result.forEach(
                            (giver, receiver) ->
                                    assertThat(allowed(giver, receiver, exclusions)).isTrue());
                }
            } else {
                assertThatThrownBy(() -> ManittoMatcher.match(ids, exclusions))
                        .isInstanceOf(SemoException.ConflictException.class);
            }
        }
    }

    @Test
    void matching_oneHundredPeople_completesWithoutDuplicates() {
        var ids = LongStream.rangeClosed(1, 100).boxed().toList();

        assertThat(ManittoMatcher.match(ids, List.of()).values())
                .containsExactlyInAnyOrderElementsOf(ids);
    }

    @Test
    void matching_duplicateParticipant_rejected() {
        assertThatThrownBy(() -> ManittoMatcher.match(List.of(1L, 1L), List.of()))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void matching_twoPeople_assignsEachOther() {
        assertThat(ManittoMatcher.match(List.of(1L, 2L), List.of()))
                .isEqualTo(Map.of(1L, 2L, 2L, 1L));
    }

    private boolean possible(List<Long> ids, List<Pair> exclusions, int index, Set<Long> used) {
        if (index == ids.size()) {
            return true;
        }

        for (Long receiver : ids) {
            if (!used.contains(receiver) && allowed(ids.get(index), receiver, exclusions)) {
                used.add(receiver);

                if (possible(ids, exclusions, index + 1, used)) {
                    return true;
                }

                used.remove(receiver);
            }
        }

        return false;
    }

    private boolean allowed(Long a, Long b, List<Pair> exclusions) {
        return !a.equals(b)
                && exclusions.stream()
                        .noneMatch(
                                p ->
                                        (p.firstProfileId().equals(a)
                                                        && p.secondProfileId().equals(b))
                                                || (p.firstProfileId().equals(b)
                                                        && p.secondProfileId().equals(a)));
    }
}
