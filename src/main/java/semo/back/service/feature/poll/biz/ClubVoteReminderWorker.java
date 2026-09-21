package semo.back.service.feature.poll.biz;

import java.time.*;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import semo.back.service.database.pub.repository.ClubScheduleVoteRepository;

@Component
@Profile("!test")
@RequiredArgsConstructor
@Slf4j
public class ClubVoteReminderWorker {
    private final ClubScheduleVoteRepository votes;
    private final ClubVoteReminderService service;
    private long afterId;

    @Scheduled(
            initialDelayString = "${semo.poll.reminder.initial-delay-ms:30000}",
            fixedDelayString = "${semo.poll.reminder.poll-ms:30000}")
    public void dispatch() {
        var batch =
                votes.findReminderCandidates(
                        afterId, LocalDate.now(ZoneId.of("Asia/Seoul")), PageRequest.of(0, 50));
        for (var vote : batch)
            try {
                service.dispatch(
                        vote.getClubId(),
                        vote.getVoteId(),
                        Clock.system(ZoneId.of("Asia/Seoul")));
            } catch (RuntimeException e) {
                log.error("Poll reminder failed: voteId={}", vote.getVoteId(), e);
            }
        afterId = batch.size() < 50 ? 0 : batch.getLast().getVoteId();
    }
}
