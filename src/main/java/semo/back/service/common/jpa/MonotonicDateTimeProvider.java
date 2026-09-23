package semo.back.service.common.jpa;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAccessor;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import lombok.RequiredArgsConstructor;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.stereotype.Component;

@Component("semoDateTimeProvider")
@RequiredArgsConstructor
public class MonotonicDateTimeProvider implements DateTimeProvider {
    // CommonDateEntity still uses Jsr310JpaConverters.LocalDateTimeConverter,
    // which persists through java.util.Date and therefore keeps milliseconds.
    private static final long DATABASE_PRECISION_NANOS = 1_000_000L;

    private final Clock clock;
    private final AtomicReference<LocalDateTime> lastIssued = new AtomicReference<>();

    /**
     * 같은 프로세스에서 이전 발급값보다 증가하는 감사 시각을 만든다.
     *
     * 처리 규칙: 관측 시각을 DB 정밀도에 맞추고 같거나 과거라면 직전 값에서 최소 정밀도만큼 증가시킨다.
     *
     * 주의: 분산 서버 전체의 전역 시간 순서를 보장하는 시계는 아니다.
     */
    public LocalDateTime now() {
        LocalDateTime observed = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MILLIS);

        return lastIssued.updateAndGet(
                previous ->
                        previous == null || observed.isAfter(previous)
                                ? observed
                                : previous.plusNanos(DATABASE_PRECISION_NANOS));
    }

    @Override
    public Optional<TemporalAccessor> getNow() {
        return Optional.of(now());
    }
}
