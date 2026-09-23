package semo.back.service.feature.poll.biz;

import java.time.*;
import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.poll.vo.VoteReminderDtos;
import semo.back.service.feature.schedule.biz.support.ClubScheduleCommandSupport;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubVoteReminderService {
    private final ClubAccessResolver access;
    private final ClubFeatureService features;
    private final ClubPollPermissionService permissions;
    private final ClubScheduleVoteRepository votes;
    private final ScheduleVoteReminderRepository settings;
    private final ClubProfileRepository profiles;
    private final ProfileUserRepository accounts;
    private final ClubRepository clubs;
    private final ClubNotificationPublisher notifications;
    private final ClubScheduleCommandSupport times;

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public VoteReminderDtos.Setting get(Long clubId, Long voteId, String key) {
        var a = access.requireActiveMember(clubId, key);

        features.requireFeatureEnabled(clubId, "POLL", "투표");

        var v = vote(clubId, voteId, false);

        requireEdit(a, v);

        return response(v, settings.findById(voteId).orElse(null));
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public VoteReminderDtos.Setting configure(
            Long clubId, Long voteId, String key, VoteReminderDtos.Configure r) {
        var a = access.requireActiveMember(clubId, key);

        features.requireFeatureEnabled(clubId, "POLL", "투표");

        var v = vote(clubId, voteId, true);

        requireEdit(a, v);
        if (r == null
                || r.enabled() == null
                || r.minutesBefore() == null
                || !Set.of(10, 60, 1440).contains(r.minutesBefore())
                || r.revision() == null
                || r.revision() < 0) {
            throw new SemoException.ValidationException("알림 시점과 버전을 확인해주세요.");
        }
        if (v.getClosedAt() != null || !now().isBefore(deadline(v))) {
            throw new SemoException.ConflictException("마감한 투표의 알림은 변경할 수 없습니다.");
        }

        var s =
                settings.findById(voteId)
                        .orElseGet(
                                () ->
                                        ScheduleVoteReminder.builder()
                                                .voteId(voteId)
                                                .enabled(false)
                                                .minutesBefore(60)
                                                .revision(0L)
                                                .afterProfileId(0L)
                                                .build());

        if (!Objects.equals(s.getRevision(), r.revision())) {
            if (s.isEnabled() == r.enabled()
                    && s.getMinutesBefore().equals(r.minutesBefore())
                    && s.getRevision() == r.revision() + 1) {
                return response(v, s);
            }

            throw new SemoException.ConflictException("알림 설정이 변경되었습니다. 다시 확인해주세요.");
        }

        s.configure(r.enabled(), r.minutesBefore());
        settings.saveAndFlush(s);

        return response(v, s);
    }

    /** One bounded batch, serialized with response submission, editing, closing and deletion. */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public void dispatch(Long clubId, Long voteId, Clock clock) {
        // Vote writes capture achievements under ordered account locks before the vote lock.
        // Match that order: notification FK inserts also lock recipient accounts on MySQL.
        // Taking the vote first would deadlock with a concurrent response submission.
        var owners =
                accounts.findAchievementOwnersByClubId(clubId).stream()
                        .distinct()
                        .sorted()
                        .toList();

        for (int from = 0; from < owners.size(); from += 100) {
            accounts.lockAchievementOwners(
                    owners.subList(from, Math.min(from + 100, owners.size())));
        }

        var v = votes.findForUpdate(clubId, voteId).orElse(null);

        if (v == null) {
            return;
        }

        var s = settings.findById(voteId).orElse(null);

        if (s == null || !s.isEnabled() || v.getClosedAt() != null) {
            return;
        }

        if (!clubs.findById(clubId).map(Club::isActive).orElse(false)
                || !features.isFeatureEnabled(clubId, "POLL")) {
            return;
        }

        var deadline = deadline(v);
        var start = times.toVoteStartAt(v.getVoteStartDate(), v.getVoteStartTime());
        var now = LocalDateTime.now(clock.withZone(SEOUL));

        if (now.isBefore(start)
                || !now.isBefore(deadline)
                || now.isBefore(deadline.minusMinutes(s.getMinutesBefore()))) {
            return;
        }

        if (!deadline.equals(s.getDispatchDeadline())) {
            s.begin(deadline);
        }

        if (s.getCompletedAt() != null) {
            return;
        }

        var recipients =
                profiles.findUnansweredVoteProfiles(
                        clubId, voteId, s.getAfterProfileId(), PageRequest.of(0, 100));

        for (Long id : recipients) {
            // Recheck after waiting for locks and between recipients in a slow batch.
            if (!LocalDateTime.now(clock.withZone(SEOUL)).isBefore(deadline)) {
                return;
            }

            notifications.notifyClubProfile(
                    id,
                    new NotificationCommand(
                            clubId,
                            "POLL_DEADLINE_REMINDER",
                            "투표 마감이 다가옵니다",
                            v.getTitle(),
                            "SCHEDULE_VOTE",
                            voteId,
                            "/clubs/" + clubId + "/schedule/votes/" + voteId,
                            "poll-deadline:" + voteId + ":" + deadline));
            s.advance(id);
        }

        if (recipients.size() < 100) {
            s.complete(now);
        }
    }

    private VoteReminderDtos.Setting response(ClubScheduleVote v, ScheduleVoteReminder s) {
        int lead = s == null ? 60 : s.getMinutesBefore();
        LocalDateTime due = deadline(v).minusMinutes(lead),
                start = times.toVoteStartAt(v.getVoteStartDate(), v.getVoteStartTime());

        if (due.isBefore(start)) {
            due = start;
        }

        return new VoteReminderDtos.Setting(
                s != null && s.isEnabled(),
                lead,
                s == null ? 0 : s.getRevision(),
                iso(due),
                s == null || !deadline(v).equals(s.getDispatchDeadline())
                        ? null
                        : iso(s.getCompletedAt()),
                v.getClosedAt() == null && now().isBefore(deadline(v)));
    }

    private void requireEdit(ClubAccessResolver.ClubAccess a, ClubScheduleVote v) {
        if (!permissions.getActionPermission(a, v.getAuthorClubProfileId()).canEdit()) {
            throw new SemoException.ForbiddenException("투표 수정 권한이 필요합니다.");
        }
    }

    private ClubScheduleVote vote(Long clubId, Long id, boolean lock) {
        return (lock ? votes.findForUpdate(clubId, id) : votes.findByVoteIdAndClubId(id, clubId))
                .orElseThrow(() -> new SemoException.ResourceNotFoundException("투표", "id", id));
    }

    private LocalDateTime deadline(ClubScheduleVote v) {
        return times.toVoteEffectiveEndAt(v.getVoteEndDate(), v.getVoteEndTime())
                .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(SEOUL);
    }

    private String iso(LocalDateTime v) {
        return v == null ? null : v.atZone(SEOUL).toInstant().toString();
    }
}
