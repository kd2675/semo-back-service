package semo.back.service.feature.contentops.biz;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.projection.SpelAwareProxyProjectionFactory;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.repository.ClubContentOperationsRepository;
import semo.back.service.database.pub.repository.ClubEventParticipantRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.notice.biz.ClubNoticePermissionService;
import semo.back.service.feature.poll.biz.ClubPollPermissionService;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;
import semo.back.service.feature.schedule.biz.policy.ClubSchedulePermissionService;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@ExtendWith(MockitoExtension.class)
class ClubContentOperationsServiceTest {
    @Mock ClubAccessResolver accessResolver;
    @Mock ClubFeatureService features;
    @Mock ClubPositionPermissionEvaluator permissions;
    @Mock ClubNoticePermissionService noticePermissions;
    @Mock ClubSchedulePermissionService schedulePermissions;
    @Mock ClubPollPermissionService pollPermissions;
    @Mock ClubContentOperationsRepository repository;
    @Mock ClubEventParticipantRepository participants;
    @InjectMocks ClubContentOperationsService service;

    @Test
    void list_regularMember_isForbidden() {
        access(Set.of());

        assertThatThrownBy(() -> service.getContent(1L, "member", false, "ALL", "ALL", "", 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void list_mysqlByteFlags_convertsAllFlagsToResponseBooleans() {
        access(Set.of(ClubCapability.ATTENDANCE_MANAGE));

        var row =
                new SpelAwareProxyProjectionFactory()
                        .createProjection(
                                ClubContentOperationsRepository.Row.class,
                                Map.ofEntries(
                                        Map.entry("kind", "SCHEDULE_EVENT"),
                                        Map.entry("id", 1L),
                                        Map.entry("authorId", 2L),
                                        Map.entry("title", "일정"),
                                        Map.entry("startAt", LocalDateTime.of(2026, 9, 14, 12, 0)),
                                        Map.entry("status", "SCHEDULED"),
                                        Map.entry("pinned", (byte) 1),
                                        Map.entry("sharedBoard", (byte) 0),
                                        Map.entry("sharedCalendar", (byte) 1),
                                        Map.entry("participationEnabled", (byte) 1),
                                        Map.entry("pendingCount", 1L)));
        when(repository.findContent(
                        eq(1L), eq(false), eq(false), eq(true), eq(false), eq(false), eq(true),
                        eq("ALL"), eq("ALL"), eq("%%"), any(), eq(21), eq(0)))
                .thenReturn(List.of(row));
        when(schedulePermissions.getActionPermission(any(), eq(2L)))
                .thenReturn(
                        new ClubSchedulePermissionService.ScheduleEventActionPermission(
                                false, false));
        var item = service.getContent(1L, "member", false, "ALL", "ALL", "", 0).items().getFirst();

        assertThat(
                        List.of(
                                item.pinned(),
                                item.sharedBoard(),
                                item.sharedCalendar(),
                                item.canManageAttendance()))
                .containsExactly(true, false, true, true);
    }

    @Test
    void list_attendanceDelegate_cannotOpenBoard() {
        access(Set.of(ClubCapability.ATTENDANCE_MANAGE));

        assertThatThrownBy(() -> service.getContent(1L, "member", true, "ALL", "ALL", "", 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void list_attendanceDelegate_cannotRequestPolls() {
        access(Set.of(ClubCapability.ATTENDANCE_MANAGE));

        assertThatThrownBy(
                        () ->
                                service.getContent(
                                        1L, "member", false, "SCHEDULE_VOTE", "ALL", "", 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void list_scheduleDelegate_cannotRequestAttendanceQueue() {
        access(Set.of(ClubCapability.SCHEDULE_CREATE));

        assertThatThrownBy(() -> service.getContent(1L, "member", false, "ALL", "PENDING", "", 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void list_attendanceDelegate_receivesOnlyEventsAndNoCreateActions() {
        access(Set.of(ClubCapability.ATTENDANCE_MANAGE));

        when(repository.findContent(
                        eq(1L),
                        eq(false),
                        eq(false),
                        eq(true),
                        eq(false),
                        eq(false),
                        eq(true),
                        eq("ALL"),
                        eq("PENDING"),
                        eq("%%"),
                        any(),
                        eq(21),
                        eq(0)))
                .thenReturn(List.of());
        var result = service.getContent(1L, "member", false, "ALL", "PENDING", "", 0);

        assertThat(List.of(result.kinds(), result.createKinds()))
                .containsExactly(List.of("SCHEDULE_EVENT"), List.of());
    }

    private void access(Set<ClubCapability> caps) {
        var access = mock(ClubAccessResolver.ClubAccess.class);
        var club = mock(Club.class);
        var membership = mock(ClubMember.class);
        when(accessResolver.requireActiveMember(1L, "member")).thenReturn(access);
        when(access.club()).thenReturn(club);
        when(access.membership()).thenReturn(membership);
        when(club.getClubId()).thenReturn(1L);
        when(membership.getClubMemberId()).thenReturn(2L);
        when(permissions.getCapabilitiesForMember(1L, 2L)).thenReturn(caps);
        when(features.isFeatureEnabled(eq(1L), anyString())).thenReturn(true);
    }
}
