package semo.back.service.feature.manitto.biz;

import java.security.SecureRandom;
import java.util.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.manitto.vo.ManittoDtos.Pair;

/** Randomized augmenting paths find a complete matching whenever one exists. */
final class ManittoMatcher {
    private static final SecureRandom RANDOM = new SecureRandom();

    private ManittoMatcher() {}

    static Map<Long, Long> match(List<Long> profiles, List<Pair> exclusions) {
        if (profiles.size() < 2
                || profiles.size() > 100
                || new HashSet<>(profiles).size() != profiles.size()) {
            throw new SemoException.ValidationException("배정에는 서로 다른 참가자 2~100명이 필요합니다.");
        }

        Map<Long, Set<Long>> blocked = new HashMap<>();

        for (var pair : exclusions) {
            blocked.computeIfAbsent(pair.firstProfileId(), k -> new HashSet<>())
                    .add(pair.secondProfileId());
            blocked.computeIfAbsent(pair.secondProfileId(), k -> new HashSet<>())
                    .add(pair.firstProfileId());
        }

        Map<Long, List<Long>> candidates = new HashMap<>();

        for (Long giver : profiles) {
            var choices =
                    new ArrayList<>(
                            profiles.stream()
                                    .filter(
                                            p ->
                                                    !p.equals(giver)
                                                            && !blocked.getOrDefault(
                                                                            giver, Set.of())
                                                                    .contains(p))
                                    .toList());

            Collections.shuffle(choices, RANDOM);
            candidates.put(giver, choices);
        }

        var order = new ArrayList<>(profiles);

        Collections.shuffle(order, RANDOM);

        Map<Long, Long> receiverToGiver = new HashMap<>();

        for (Long giver : order) {
            if (!augment(giver, candidates, receiverToGiver, new HashSet<>())) {
                throw new SemoException.ConflictException(
                        "제외 조건으로 전원을 배정할 수 없습니다. 조건을 줄이거나 참가자를 추가해주세요. 배정 결과는 저장되지 않았습니다.");
            }
        }

        Map<Long, Long> result = new HashMap<>();

        receiverToGiver.forEach((receiver, giver) -> result.put(giver, receiver));

        return result;
    }

    private static boolean augment(
            Long giver,
            Map<Long, List<Long>> candidates,
            Map<Long, Long> assigned,
            Set<Long> visited) {
        for (Long receiver : candidates.get(giver)) {
            if (!visited.add(receiver)) {
                continue;
            }

            Long prior = assigned.get(receiver);

            if (prior == null || augment(prior, candidates, assigned, visited)) {
                assigned.put(receiver, giver);

                return true;
            }
        }

        return false;
    }
}
