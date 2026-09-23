package semo.back.service.feature.schedule.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import semo.back.service.feature.profile.biz.RecordPersonalAchievements;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubEventParticipant;
import semo.back.service.database.pub.entity.ClubScheduleEvent;
import semo.back.service.database.pub.repository.ClubEventParticipantRepository;
import semo.back.service.database.pub.repository.ClubMemberDisplayRow;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.schedule.biz.policy.ClubSchedulePermissionService;
import semo.back.service.feature.schedule.biz.support.ClubScheduleViewSupport;
import semo.back.service.feature.schedule.vo.ClubScheduleAttendanceSummaryResponse;
import semo.back.service.feature.schedule.vo.ScheduleAttendanceEventSummaryResponse;
import semo.back.service.feature.schedule.vo.ScheduleEventAttendanceMemberResponse;
import semo.back.service.feature.schedule.vo.ScheduleEventAttendanceResponse;
import semo.back.service.feature.schedule.vo.ScheduleEventAttendanceSummaryResponse;
import semo.back.service.feature.schedule.vo.UpdateScheduleEventAttendanceRequest;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClubScheduleAttendanceService {
    private final ClubScheduleWaitlistService waitlist;

    private static final String FEATURE_ATTENDANCE = "ATTENDANCE";
    private static final String FEATURE_SCHEDULE = "SCHEDULE_MANAGE";
    private static final String PARTICIPATION_GOING = "GOING";
    private static final String ATTENDANCE_PRESENT = "PRESENT";
    private static final String ATTENDANCE_LATE = "LATE";
    private static final String ATTENDANCE_ABSENT = "ABSENT";
    private static final String ATTENDANCE_EXCUSED = "EXCUSED";
    private static final String ATTENDANCE_UNMARKED = "UNMARKED";
    private static final Set<String> SUPPORTED_ATTENDANCE_STATUSES =
            Set.of(
                    ATTENDANCE_PRESENT,
                    ATTENDANCE_LATE,
                    ATTENDANCE_ABSENT,
                    ATTENDANCE_EXCUSED,
                    ATTENDANCE_UNMARKED);
    private static final DateTimeFormatter CHECKED_IN_AT_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm", Locale.KOREAN);

    private final ClubScheduleEventRepository clubScheduleEventRepository;
    private final ClubEventParticipantRepository clubEventParticipantRepository;
    private final ClubProfileRepository clubProfileRepository;
    private final ClubAccessResolver clubAccessResolver;
    private final ClubFeatureService clubFeatureService;
    private final ClubSchedulePermissionService clubSchedulePermissionService;
    private final ClubScheduleViewSupport clubScheduleViewSupport;

    public ClubScheduleAttendanceSummaryResponse getAttendanceSummary(Long clubId, String userKey) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);

        requireAttendanceFeatures(clubId);

        LocalDateTime todayStart = LocalDate.now(ZoneId.of("Asia/Seoul")).atStartOfDay();
        List<ClubScheduleEvent> nextEvents =
                clubScheduleEventRepository.findNextAttendanceEvents(
                        clubId, todayStart, PageRequest.of(0, 1));
        List<ClubScheduleEvent> pastEvents =
                clubScheduleEventRepository.findRecentAttendanceEvents(
                        clubId, todayStart, PageRequest.of(0, 3));
        List<ClubScheduleEvent> attendanceEvents =
                Stream.concat(nextEvents.stream(), pastEvents.stream()).toList();
        Map<Long, List<ClubEventParticipant>> participantsByEventId =
                loadParticipantsByEventId(attendanceEvents);

        ScheduleAttendanceEventSummaryResponse nextEvent =
                nextEvents.stream()
                        .findFirst()
                        .map(
                                event ->
                                        toEventSummary(
                                                event,
                                                participantsByEventId.getOrDefault(
                                                        event.getEventId(), List.of()),
                                                access.clubProfile().getClubProfileId()))
                        .orElse(null);

        List<ScheduleAttendanceEventSummaryResponse> recentEvents =
                pastEvents.stream()
                        .map(
                                event ->
                                        toEventSummary(
                                                event,
                                                participantsByEventId.getOrDefault(
                                                        event.getEventId(), List.of()),
                                                access.clubProfile().getClubProfileId()))
                        .toList();

        return new ClubScheduleAttendanceSummaryResponse(
                access.club().getClubId(), access.club().getName(), true, nextEvent, recentEvents);
    }

    public ScheduleEventAttendanceResponse getEventAttendance(
            Long clubId, Long eventId, String userKey) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);

        requireAttendanceFeatures(clubId);
        requireAttendanceManagementPermission(access);

        ClubScheduleEvent event = getEvent(clubId, eventId);

        return buildEventAttendanceResponse(access, event);
    }

    /**
     * 운영 권한으로 실제 출석 상태와 확인 정보를 저장한다.
     *
     * 처리 규칙: 일정과 참가자 행을 잠그고 대상 활성 회원을 확인하며 현장 참석 등록도 정원·대기 순서를 우회하지 못하게 한다.
     *
     * 주의: 출석 표시 해제는 기존 참석 응답을 유지하므로 RSVP 취소와 구분한다.
     */
    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "일정출석")
    @RecordPersonalAchievements(
            value = {Metric.ATTENDANCE, Metric.ACTIVE_MONTHS},
            scope = RecordPersonalAchievements.Scope.CLUB_PROFILE,
            targetArgument = 2)
    public ScheduleEventAttendanceResponse updateEventAttendance(
            Long clubId,
            Long eventId,
            Long targetClubProfileId,
            String userKey,
            UpdateScheduleEventAttendanceRequest request) {
        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);

        requireAttendanceFeatures(clubId);
        requireAttendanceManagementPermission(access);

        ClubScheduleEvent event = waitlist.lock(clubId, eventId);

        if (!event.isParticipationEnabled()) {
            throw new SemoException.ResourceNotFoundException(
                    "ClubScheduleEvent", "eventId", eventId);
        }

        String attendanceStatus = normalizeAttendanceStatus(request);
        String note = normalizeNote(request == null ? null : request.note());
        ClubAccessResolver.ClubMemberSnapshot target =
                clubAccessResolver.getActiveMemberSnapshots(clubId).stream()
                        .filter(
                                snapshot ->
                                        snapshot.clubProfile()
                                                .getClubProfileId()
                                                .equals(targetClubProfileId))
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "ClubProfile",
                                                "clubProfileId",
                                                targetClubProfileId));
        ClubEventParticipant current =
                clubEventParticipantRepository
                        .findForUpdateByEventIdAndClubProfileId(eventId, targetClubProfileId)
                        .orElse(null);

        if (ATTENDANCE_UNMARKED.equals(attendanceStatus)) {
            if (current == null) {
                throw new SemoException.ValidationException("해제할 일정 출석 기록이 없습니다.");
            }

            ClubActivityContextHolder.setDetails(
                    "일정 '"
                            + event.getTitle()
                            + "'의 "
                            + target.clubProfile().getDisplayName()
                            + " 출석 표시를 해제했습니다.",
                    "일정 출석 표시 해제에 실패했습니다.");

            saveAttendance(current, current.getParticipationStatus(), null, null, null, null);

            return buildEventAttendanceResponse(access, event);
        }

        boolean arrived =
                ATTENDANCE_PRESENT.equals(attendanceStatus)
                        || ATTENDANCE_LATE.equals(attendanceStatus);

        if (current == null && !arrived) {
            throw new SemoException.ValidationException("참석 예정인 멤버만 결석 또는 사유 인정으로 처리할 수 있습니다.");
        }
        if (current != null
                && !PARTICIPATION_GOING.equals(current.getParticipationStatus())
                && !arrived) {
            throw new SemoException.ValidationException("참석 예정인 멤버만 결석 또는 사유 인정으로 처리할 수 있습니다.");
        }

        if (arrived) {
            waitlist.requireAvailableForAttendance(event, current);
        }

        LocalDateTime checkedInAt = resolveCheckedInAt(arrived, current);

        ClubActivityContextHolder.setDetails(
                "일정 '"
                        + event.getTitle()
                        + "'의 "
                        + target.clubProfile().getDisplayName()
                        + " 출석 상태를 "
                        + attendanceStatusLabel(attendanceStatus)
                        + "으로 변경했습니다.",
                "일정 출석 상태 변경에 실패했습니다.");

        saveAttendance(
                current,
                PARTICIPATION_GOING,
                attendanceStatus,
                checkedInAt,
                access.clubProfile().getClubProfileId(),
                note,
                eventId,
                targetClubProfileId);

        return buildEventAttendanceResponse(access, event);
    }

    private void saveAttendance(
            ClubEventParticipant current,
            String participationStatus,
            String attendanceStatus,
            LocalDateTime checkedInAt,
            Long verifiedByClubProfileId,
            String note) {
        saveAttendance(
                current,
                participationStatus,
                attendanceStatus,
                checkedInAt,
                verifiedByClubProfileId,
                note,
                current.getEventId(),
                current.getClubProfileId());
    }

    private void saveAttendance(
            ClubEventParticipant current,
            String participationStatus,
            String attendanceStatus,
            LocalDateTime checkedInAt,
            Long verifiedByClubProfileId,
            String note,
            Long eventId,
            Long clubProfileId) {
        clubEventParticipantRepository.save(
                ClubEventParticipant.builder()
                        .clubEventParticipantId(
                                current == null ? null : current.getClubEventParticipantId())
                        .eventId(eventId)
                        .clubProfileId(clubProfileId)
                        .participationStatus(participationStatus)
                        .waitlistOrder(current == null ? null : current.getWaitlistOrder())
                        .waitlistedAt(current == null ? null : current.getWaitlistedAt())
                        .checkedInAt(checkedInAt)
                        .attendanceStatus(attendanceStatus)
                        .verifiedByClubProfileId(verifiedByClubProfileId)
                        .attendanceNote(note)
                        .build());
    }

    private ScheduleEventAttendanceResponse buildEventAttendanceResponse(
            ClubAccessResolver.ClubAccess access, ClubScheduleEvent event) {
        Map<Long, ClubEventParticipant> participantByProfileId =
                clubEventParticipantRepository.findByEventIdIn(List.of(event.getEventId())).stream()
                        .collect(
                                Collectors.toMap(
                                        ClubEventParticipant::getClubProfileId,
                                        Function.identity()));
        List<ScheduleEventAttendanceMemberResponse> members =
                clubProfileRepository
                        .findAttendanceMembers(access.club().getClubId(), event.getEventId())
                        .stream()
                        .map(
                                snapshot ->
                                        toAttendanceMemberResponse(
                                                snapshot,
                                                participantByProfileId.get(
                                                        snapshot.clubProfileId())))
                        .sorted(
                                Comparator.comparingInt(
                                                (ScheduleEventAttendanceMemberResponse member) ->
                                                        participationSortOrder(
                                                                member.participationStatus()))
                                        .thenComparing(
                                                ScheduleEventAttendanceMemberResponse::displayName))
                        .toList();
        ScheduleEventAttendanceSummaryResponse summary =
                toAttendanceSummary(participantByProfileId.values().stream().toList());

        return new ScheduleEventAttendanceResponse(
                access.club().getClubId(),
                access.club().getName(),
                event.getEventId(),
                event.getTitle(),
                clubScheduleViewSupport.formatDateRangeLabel(
                        event.getStartAt().toLocalDate(),
                        event.getEndAt() == null ? null : event.getEndAt().toLocalDate()),
                clubScheduleViewSupport.formatTimeLabel(event.getStartAt(), event.getEndAt()),
                true,
                summary,
                members);
    }

    private ScheduleEventAttendanceMemberResponse toAttendanceMemberResponse(
            ClubMemberDisplayRow snapshot, ClubEventParticipant participant) {
        return new ScheduleEventAttendanceMemberResponse(
                snapshot.clubProfileId(),
                snapshot.displayName(),
                snapshot.roleCode(),
                participant == null ? null : participant.getParticipationStatus(),
                participant == null ? null : participant.getAttendanceStatus(),
                formatCheckedInAt(participant == null ? null : participant.getCheckedInAt()),
                participant == null ? null : participant.getAttendanceNote(),
                snapshot.membershipStatus(),
                snapshot.active());
    }

    private ScheduleAttendanceEventSummaryResponse toEventSummary(
            ClubScheduleEvent event,
            List<ClubEventParticipant> participants,
            Long viewerClubProfileId) {
        ClubEventParticipant mine =
                participants.stream()
                        .filter(
                                participant ->
                                        participant.getClubProfileId().equals(viewerClubProfileId))
                        .findFirst()
                        .orElse(null);
        int goingCount =
                (int)
                        participants.stream()
                                .filter(
                                        participant ->
                                                PARTICIPATION_GOING.equals(
                                                        participant.getParticipationStatus()))
                                .count();
        int attendedCount =
                (int)
                        participants.stream()
                                .filter(
                                        participant ->
                                                ATTENDANCE_PRESENT.equals(
                                                                participant.getAttendanceStatus())
                                                        || ATTENDANCE_LATE.equals(
                                                                participant.getAttendanceStatus()))
                                .count();

        return new ScheduleAttendanceEventSummaryResponse(
                event.getEventId(),
                event.getTitle(),
                clubScheduleViewSupport.formatDateRangeLabel(
                        event.getStartAt().toLocalDate(),
                        event.getEndAt() == null ? null : event.getEndAt().toLocalDate()),
                clubScheduleViewSupport.formatTimeLabel(event.getStartAt(), event.getEndAt()),
                mine == null ? null : mine.getParticipationStatus(),
                mine == null ? null : mine.getAttendanceStatus(),
                formatCheckedInAt(mine == null ? null : mine.getCheckedInAt()),
                goingCount,
                attendedCount);
    }

    private ScheduleEventAttendanceSummaryResponse toAttendanceSummary(
            List<ClubEventParticipant> participants) {
        int goingCount = 0;
        int presentCount = 0;
        int lateCount = 0;
        int absentCount = 0;
        int excusedCount = 0;
        int unmarkedCount = 0;

        for (ClubEventParticipant participant : participants) {
            if (PARTICIPATION_GOING.equals(participant.getParticipationStatus())) {
                goingCount++;

                if (participant.getAttendanceStatus() == null) {
                    unmarkedCount++;
                }
            }

            if (participant.getAttendanceStatus() == null) {
                continue;
            }

            switch (participant.getAttendanceStatus()) {
                case ATTENDANCE_PRESENT -> presentCount++;
                case ATTENDANCE_LATE -> lateCount++;
                case ATTENDANCE_ABSENT -> absentCount++;
                case ATTENDANCE_EXCUSED -> excusedCount++;
                default -> {}
            }
        }

        return new ScheduleEventAttendanceSummaryResponse(
                goingCount, presentCount, lateCount, absentCount, excusedCount, unmarkedCount);
    }

    private Map<Long, List<ClubEventParticipant>> loadParticipantsByEventId(
            List<ClubScheduleEvent> events) {
        if (events.isEmpty()) {
            return Map.of();
        }

        return clubEventParticipantRepository
                .findByEventIdIn(events.stream().map(ClubScheduleEvent::getEventId).toList())
                .stream()
                .collect(Collectors.groupingBy(ClubEventParticipant::getEventId));
    }

    private ClubScheduleEvent getEvent(Long clubId, Long eventId) {
        return clubScheduleEventRepository
                .findByEventIdAndClubId(eventId, clubId)
                .filter(ClubScheduleEvent::isParticipationEnabled)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "ClubScheduleEvent", "eventId", eventId));
    }

    private String normalizeAttendanceStatus(UpdateScheduleEventAttendanceRequest request) {
        if (request == null || !StringUtils.hasText(request.attendanceStatus())) {
            throw new SemoException.ValidationException("실제 출석 상태는 필수입니다.");
        }

        String normalized = request.attendanceStatus().trim().toUpperCase(Locale.ROOT);

        if (!SUPPORTED_ATTENDANCE_STATUSES.contains(normalized)) {
            throw new SemoException.ValidationException("지원하지 않는 실제 출석 상태입니다.");
        }

        return normalized;
    }

    private String normalizeNote(String note) {
        if (!StringUtils.hasText(note)) {
            return null;
        }

        String normalized = note.trim();

        if (normalized.length() > 500) {
            throw new SemoException.ValidationException("출석 메모는 500자 이하여야 합니다.");
        }

        return normalized;
    }

    private void requireAttendanceFeatures(Long clubId) {
        clubFeatureService.requireFeatureEnabled(clubId, FEATURE_SCHEDULE, "일정");
        clubFeatureService.requireFeatureEnabled(clubId, FEATURE_ATTENDANCE, "일정 출석");
    }

    private void requireAttendanceManagementPermission(ClubAccessResolver.ClubAccess access) {
        if (!clubSchedulePermissionService.canManageAttendance(access)) {
            throw new SemoException.ForbiddenException("일정 출석 관리 권한이 필요합니다.");
        }
    }

    private int participationSortOrder(String participationStatus) {
        if (PARTICIPATION_GOING.equals(participationStatus)) {
            return 0;
        }

        if ("NOT_GOING".equals(participationStatus)) {
            return 1;
        }

        if ("CANCELED".equals(participationStatus)) {
            return 2;
        }

        return 3;
    }

    private String formatCheckedInAt(LocalDateTime checkedInAt) {
        return checkedInAt == null ? null : checkedInAt.format(CHECKED_IN_AT_FORMATTER);
    }

    private String attendanceStatusLabel(String attendanceStatus) {
        return switch (attendanceStatus) {
            case ATTENDANCE_PRESENT -> "출석";
            case ATTENDANCE_LATE -> "지각";
            case ATTENDANCE_ABSENT -> "결석";
            case ATTENDANCE_EXCUSED -> "사유 인정";
            default -> attendanceStatus;
        };
    }

    private LocalDateTime resolveCheckedInAt(boolean arrived, ClubEventParticipant current) {
        if (!arrived) {
            return null;
        }

        if (current != null && current.getCheckedInAt() != null) {
            return current.getCheckedInAt();
        }

        return LocalDateTime.now();
    }
}
