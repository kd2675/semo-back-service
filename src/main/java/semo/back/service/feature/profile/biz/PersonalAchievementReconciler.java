package semo.back.service.feature.profile.biz;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import semo.back.service.database.pub.repository.ProfileUserRepository;

/** Keyset batches eventually visit every account, including former members and people who never open their collection. */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(
        name = "semo.personal-achievements.reconcile.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class PersonalAchievementReconciler {
    private final ProfileUserRepository profiles;
    private final PersonalAchievementAwardService awards;
    private long afterProfileId;

    @Scheduled(
            initialDelayString = "${semo.personal-achievements.reconcile.initial-delay-ms:30000}",
            fixedDelayString = "${semo.personal-achievements.reconcile.fixed-delay-ms:60000}")
    public synchronized void reconcile() {
        try {
            var owners = profiles.findAchievementOwnerBatch(afterProfileId, PageRequest.of(0, 100));

            if (owners.isEmpty()) {
                afterProfileId = 0;

                return;
            }

            awards.synchronize(owners);
            afterProfileId = owners.getLast();
        } catch (RuntimeException error) {
            // Retry this batch on the next run; never report a failed write as an empty collection.
            log.error(
                    "Personal achievement reconciliation failed after profile {}",
                    afterProfileId,
                    error);
        }
    }
}
