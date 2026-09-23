package semo.back.service.feature.poll.biz;

import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.schedule.biz.support.ClubScheduleCommandSupport;

import static org.mockito.Mockito.*;

class ClubVoteReminderDeadlineTest {
    final ZoneId zone = ZoneId.of("Asia/Seoul");
    final LocalDateTime end = LocalDateTime.of(2099, 1, 1, 12, 0);
    final AtomicReference<Instant> time = new AtomicReference<>();
    final Clock clock =
            new Clock() {
                public ZoneId getZone() {
                    return zone;
                }

                public Clock withZone(ZoneId ignored) {
                    return this;
                }

                public Instant instant() {
                    return time.get();
                }
            };
    final ClubScheduleVoteRepository votes = mock(ClubScheduleVoteRepository.class);
    final ScheduleVoteReminderRepository settings = mock(ScheduleVoteReminderRepository.class);
    final ClubProfileRepository profiles = mock(ClubProfileRepository.class);
    final ProfileUserRepository accounts = mock(ProfileUserRepository.class);
    final ClubRepository clubs = mock(ClubRepository.class);
    final ClubFeatureService features = mock(ClubFeatureService.class);
    final ClubNotificationPublisher notifications = mock(ClubNotificationPublisher.class);
    final ClubScheduleCommandSupport times = mock(ClubScheduleCommandSupport.class);
    final ClubScheduleVote vote =
            ClubScheduleVote.builder()
                    .voteId(2L)
                    .clubId(1L)
                    .title("마감 검증")
                    .voteStartDate(end.toLocalDate())
                    .voteStartTime(LocalTime.MIN)
                    .voteEndDate(end.toLocalDate())
                    .voteEndTime(end.toLocalTime())
                    .build();
    final ClubVoteReminderService service =
            new ClubVoteReminderService(
                    mock(ClubAccessResolver.class),
                    features,
                    mock(ClubPollPermissionService.class),
                    votes,
                    settings,
                    profiles,
                    accounts,
                    clubs,
                    notifications,
                    times);

    @BeforeEach
    void setup() {
        time.set(end.minusSeconds(1).atZone(zone).toInstant());

        when(accounts.findAchievementOwnersByClubId(1L)).thenReturn(List.of());
        when(votes.findForUpdate(1L, 2L)).thenReturn(Optional.of(vote));
        when(settings.findById(2L))
                .thenReturn(
                        Optional.of(
                                ScheduleVoteReminder.builder()
                                        .voteId(2L)
                                        .enabled(true)
                                        .minutesBefore(10)
                                        .revision(1L)
                                        .afterProfileId(0L)
                                        .build()));
        var club = mock(Club.class);
        when(club.isActive()).thenReturn(true);
        when(clubs.findById(1L)).thenReturn(Optional.of(club));
        when(features.isFeatureEnabled(1L, "POLL")).thenReturn(true);
        when(times.toVoteEffectiveEndAt(end.toLocalDate(), end.toLocalTime())).thenReturn(end);
        when(times.toVoteStartAt(end.toLocalDate(), LocalTime.MIN))
                .thenReturn(end.toLocalDate().atStartOfDay());
        when(profiles.findUnansweredVoteProfiles(eq(1L), eq(2L), eq(0L), any()))
                .thenReturn(List.of(10L, 11L));
    }

    @Test
    void dispatch_deadlinePassesWhileWaitingForLock_sendsNothing() {
        when(votes.findForUpdate(1L, 2L))
                .thenAnswer(
                        invocation -> {
                            time.set(end.atZone(zone).toInstant());

                            return Optional.of(vote);
                        });

        service.dispatch(1L, 2L, clock);
        verifyNoInteractions(notifications);
    }

    @Test
    void dispatch_deadlinePassesDuringBatch_stopsBeforeNextRecipient() {
        doAnswer(
                        invocation -> {
                            time.set(end.atZone(zone).toInstant());

                            return null;
                        })
                .when(notifications)
                .notifyClubProfile(eq(10L), any());
        service.dispatch(1L, 2L, clock);

        verify(notifications, times(1)).notifyClubProfile(anyLong(), any());
    }
}
