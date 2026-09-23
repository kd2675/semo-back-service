package semo.back.service.feature.dashboard.biz;

import org.junit.jupiter.api.Test;

import semo.back.service.feature.clubfeature.api.ClubFeaturesChanged;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

class DashboardFeatureListenerTest {
    @Test
    void featuresChanged_widgetFailure_doesNotFailCommittedFeatureChange() {
        var dashboard = mock(ClubDashboardService.class);
        doThrow(new IllegalStateException("projection unavailable"))
                .when(dashboard)
                .syncWidgetsForClub(1L);

        assertThatCode(
                        () ->
                                new DashboardFeatureListener(dashboard)
                                        .changed(new ClubFeaturesChanged(1L)))
                .doesNotThrowAnyException();
    }
}
