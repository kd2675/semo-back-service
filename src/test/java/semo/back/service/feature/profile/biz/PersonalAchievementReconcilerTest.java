package semo.back.service.feature.profile.biz;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import semo.back.service.database.pub.repository.ProfileUserRepository;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PersonalAchievementReconcilerTest {
    @Mock private ProfileUserRepository profiles;
    @Mock private PersonalAchievementAwardService awards;

    @Test
    void reconcile_eligibleAccountBatch_importsWithoutPageVisit() {
        when(profiles.findAchievementOwnerBatch(0L, PageRequest.of(0, 100)))
                .thenReturn(List.of(1L, 3L));

        new PersonalAchievementReconciler(profiles, awards).reconcile();

        verify(awards).synchronize(List.of(1L, 3L));
    }

    @Test
    void reconcile_nextBatch_continuesAfterLastSuccessfulOwner() {
        when(profiles.findAchievementOwnerBatch(0L, PageRequest.of(0, 100)))
                .thenReturn(List.of(1L, 3L));
        var job = new PersonalAchievementReconciler(profiles, awards);

        job.reconcile();
        job.reconcile();

        verify(profiles).findAchievementOwnerBatch(3L, PageRequest.of(0, 100));
    }

    @Test
    void reconcile_failedWrite_retriesSameBatch() {
        when(profiles.findAchievementOwnerBatch(0L, PageRequest.of(0, 100)))
                .thenReturn(List.of(1L));
        when(awards.synchronize(List.of(1L)))
                .thenThrow(new IllegalStateException("disposable failure"));
        var job = new PersonalAchievementReconciler(profiles, awards);

        job.reconcile();
        job.reconcile();

        verify(awards, times(2)).synchronize(List.of(1L));
    }

    @Test
    void reconcile_endOfAccounts_startsNextPassAtBeginning() {
        when(profiles.findAchievementOwnerBatch(0L, PageRequest.of(0, 100)))
                .thenReturn(List.of(1L));
        var job = new PersonalAchievementReconciler(profiles, awards);

        job.reconcile();
        job.reconcile();
        job.reconcile();

        verify(profiles, times(2)).findAchievementOwnerBatch(0L, PageRequest.of(0, 100));
    }
}
