package semo.back.service.feature.profile.biz;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.EnumSet;
import java.time.LocalDateTime;
import java.time.ZoneId;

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
import semo.back.service.feature.profile.vo.ShowcaseContracts.ActivitySummary;

/** Current statistics stay live; earned trophies always come from their immutable acquisition snapshots. */
@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", isolation = Isolation.READ_COMMITTED)
public class PersonalAchievementService {
    private final PersonalRecordRepository records;
    private final PersonalAchievementAwardService issuance;
    private final PersonalAchievementRepository awards;
    private final PersonalAchievementProgressService progressService;

    /**
     * 이미 획득한 트로피를 영구 원장 기준으로 반환한다.
     *
     * 처리 규칙: 획득 순서로 조회하며 화면 표시·선택을 위해 원본 활동 원장을 다시 집계하지 않는다.
     */
    public List<Challenge> ownedChallenges(Long profileId) {
        return awards.findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(profileId).stream()
                .map(PersonalAchievementService::owned)
                .toList();
    }

    /**
     * 활동 요약 공개 동의의 대상인 다섯 지표만 조회한다.
     *
     * 처리 규칙: 출석·활동 개월·봉사 분·인정·완료 업무 지표를 제한적으로 집계한다.
     *
     * 주의: 이 메소드는 동의 여부를 판정하지 않으므로 호출자가 공개 동의를 먼저 확인해야 한다.
     */
    public ActivitySummary activitySummary(Long profileId) {
        var values =
                progressService
                        .load(
                                List.of(profileId),
                                EnumSet.of(
                                        Metric.ATTENDANCE,
                                        Metric.ACTIVE_MONTHS,
                                        Metric.VOLUNTEER_MINUTES,
                                        Metric.RECOGNITIONS,
                                        Metric.COMPLETED_TODOS),
                                LocalDateTime.now(ZoneId.of("Asia/Seoul")))
                        .get(profileId);

        return new ActivitySummary(
                values.getOrDefault(Metric.ATTENDANCE, 0L),
                values.getOrDefault(Metric.ACTIVE_MONTHS, 0L),
                values.getOrDefault(Metric.VOLUNTEER_MINUTES, 0L),
                values.getOrDefault(Metric.RECOGNITIONS, 0L),
                values.getOrDefault(Metric.COMPLETED_TODOS, 0L));
    }

    public Snapshot calculate(Long profileId) {
        var progress = issuance.synchronize(List.of(profileId)).get(profileId);
        var stats =
                new Stats(
                        records.countActiveClubs(profileId),
                        progress.getOrDefault(Metric.JOINED_CLUBS, 0L),
                        progress.getOrDefault(Metric.ATTENDANCE, 0L),
                        progress.getOrDefault(Metric.VOLUNTEER_MINUTES, 0L),
                        progress.getOrDefault(Metric.RECOGNITIONS, 0L),
                        progress.getOrDefault(Metric.ACTIVE_MONTHS, 0L),
                        progress.getOrDefault(Metric.COMPLETED_TODOS, 0L));
        var challenges = new LinkedHashMap<String, Challenge>();

        PersonalAchievementCatalog.DEFINITIONS.forEach(
                d -> challenges.put(d.id(), d.evaluate(progress.getOrDefault(d.metric(), 0L))));
        // Even a retired or changed catalog entry remains in the owner's collection.
        awards.findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(profileId)
                .forEach(a -> challenges.put(a.getChallengeId(), owned(a)));

        return new Snapshot(stats, List.copyOf(challenges.values()));
    }

    static Challenge owned(PersonalAchievement award) {
        return new Challenge(
                award.getChallengeId(),
                award.getTitle(),
                award.getDescription().replace("뱃지", "트로피"),
                award.getRewardType(),
                award.getCategory(),
                award.getEarnedValue(),
                award.getTargetValue(),
                award.getUnit(),
                true,
                award.getTier(),
                award.getEvidenceLabel(),
                award.getEarnedAt());
    }

    public record Snapshot(Stats stats, List<Challenge> challenges) {}
}
