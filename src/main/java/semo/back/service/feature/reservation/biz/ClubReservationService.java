package semo.back.service.feature.reservation.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.reservation.vo.ReservationContracts.*;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubReservationService {
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ReservationSpaceRepository spaces;
    private final SpaceReservationRepository reservations;
    private final ClubProfileRepository profiles;
    private final ClubNotificationPublisher notifications;

    public Home getHome(
            Long clubId,
            String userKey,
            boolean admin,
            int spacePage,
            int page,
            boolean activeOnly,
            LocalDate date,
            int slotPage) {
        var access = requireAccess(clubId, userKey);
        boolean canManage = canManage(access);
        boolean canView =
                canManage || permissions.hasPermission(access, ClubCapability.RESERVATION_VIEW);

        if (admin && !canView) {
            throw new SemoException.ForbiddenException("공간 예약 운영 내역을 조회할 권한이 없습니다.");
        }

        LocalDate day = date == null ? LocalDate.now() : date;
        var catalog = spaces.findCatalog(clubId, admin, paging(spacePage));
        var feed =
                reservations.findFeed(
                        clubId,
                        admin ? null : access.clubProfile().getClubProfileId(),
                        activeOnly,
                        paging(page));
        var schedule =
                reservations.findAvailability(
                        clubId,
                        day.atStartOfDay(),
                        day.plusDays(1).atStartOfDay(),
                        paging(slotPage));
        var spaceIds =
                Stream.concat(feed.stream(), schedule.stream())
                        .map(SpaceReservation::getReservationSpaceId)
                        .distinct()
                        .toList();
        var spaceById =
                spaces.findAllById(spaceIds).stream()
                        .collect(
                                Collectors.toMap(
                                        ReservationSpace::getReservationSpaceId,
                                        Function.identity()));
        var profileById =
                profiles
                        .findAllById(
                                feed.stream()
                                        .map(SpaceReservation::getRequesterClubProfileId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        ClubProfile::getClubProfileId, Function.identity()));

        return new Home(
                clubId,
                canView,
                admin && canManage,
                catalog.stream().map(this::toSpace).toList(),
                catalog.hasNext(),
                feed.stream()
                        .map(
                                booking ->
                                        toBooking(
                                                booking,
                                                spaceById.get(booking.getReservationSpaceId()),
                                                profileById.get(
                                                        booking.getRequesterClubProfileId()),
                                                access))
                        .toList(),
                feed.hasNext(),
                schedule.stream()
                        .map(
                                booking ->
                                        new Slot(
                                                booking.getSpaceReservationId(),
                                                booking.getReservationSpaceId(),
                                                spaceById
                                                        .get(booking.getReservationSpaceId())
                                                        .getName(),
                                                booking.getStartAt(),
                                                booking.getEndAt()))
                        .toList(),
                schedule.hasNext(),
                reservations.countPending(
                        clubId, admin ? null : access.clubProfile().getClubProfileId()));
    }

    @Transactional(transactionManager = "pubTransactionManager")
    @RecordClubActivity(subject = "공간예약")
    public Space saveSpace(Long clubId, Long spaceId, String userKey, CatalogRequest request) {
        requireManage(requireAccess(clubId, userKey));

        String name = text(request.name(), 120, true);
        ReservationSpace space =
                spaceId == null
                        ? ReservationSpace.builder().clubId(clubId).build()
                        : lockSpace(clubId, spaceId);

        if (!request.active()
                && spaceId != null
                && !reservations
                        .findFutureApprovedForUpdate(spaceId, LocalDateTime.now())
                        .isEmpty()) {
            throw new SemoException.ConflictException("승인된 예정 예약을 먼저 취소하거나 완료한 뒤 공간을 사용 중지해주세요.");
        }

        space.update(
                name,
                text(request.description(), 1000, false),
                text(request.location(), 200, false),
                request.active());
        spaces.save(space);
        activity(name, "공간 정보를 저장했습니다.");

        return toSpace(space);
    }

    /**
     * 공간과 시간 구간을 검증해 예약 신청을 등록한다.
     *
     * 처리 규칙: 공간 잠금 아래 본인의 중복 신청과 이미 승인된 예약의 시간 겹침을 확인한다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    @RecordClubActivity(subject = "공간예약")
    public Booking requestBooking(Long clubId, String userKey, BookingRequest request) {
        var access = requireAccess(clubId, userKey);
        ReservationSpace space = lockSpace(clubId, request.reservationSpaceId());

        if (!space.isActive()) {
            throw new SemoException.ConflictException("현재 예약 신청을 받지 않는 공간입니다.");
        }
        validateTimes(request.startAt(), request.endAt());
        if (!reservations
                .findOwnOverlappingForUpdate(
                        space.getReservationSpaceId(),
                        access.clubProfile().getClubProfileId(),
                        request.startAt(),
                        request.endAt())
                .isEmpty()) {
            throw new SemoException.ConflictException("이 공간의 같은 시간대에 진행 중인 내 예약 신청이 있습니다.");
        }
        if (!reservations
                .findOverlappingForUpdate(
                        space.getReservationSpaceId(), request.startAt(), request.endAt())
                .isEmpty()) {
            throw new SemoException.ConflictException("이미 승인된 예약과 시간이 겹칩니다. 다른 시간을 선택해주세요.");
        }

        SpaceReservation booking =
                reservations.save(
                        SpaceReservation.builder()
                                .clubId(clubId)
                                .reservationSpaceId(space.getReservationSpaceId())
                                .requesterClubProfileId(access.clubProfile().getClubProfileId())
                                .statusCode("REQUESTED")
                                .startAt(request.startAt())
                                .endAt(request.endAt())
                                .purpose(text(request.purpose(), 500, true))
                                .build());

        notifyAdmins(clubId, booking.getSpaceReservationId(), space.getName());

        activity(space.getName(), "예약을 신청했습니다.");

        return toBooking(booking, space, access.clubProfile(), access);
    }

    /**
     * 예약 승인·이용 완료와 본인 취소를 상태별로 처리한다.
     *
     * 처리 규칙: 공간과 예약 행을 순서대로 잠그고 승인 시 시간 중복을 다시 검사하며 이용 완료는 종료 시각 이후에만 허용한다.
     *
     * 주의: 시작 시각이 지난 예약의 본인 취소는 거절하고 운영자 처리를 요구한다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    @RecordClubActivity(subject = "공간예약")
    public Booking changeStatus(
            Long clubId,
            Long bookingId,
            String userKey,
            StatusRequest request,
            boolean selfCancel) {
        var access = requireAccess(clubId, userKey);

        if (!selfCancel) {
            requireManage(access);
        }

        Long spaceId =
                reservations
                        .findResourceId(bookingId, clubId)
                        .orElseThrow(() -> notFound(bookingId));
        ReservationSpace space = lockSpace(clubId, spaceId);
        SpaceReservation booking =
                reservations
                        .findForUpdate(bookingId, clubId)
                        .orElseThrow(() -> notFound(bookingId));

        if (selfCancel
                && !booking.getRequesterClubProfileId()
                        .equals(access.clubProfile().getClubProfileId())) {
            throw new SemoException.ForbiddenException("본인의 예약만 취소할 수 있습니다.");
        }

        String next = selfCancel ? "CANCELLED" : text(request.statusCode(), 20, true);
        boolean allowed =
                switch (booking.getStatusCode()) {
                    case "REQUESTED" -> Set.of("APPROVED", "REJECTED", "CANCELLED").contains(next);
                    case "APPROVED" -> Set.of("CANCELLED", "COMPLETED").contains(next);
                    default -> false;
                };

        if (!allowed) {
            throw new SemoException.ConflictException(
                    "예약 상태가 변경되었거나 처리할 수 없는 단계입니다. 목록을 새로고침해주세요.");
        }

        LocalDateTime now = LocalDateTime.now();

        if (selfCancel && !booking.getStartAt().isAfter(now)) {
            throw new SemoException.ConflictException("시작 시각이 지난 예약은 운영자에게 취소를 요청해주세요.");
        }

        if ("APPROVED".equals(next)) {
            if (!space.isActive() || !booking.getStartAt().isAfter(now)) {
                throw new SemoException.ConflictException("사용 중지된 공간이거나 시작 시각이 지난 예약입니다.");
            }
            if (!reservations
                    .findOverlappingForUpdate(spaceId, booking.getStartAt(), booking.getEndAt())
                    .isEmpty()) {
                throw new SemoException.ConflictException("같은 시간에 승인된 예약이 있습니다. 다른 시간을 안내해주세요.");
            }
        }

        if ("COMPLETED".equals(next) && booking.getEndAt().isAfter(now)) {
            throw new SemoException.ConflictException("예약 종료 시각이 지난 뒤 이용 완료를 확인할 수 있습니다.");
        }

        String note =
                selfCancel
                        ? "신청자 취소"
                        : text(request.note(), 500, Set.of("REJECTED", "CANCELLED").contains(next));

        booking.transition(next, note, access.clubProfile().getClubProfileId());
        notifications.notifyClubProfile(
                booking.getRequesterClubProfileId(),
                new NotificationCommand(
                        clubId,
                        "RESERVATION_STATUS_CHANGED",
                        "공간 예약 상태가 변경되었습니다",
                        space.getName() + " · " + label(next),
                        "SPACE_RESERVATION",
                        bookingId,
                        "/clubs/" + clubId + "/more/reservations",
                        "reservation:" + bookingId + ":" + next));

        if (selfCancel) {
            notifyAdmins(clubId, bookingId, space.getName() + " · 신청자 취소");
        }

        activity(space.getName(), label(next) + " 처리했습니다.");

        return toBooking(
                booking,
                space,
                profiles.findById(booking.getRequesterClubProfileId()).orElse(null),
                access);
    }

    private void validateTimes(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new SemoException.ValidationException("예약 종료 시각은 시작 시각보다 늦어야 합니다.");
        }
        if (!start.isAfter(LocalDateTime.now())) {
            throw new SemoException.ValidationException("예약 시작 시각은 현재보다 늦어야 합니다.");
        }
    }

    private ClubAccessResolver.ClubAccess requireAccess(Long clubId, String userKey) {
        var access = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "SPACE_RESERVATION", "공간 예약");

        return access;
    }

    private boolean canManage(ClubAccessResolver.ClubAccess access) {
        return permissions.hasPermission(access, ClubCapability.RESERVATION_MANAGE);
    }

    private void requireManage(ClubAccessResolver.ClubAccess access) {
        if (!canManage(access)) {
            throw new SemoException.ForbiddenException("공간 예약을 운영할 권한이 없습니다.");
        }
    }

    private ReservationSpace lockSpace(Long clubId, Long spaceId) {
        if (spaceId == null) {
            throw new SemoException.ValidationException("공간을 선택해주세요.");
        }

        return spaces.findForUpdate(spaceId, clubId).orElseThrow(() -> notFound(spaceId));
    }

    private SemoException notFound(Long id) {
        return new SemoException.ResourceNotFoundException("Reservation", "id", id);
    }

    private PageRequest paging(int page) {
        if (page < 0 || page > 10000) {
            throw new SemoException.ValidationException("페이지 범위를 확인해주세요.");
        }

        return PageRequest.of(page, 30);
    }

    private Space toSpace(ReservationSpace space) {
        return new Space(
                space.getReservationSpaceId(),
                space.getName(),
                space.getDescription(),
                space.getLocation(),
                space.isActive());
    }

    private Booking toBooking(
            SpaceReservation booking,
            ReservationSpace space,
            ClubProfile profile,
            ClubAccessResolver.ClubAccess access) {
        return new Booking(
                booking.getSpaceReservationId(),
                booking.getReservationSpaceId(),
                space == null ? "보존된 공간" : space.getName(),
                profile == null ? "알 수 없는 회원" : profile.getDisplayName(),
                booking.getStatusCode(),
                booking.getStartAt(),
                booking.getEndAt(),
                booking.getPurpose(),
                booking.getReviewNote(),
                booking.getCreatedAt(),
                booking.getProcessedAt(),
                booking.getRequesterClubProfileId()
                        .equals(access.clubProfile().getClubProfileId()));
    }

    private String text(String value, int max, boolean required) {
        String normalized = value == null ? "" : value.trim();

        if (required && normalized.isEmpty()) {
            throw new SemoException.ValidationException("이름, 목적 또는 처리 사유를 입력해주세요.");
        }
        if (normalized.length() > max) {
            throw new SemoException.ValidationException("입력은 " + max + "자 이하여야 합니다.");
        }

        return normalized.isEmpty() ? null : normalized;
    }

    private void activity(String name, String action) {
        ClubActivityContextHolder.setDetails(name + " · " + action, "공간 예약 처리에 실패했습니다.");
    }

    private void notifyAdmins(Long clubId, Long bookingId, String name) {
        accessResolver.getActiveMemberSnapshots(clubId).stream()
                .filter(
                        member ->
                                Set.of("OWNER", "ADMIN")
                                        .contains(member.membership().getRoleCode()))
                .forEach(
                        member ->
                                notifications.notifyClubProfile(
                                        member.clubProfile().getClubProfileId(),
                                        new NotificationCommand(
                                                clubId,
                                                "RESERVATION_REQUEST",
                                                "공간 예약 신청을 확인해주세요",
                                                name,
                                                "SPACE_RESERVATION",
                                                bookingId,
                                                "/clubs/" + clubId + "/admin/more/reservations",
                                                "reservation-request:" + bookingId + ":" + name)));
    }

    private String label(String status) {
        return switch (status) {
            case "APPROVED" -> "승인";
            case "REJECTED" -> "반려";
            case "COMPLETED" -> "이용 완료";
            default -> "취소";
        };
    }
}
