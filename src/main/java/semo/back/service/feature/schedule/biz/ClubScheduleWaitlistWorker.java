package semo.back.service.feature.schedule.biz;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import semo.back.service.database.pub.repository.ClubScheduleEventRepository;

@Component
@Profile("!test")
@RequiredArgsConstructor
@Slf4j
public class ClubScheduleWaitlistWorker {
    private final ClubScheduleEventRepository events;
    private final ClubScheduleWaitlistService service;
    private long afterId;

    /**
     * 대기자가 있는 일정을 순회하며 마감·빈자리 변화를 반영한다.
     *
     * 처리 규칙: 한 번에 최대 50개를 처리하고 개별 실패는 기록 후 계속 진행하며 마지막 ID 커서를 끝에서 초기화한다.
     */
    @Scheduled(
            initialDelayString = "${semo.schedule.waitlist.initial-delay-ms:60000}",
            fixedDelayString = "${semo.schedule.waitlist.poll-ms:30000}")
    public void reconcile() {
        var batch = events.findWaitingEvents(afterId, PageRequest.of(0, 50));

        for (var event : batch) {
            try {
                service.reconcile(event.getClubId(), event.getEventId());
            } catch (RuntimeException error) {
                log.error(
                        "Schedule waitlist reconciliation failed: eventId={}",
                        event.getEventId(),
                        error);
            }
        }

        afterId = batch.size() < 50 ? 0 : batch.getLast().getEventId();
    }
}
