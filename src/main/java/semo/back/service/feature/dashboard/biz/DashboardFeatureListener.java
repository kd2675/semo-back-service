package semo.back.service.feature.dashboard.biz;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;

import semo.back.service.feature.clubfeature.api.ClubFeaturesChanged;

@Component
@RequiredArgsConstructor
@Slf4j
public class DashboardFeatureListener {
    private final ClubDashboardService dashboard;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void changed(ClubFeaturesChanged event) {
        try {
            dashboard.syncWidgetsForClub(event.clubId());
        } catch (RuntimeException exception) {
            log.warn("Widget sync deferred until next read. clubId={}", event.clubId(), exception);
        }
    }
}
