package semo.back.service.feature.profile.biz;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import semo.back.service.database.pub.entity.PersonalAchievement;
import semo.back.service.database.pub.repository.PersonalAchievementRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", isolation = Isolation.READ_COMMITTED)
public class PersonalAchievementAwardService {
    private static final int BATCH_SIZE = 100;

    private final ProfileUserRepository profiles;
    private final PersonalAchievementRepository awards;
    private final PersonalAchievementProgressService progress;

    /**
     * 성취 자격을 계산할 계정들을 일관된 순서로 잠근다.
     *
     * 처리 규칙: 중복 계정 ID를 제거하고 정렬한 뒤 배치 잠금을 수행하며 읽기 전용 트랜잭션에서는 실행을 거절한다.
     *
     * 주의: 자격 조회 전에 호출하고 활동·획득 원장 커밋까지 잠금을 유지해야 한다.
     */
    public List<Long> lockOwners(Collection<Long> profileIds) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException(
                    "Personal achievement capture requires a writable transaction");
        }

        var ordered = profileIds.stream().distinct().sorted().toList();
        var existing = new ArrayList<Long>();

        for (int from = 0; from < ordered.size(); from += BATCH_SIZE) {
            profiles.lockAchievementOwners(
                            ordered.subList(from, Math.min(from + BATCH_SIZE, ordered.size())))
                    .forEach(p -> existing.add(p.getProfileId()));
        }

        return existing;
    }

    /**
     * 잠긴 계정의 활동 지표로 새로 충족한 성취를 영구 원장에 저장한다.
     *
     * 처리 규칙: 필요 지표만 집계하고 이미 획득한 계정·성취 조합은 제외하며 획득 당시 기준과 값을 보존한다.
     *
     * 주의: 호출자가 계정 잠금을 보유해야 하며 원본 활동과 획득 기록이 함께 커밋되어야 한다.
     */
    public Map<Long, EnumMap<Metric, Long>> captureLocked(List<Long> owners, Set<Metric> metrics) {
        var result = new LinkedHashMap<Long, EnumMap<Metric, Long>>();
        var now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));

        for (int from = 0; from < owners.size(); from += BATCH_SIZE) {
            var batch = owners.subList(from, Math.min(from + BATCH_SIZE, owners.size()));
            var values = progress.load(batch, metrics, now);
            var existing = new HashSet<String>();

            awards.findByProfileIdIn(batch)
                    .forEach(a -> existing.add(a.getProfileId() + ":" + a.getChallengeId()));

            var earned = new ArrayList<PersonalAchievement>();

            values.forEach(
                    (profileId, counts) ->
                            PersonalAchievementCatalog.DEFINITIONS.stream()
                                    .filter(d -> metrics.contains(d.metric()))
                                    .filter(d -> counts.getOrDefault(d.metric(), 0L) >= d.target())
                                    .filter(d -> !existing.contains(profileId + ":" + d.id()))
                                    .forEach(
                                            d ->
                                                    earned.add(
                                                            new PersonalAchievement(
                                                                    profileId,
                                                                    d.id(),
                                                                    d.title(),
                                                                    d.description(),
                                                                    d.rewardType(),
                                                                    d.category(),
                                                                    d.metric().name(),
                                                                    counts.get(d.metric()),
                                                                    d.target(),
                                                                    d.unit(),
                                                                    d.tier(),
                                                                    d.evidenceLabel(),
                                                                    now))));

            if (!earned.isEmpty()) {
                awards.saveAll(earned);
            }

            result.putAll(values);
        }

        return result;
    }

    /**
     * 기존 활동과 기간 조건을 기준으로 계정의 성취 원장을 보충한다.
     *
     * 처리 규칙: 계정을 먼저 잠그고 전체 지표를 재계산하되 이미 저장된 획득 기록을 다시 생성하지 않는다.
     */
    public Map<Long, EnumMap<Metric, Long>> synchronize(Collection<Long> profileIds) {
        return captureLocked(lockOwners(profileIds), EnumSet.allOf(Metric.class));
    }
}
