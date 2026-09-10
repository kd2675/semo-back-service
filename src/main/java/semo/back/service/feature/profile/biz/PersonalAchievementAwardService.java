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

    /** Lock before reading eligibility; READ_COMMITTED sees another club's just-committed contribution. */
    public List<Long> lockOwners(Collection<Long> profileIds) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Personal achievement capture requires a writable transaction");
        }
        var ordered = profileIds.stream().distinct().sorted().toList();
        var existing = new ArrayList<Long>();
        for (int from = 0; from < ordered.size(); from += BATCH_SIZE) {
            profiles.lockAchievementOwners(ordered.subList(from, Math.min(from + BATCH_SIZE, ordered.size())))
                    .forEach(p -> existing.add(p.getProfileId()));
        }
        return existing;
    }

    /** Owners must remain locked until both the activity and these inserts commit. */
    public Map<Long, EnumMap<Metric, Long>> captureLocked(List<Long> owners, Set<Metric> metrics) {
        var result = new LinkedHashMap<Long, EnumMap<Metric, Long>>();
        var now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        for (int from = 0; from < owners.size(); from += BATCH_SIZE) {
            var batch = owners.subList(from, Math.min(from + BATCH_SIZE, owners.size()));
            var values = progress.load(batch, metrics, now);
            var existing = new HashSet<String>();
            awards.findByProfileIdIn(batch).forEach(a -> existing.add(a.getProfileId() + ":" + a.getChallengeId()));
            var earned = new ArrayList<PersonalAchievement>();
            values.forEach((profileId, counts) -> PersonalAchievementCatalog.DEFINITIONS.stream()
                    .filter(d -> metrics.contains(d.metric()))
                    .filter(d -> counts.getOrDefault(d.metric(), 0L) >= d.target())
                    .filter(d -> !existing.contains(profileId + ":" + d.id()))
                    .forEach(d -> earned.add(new PersonalAchievement(profileId, d.id(), d.title(), d.description(), d.rewardType(),
                            d.category(), d.metric().name(), counts.get(d.metric()), d.target(), d.unit(), d.tier(), d.evidenceLabel(), now))));
            if (!earned.isEmpty()) awards.saveAll(earned);
            result.putAll(values);
        }
        return result;
    }

    /** Initial import, time-based achievements, and owner-read repair are all idempotent. */
    public Map<Long, EnumMap<Metric, Long>> synchronize(Collection<Long> profileIds) {
        return captureLocked(lockOwners(profileIds), EnumSet.allOf(Metric.class));
    }
}
