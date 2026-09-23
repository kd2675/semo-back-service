package semo.back.service.feature.contentops.biz;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.repository.ClubContentOperationsRepository;
import semo.back.service.database.pub.repository.ClubEventParticipantRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.notice.biz.ClubNoticePermissionService;
import semo.back.service.feature.poll.biz.ClubPollPermissionService;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;
import semo.back.service.feature.schedule.biz.policy.ClubSchedulePermissionService;
import semo.back.service.feature.contentops.vo.ClubContentOperationsResponse;
import semo.back.service.feature.contentops.vo.ClubContentOperationsResponse.Item;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClubContentOperationsService {
    private static final int PAGE_SIZE = 20;

    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubNoticePermissionService noticePermissions;
    private final ClubSchedulePermissionService schedulePermissions;
    private final ClubPollPermissionService pollPermissions;
    private final ClubContentOperationsRepository repository;
    private final ClubEventParticipantRepository participants;

    /**
     * 운영자에게 허용된 콘텐츠 종류와 처리 대상을 조회한다.
     *
     * 처리 규칙: 모임 관리자 또는 위임 capability와 기능 활성 여부로 조회·작성 범위를 나누며 미확인 출석 필터는 별도 출석 권한을 요구한다.
     */
    public ClubContentOperationsResponse getContent(
            Long clubId,
            String userKey,
            boolean board,
            String kind,
            String filter,
            String search,
            int page) {
        var access = accessResolver.requireActiveMember(clubId, userKey);
        var capabilities =
                access.isAdmin()
                        ? Set.<ClubCapability>of()
                        : permissions.getCapabilitiesForMember(
                                clubId, access.membership().getClubMemberId());
        boolean notices =
                board
                        && enabled(
                                access,
                                capabilities,
                                "NOTICE",
                                ClubCapability.NOTICE_CREATE,
                                ClubCapability.NOTICE_UPDATE_SELF,
                                ClubCapability.NOTICE_DELETE_SELF);
        boolean attendance =
                enabled(access, capabilities, "ATTENDANCE", ClubCapability.ATTENDANCE_MANAGE)
                        && features.isFeatureEnabled(clubId, "SCHEDULE_MANAGE");
        boolean events =
                enabled(
                                access,
                                capabilities,
                                "SCHEDULE_MANAGE",
                                ClubCapability.SCHEDULE_CREATE,
                                ClubCapability.SCHEDULE_UPDATE_SELF,
                                ClubCapability.SCHEDULE_DELETE_SELF)
                        || attendance;
        boolean polls =
                enabled(
                        access,
                        capabilities,
                        "POLL",
                        ClubCapability.POLL_CREATE,
                        ClubCapability.POLL_UPDATE_SELF,
                        ClubCapability.POLL_DELETE_SELF);
        boolean tournaments =
                board
                        && enabled(
                                access,
                                capabilities,
                                "TOURNAMENT_RECORD",
                                ClubCapability.TOURNAMENT_RECORD_REVIEW,
                                ClubCapability.TOURNAMENT_RECORD_DELETE_ANY);

        if (board ? !notices : !events && !polls) {
            throw new SemoException.ForbiddenException("콘텐츠 운영 권한이 없습니다.");
        }
        if (page < 0 || page > 10000 || search.length() > 100) {
            throw new SemoException.ValidationException("검색 조건을 확인해주세요.");
        }

        var allowedFilters =
                board
                        ? Set.of("ALL", "PINNED", "UNSHARED")
                        : Set.of("ALL", "UPCOMING", "PAST", "PENDING");

        if (!allowedFilters.contains(filter)) {
            throw new SemoException.ValidationException("지원하지 않는 목록 조건입니다.");
        }

        List<String> kinds = new ArrayList<>();

        if (notices) {
            kinds.add("NOTICE");
        }

        if (events) {
            kinds.add("SCHEDULE_EVENT");
        }

        if (polls) {
            kinds.add("SCHEDULE_VOTE");
        }

        if (tournaments) {
            kinds.add("TOURNAMENT");
        }

        if (!kind.equals("ALL") && !kinds.contains(kind)) {
            throw new SemoException.ForbiddenException("이 콘텐츠를 운영할 권한이 없습니다.");
        }
        if (filter.equals("PENDING") && !attendance) {
            throw new SemoException.ForbiddenException("출석 운영 권한이 없습니다.");
        }

        List<String> createKinds = new ArrayList<>();

        if (notices && noticePermissions.canCreateNotice(access)) {
            createKinds.add("NOTICE");
        }

        if (events && schedulePermissions.canCreateSchedule(access)) {
            createKinds.add("SCHEDULE_EVENT");
        }

        if (polls && pollPermissions.canCreatePoll(access)) {
            createKinds.add("SCHEDULE_VOTE");
        }

        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        String keyword =
                "%"
                        + search.trim()
                                .toLowerCase(java.util.Locale.ROOT)
                                .replace("!", "!!")
                                .replace("%", "!%")
                                .replace("_", "!_")
                        + "%";
        var rows =
                repository.findContent(
                        clubId,
                        board,
                        notices,
                        events,
                        polls,
                        tournaments,
                        attendance,
                        kind,
                        filter,
                        keyword,
                        now,
                        PAGE_SIZE + 1,
                        page * PAGE_SIZE);

        return new ClubContentOperationsResponse(
                access.club().getName(),
                kinds,
                createKinds,
                attendance ? participants.countStartedEventAttendancePending(clubId, now) : 0,
                rows.stream().limit(PAGE_SIZE).map(row -> toItem(access, row, attendance)).toList(),
                page,
                rows.size() > PAGE_SIZE);
    }

    private boolean enabled(
            ClubAccessResolver.ClubAccess access,
            Set<ClubCapability> capabilities,
            String feature,
            ClubCapability... required) {
        return features.isFeatureEnabled(access.club().getClubId(), feature)
                && (access.isAdmin()
                        || java.util.Arrays.stream(required).anyMatch(capabilities::contains));
    }

    private Item toItem(
            ClubAccessResolver.ClubAccess access,
            ClubContentOperationsRepository.Row row,
            boolean attendance) {
        boolean edit = false;
        boolean delete = false;

        switch (row.getKind()) {
            case "NOTICE" -> {
                var action = noticePermissions.getActionPermission(access, row.getAuthorId());

                edit = action.canEdit();
                delete = action.canDelete();
            }
            case "SCHEDULE_EVENT" -> {
                var action = schedulePermissions.getActionPermission(access, row.getAuthorId());

                edit = action.canEdit();
                delete = action.canDelete();
            }
            case "SCHEDULE_VOTE" -> {
                var action = pollPermissions.getActionPermission(access, row.getAuthorId());

                edit = action.canEdit();
                delete = action.canDelete();
            }
            default -> {}
        }

        return new Item(
                row.getKind(),
                row.getId(),
                row.getTitle(),
                row.getCreatorMode(),
                row.getStartAt(),
                row.getStatus(),
                isEnabledFlag(row.getPinned()),
                isEnabledFlag(row.getSharedBoard()),
                isEnabledFlag(row.getSharedCalendar()),
                row.getPendingCount(),
                edit,
                delete,
                attendance
                        && row.getKind().equals("SCHEDULE_EVENT")
                        && isEnabledFlag(row.getParticipationEnabled())
                        && !row.getStatus().equals("CANCELLED"));
    }

    private static boolean isEnabledFlag(Number value) {
        return value != null && value.intValue() != 0;
    }
}
