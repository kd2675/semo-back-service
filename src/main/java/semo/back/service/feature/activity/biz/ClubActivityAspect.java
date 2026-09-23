package semo.back.service.feature.activity.biz;

import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import semo.back.service.feature.growth.biz.ClubGrowthCoreRefreshCoordinator;

@Aspect
@Component
@RequiredArgsConstructor
@Order(Ordered.LOWEST_PRECEDENCE)
public class ClubActivityAspect {
    private final ClubActivityRecorder clubActivityRecorder;
    private final semo.back.service.feature.position.biz.PositionActivityRecorder
            positionActivityRecorder;
    private final ClubGrowthCoreRefreshCoordinator clubGrowthCoreRefreshCoordinator;

    /**
     * 업무 실행을 감싸 직책 활동과 운영 로그·성장 갱신을 연결한다.
     *
     * 처리 규칙: 직책 활동은 성공 경로에서 기록하고 운영 성공 로그는 커밋 후, 실패 로그는 기존 트랜잭션 종료 후 처리한다.
     *
     * 주의: 실패 로그의 별도 트랜잭션이 모임 외래 키 잠금과 충돌하지 않도록 원래 잠금 해제 뒤 실행하며 중첩 컨텍스트는 항상 복원한다.
     */
    @Around("@annotation(recordClubActivity)")
    public Object recordActivity(
            ProceedingJoinPoint joinPoint, RecordClubActivity recordClubActivity) throws Throwable {
        Long clubId = resolveClubId(joinPoint.getArgs());
        String userKey = resolveUserKey(joinPoint.getArgs());
        var roleContext =
                positionActivityRecorder.capture(clubId, userKey, recordClubActivity.subject());
        String actorMode = ClubUsageContext.currentMode();

        ClubActivityContextHolder.push();

        try {
            Object result = joinPoint.proceed();
            ClubActivityContextHolder.Snapshot snapshot =
                    ClubActivityContextHolder.currentSnapshot();
            String detail =
                    resolveDetail(
                            snapshot.successDetail(),
                            recordClubActivity.successDetail(),
                            recordClubActivity.subject() + " 작업을 완료했습니다.");

            positionActivityRecorder.record(
                    roleContext,
                    recordClubActivity.subject(),
                    joinPoint.getSignature().getName(),
                    detail,
                    resolveTodoId(joinPoint, result));

            Runnable recordTask =
                    () -> {
                        clubActivityRecorder.recordSuccessSafely(
                                clubId, userKey, recordClubActivity.subject(), detail, actorMode);
                        clubGrowthCoreRefreshCoordinator.refreshSafely(clubId);
                    };

            if (TransactionSynchronizationManager.isActualTransactionActive()
                    && TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(
                        new TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                recordTask.run();
                            }
                        });
            } else {
                recordTask.run();
            }

            return result;
        } catch (Throwable throwable) {
            ClubActivityContextHolder.Snapshot snapshot =
                    ClubActivityContextHolder.currentSnapshot();
            String detail =
                    resolveDetail(
                            snapshot.failureDetail(),
                            recordClubActivity.failureDetail(),
                            recordClubActivity.subject() + " 작업에 실패했습니다.");
            String errorMessage = resolveErrorMessage(throwable);
            Runnable recordFailure =
                    () ->
                            clubActivityRecorder.recordFailureSafely(
                                    clubId,
                                    userKey,
                                    recordClubActivity.subject(),
                                    detail,
                                    errorMessage,
                                    actorMode);

            if (TransactionSynchronizationManager.isActualTransactionActive()
                    && TransactionSynchronizationManager.isSynchronizationActive()) {
                // 별도 로그 트랜잭션의 모임 외래 키 검사가 원래 모임 행 잠금을 기다리지 않도록 종료 뒤 기록한다.
                TransactionSynchronizationManager.registerSynchronization(
                        new TransactionSynchronization() {
                            @Override
                            public void afterCompletion(int status) {
                                recordFailure.run();
                            }
                        });
            } else {
                recordFailure.run();
            }

            throw throwable;
        } finally {
            ClubActivityContextHolder.pop();
        }
    }

    private Long resolveTodoId(ProceedingJoinPoint point, Object result) {
        if (point.getSignature() instanceof org.aspectj.lang.reflect.MethodSignature method) {
            String[] names = method.getParameterNames();

            if (names != null) {
                for (int i = 0; i < names.length; i++) {
                    if ("todoItemId".equals(names[i]) && point.getArgs()[i] instanceof Long id) {
                        return id;
                    }
                }
            }
        }

        if (result != null && result.getClass().isRecord()) {
            try {
                Object id = result.getClass().getMethod("todoItemId").invoke(result);

                if (id instanceof Long value) {
                    return value;
                }
            } catch (ReflectiveOperationException ignored) {
                /* Other resources do not expose todoItemId. */
            }
        }

        return null;
    }

    private Long resolveClubId(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof Long value) {
                return value;
            }
        }

        return null;
    }

    private String resolveUserKey(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof String value && StringUtils.hasText(value)) {
                return value.trim();
            }
        }

        return null;
    }

    private String resolveDetail(String preferred, String fallback, String defaultValue) {
        if (StringUtils.hasText(preferred)) {
            return preferred.trim();
        }

        if (StringUtils.hasText(fallback)) {
            return fallback.trim();
        }

        return defaultValue;
    }

    private String resolveErrorMessage(Throwable throwable) {
        if (throwable == null) {
            return null;
        }

        if (StringUtils.hasText(throwable.getMessage())) {
            return throwable.getMessage().trim();
        }

        return throwable.getClass().getSimpleName();
    }
}
