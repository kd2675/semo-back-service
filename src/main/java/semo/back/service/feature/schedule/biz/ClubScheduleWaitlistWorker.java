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
    @Scheduled(initialDelayString = "${semo.schedule.waitlist.initial-delay-ms:60000}", fixedDelayString = "${semo.schedule.waitlist.poll-ms:30000}")
    public void reconcile() {
        var batch = events.findWaitingEvents(afterId, PageRequest.of(0, 50));
        for (var event : batch) {
            try { service.reconcile(event.getClubId(), event.getEventId()); }
            catch (RuntimeException error) { log.error("Schedule waitlist reconciliation failed: eventId={}", event.getEventId(), error); }
        }
        afterId = batch.size() < 50 ? 0 : batch.getLast().getEventId();
    }
}
