package semo.back.service.feature.activity.biz;

import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import semo.back.service.feature.growth.biz.ClubGrowthCoreRefreshCoordinator;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ClubActivityAspectTest {
    private final ClubActivityRecorder recorder = mock(ClubActivityRecorder.class);
    private final ClubActivityAspect aspect =
            new ClubActivityAspect(
                    recorder,
                    mock(semo.back.service.feature.position.biz.PositionActivityRecorder.class),
                    mock(ClubGrowthCoreRefreshCoordinator.class));

    @AfterEach
    void clearTransaction() {
        TransactionSynchronizationManager.clear();
        org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void recordActivity_failureInTransaction_doesNotWriteBeforeCompletion() throws Throwable {
        beginTransaction();
        failActivity();
        verifyNoInteractions(recorder);
    }

    @Test
    void recordActivity_rollbackCompleted_recordsFailureInSeparateTransaction() throws Throwable {
        var request = new org.springframework.mock.web.MockHttpServletRequest();

        request.setAttribute(ClubUsageContext.ATTRIBUTE, "ADMIN");
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));
        beginTransaction();
        failActivity();
        org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(
                        sync ->
                                sync.afterCompletion(
                                        TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(recorder)
                .recordFailureSafely(
                        1L, "actor", "직책관리", "직책관리 작업에 실패했습니다.", "stale preview", "ADMIN");
    }

    @Test
    void recordActivity_failureWithoutTransaction_recordsImmediately() throws Throwable {
        failActivity();

        verify(recorder)
                .recordFailureSafely(
                        1L, "actor", "직책관리", "직책관리 작업에 실패했습니다.", "stale preview", null);
    }

    private void beginTransaction() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
    }

    private void failActivity() throws Throwable {
        ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
        when(point.getArgs()).thenReturn(new Object[] {1L, "actor"});
        when(point.proceed()).thenThrow(new IllegalStateException("stale preview"));
        RecordClubActivity annotation =
                Fixture.class.getDeclaredMethod("change").getAnnotation(RecordClubActivity.class);

        try {
            aspect.recordActivity(point, annotation);
        } catch (IllegalStateException expected) {
            // The application exception must escape the aspect; only logging is deferred.
        }
    }

    private static class Fixture {
        @RecordClubActivity(subject = "직책관리")
        void change() {}
    }
}
