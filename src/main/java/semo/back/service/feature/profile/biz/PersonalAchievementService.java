package semo.back.service.feature.profile.biz;

import java.util.LinkedHashMap;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.database.pub.entity.PersonalAchievement;
import semo.back.service.database.pub.repository.PersonalAchievementRepository;
import semo.back.service.database.pub.repository.PersonalRecordRepository;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.Challenge;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.Stats;

/** Current statistics stay live; earned trophies always come from their immutable acquisition snapshots. */
@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", isolation = Isolation.READ_COMMITTED)
public class PersonalAchievementService {
    private final PersonalRecordRepository records;
    private final PersonalAchievementAwardService issuance;
    private final PersonalAchievementRepository awards;

    public Snapshot calculate(Long profileId) {
        var progress = issuance.synchronize(List.of(profileId)).get(profileId);
        var stats = new Stats(records.countActiveClubs(profileId), progress.getOrDefault(Metric.JOINED_CLUBS, 0L),
                progress.getOrDefault(Metric.ATTENDANCE, 0L), progress.getOrDefault(Metric.VOLUNTEER_MINUTES, 0L),
                progress.getOrDefault(Metric.RECOGNITIONS, 0L), progress.getOrDefault(Metric.ACTIVE_MONTHS, 0L),
                progress.getOrDefault(Metric.COMPLETED_TODOS, 0L));
        var challenges = new LinkedHashMap<String, Challenge>();
        PersonalAchievementCatalog.DEFINITIONS.forEach(d -> challenges.put(d.id(), d.evaluate(progress.getOrDefault(d.metric(), 0L))));
        // Even a retired or changed catalog entry remains in the owner's collection.
        awards.findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(profileId)
                .forEach(a -> challenges.put(a.getChallengeId(), owned(a)));
        return new Snapshot(stats, List.copyOf(challenges.values()));
    }

    private Challenge owned(PersonalAchievement award) {
        return new Challenge(award.getChallengeId(), award.getTitle(), award.getDescription(), award.getRewardType(),
                award.getCategory(), award.getEarnedValue(), award.getTargetValue(), award.getUnit(), true,
                award.getTier(), award.getEvidenceLabel(), award.getEarnedAt());
    }

    public record Snapshot(Stats stats, List<Challenge> challenges) { }
}
