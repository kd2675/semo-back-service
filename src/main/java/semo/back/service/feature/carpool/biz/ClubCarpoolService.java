package semo.back.service.feature.carpool.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.feature.profile.biz.RecordPersonalAchievements;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.carpool.vo.CarpoolContracts.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubCarpoolService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter INPUT_TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm")
                    .withResolverStyle(ResolverStyle.STRICT);
    private static final Set<String> UNCLOSED = Set.of("REQUESTED", "APPROVED");
    private static final Set<String> NO_TARGET = Set.of("APPLY", "CANCEL_RIDE", "COMPLETE_RIDE");
    private static final Set<String> REQUEST_TARGET = Set.of("APPROVE", "REJECT", "CANCEL_REQUEST");

    private final ClubRepository clubs;
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final CarpoolRideRepository rides;
    private final CarpoolRequestRepository requests;
    private final CarpoolEventRepository events;
    private final CarpoolOperationRepository operations;
    private final ClubProfileRepository profiles;
    private final ClubMemberRepository members;
    private final ClubNotificationPublisher notifications;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager entityManager;

    public Home getHome(
            Long clubId,
            String userKey,
            boolean admin,
            int page,
            String query,
            String status,
            boolean myOnly,
            Long rideId) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        PageRequest paging = page(page);
        String search = text(query, 100, false).toLowerCase(Locale.ROOT),
                filter = text(status, 20, true).toUpperCase(Locale.ROOT);

        if (!Set.of("ALL", "OPEN", "COMPLETED", "CANCELLED").contains(filter)) {
            throw validation("카풀 상태 필터를 확인해주세요.");
        }

        List<CarpoolRide> rows;
        boolean hasMore;

        if (rideId != null) {
            rows = List.of(ride(clubId, rideId));
            hasMore = false;
        } else {
            var feed = rides.findFeed(clubId, id(access), filter, search, myOnly, paging);

            rows = feed.getContent();
            hasMore = feed.hasNext();
        }

        LocalDateTime now = now();
        var stats = states(rows.stream().map(CarpoolRide::getCarpoolRideId).toList(), id(access));
        long review = requests.countReviewable(clubId, admin ? null : id(access), now);
        long overdue = rides.countOverdue(clubId, admin ? null : id(access), now);
        long pending =
                review
                        + overdue
                        + (admin
                                ? 0
                                : rides.countOwnUpcoming(clubId, id(access), now)
                                        + requests.countOwnUpcoming(clubId, id(access), now));

        return new Home(
                clubId,
                access.club().getName(),
                rights.view(),
                rights.manage(),
                now,
                rows.stream()
                        .map(
                                row ->
                                        toRide(
                                                row,
                                                access,
                                                rights,
                                                stats.get(row.getCarpoolRideId()),
                                                now))
                        .toList(),
                hasMore,
                pending,
                overdue,
                review);
    }

    public Detail getDetail(
            Long clubId,
            Long rideId,
            String userKey,
            boolean admin,
            int requestPage,
            int eventPage) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        CarpoolRide ride = ride(clubId, rideId);
        boolean all = isDriver(ride, access) || rights.view();
        var requestRows = requests.findVisible(rideId, all ? null : id(access), page(requestPage));
        var eventRows = events.findVisible(rideId, all ? null : id(access), page(eventPage));
        LocalDateTime now = now();
        RideState state = states(List.of(rideId), id(access)).get(rideId);

        return new Detail(
                toRide(ride, access, rights, state, now),
                requestRows.stream().map(row -> toRequest(row, ride, access, rights, now)).toList(),
                eventRows.stream().map(row -> toEvent(row, access, all)).toList(),
                requestRows.hasNext(),
                eventRows.hasNext(),
                requestPage,
                eventPage,
                rights.view(),
                rights.manage());
    }

    public Meeting getMeeting(Long clubId, Long rideId, String userKey, boolean admin) {
        ClubAccess access = access(clubId, userKey);

        if (admin) {
            requireView(rights(access));
        }

        CarpoolRide ride = ride(clubId, rideId);
        boolean allowed =
                isDriver(ride, access)
                        || ("OPEN".equals(ride.getStatusCode())
                                && requests.existsByCarpoolRideIdAndRiderClubProfileIdAndStatusCode(
                                        rideId, id(access), "APPROVED"));

        if (!allowed) {
            throw forbidden("현재 승인된 동승자와 운전자만 상세 만남 안내를 볼 수 있습니다.");
        }

        return new Meeting(rideId, ride.getMeetingDetails());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "카풀")
    @RecordPersonalAchievements(value = {Metric.DRIVEN_CARPOOLS, Metric.RIDDEN_CARPOOLS})
    public Ride saveRide(Long clubId, Long rideId, String userKey, RideRequest body) {
        ClubAccess access = writeAccess(clubId, userKey);

        if (body == null) {
            throw validation("카풀 운행 정보를 입력해주세요.");
        }

        CarpoolRide ride =
                rideId == null
                        ? CarpoolRide.builder()
                                .clubId(clubId)
                                .driverClubProfileId(id(access))
                                .driverName(name(access))
                                .statusCode("OPEN")
                                .build()
                        : ride(clubId, rideId);

        requireDriver(ride, access);

        if (rideId == null) {
            if (body.expectedVersion() != null) {
                throw validation("새 운행에는 이전 버전을 입력하지 않습니다.");
            }
        } else {
            version(body.expectedVersion(), ride.getVersion());

            requireFuture(ride, now());
            if (requests.existsByCarpoolRideId(rideId)) {
                throw conflict("신청 이력이 있는 운행은 수정할 수 없습니다. 취소 후 새 운행을 등록해주세요.");
            }
        }

        String title = text(body.title(), 120, true),
                origin = text(body.originArea(), 120, true),
                destination = text(body.destinationArea(), 120, true);
        String instructions = text(body.instructions(), 1000, true),
                meeting = text(body.meetingDetails(), 2000, true);
        LocalDateTime departure = inputTime(body.departsAt()),
                arrival = inputTime(body.arrivesAt()),
                now = now();

        if (!departure.isAfter(now)
                || !arrival.isAfter(departure)
                || Duration.between(departure, arrival).compareTo(Duration.ofHours(24)) > 0) {
            throw validation("앞으로 출발하고 24시간 이내에 도착하는 운행 시간을 입력해주세요.");
        }
        if (body.passengerSeats() == null
                || body.passengerSeats() < 1
                || body.passengerSeats() > 8) {
            throw validation("동승 좌석은 운전자를 제외한 1~8석으로 입력해주세요.");
        }
        requireNoOverlap(clubId, id(access), rideId, departure, arrival);

        ride.update(
                title,
                origin,
                destination,
                instructions,
                meeting,
                departure,
                arrival,
                body.passengerSeats());
        rides.saveAndFlush(ride);
        saveEvent(
                ride,
                access,
                null,
                rideId == null ? "CREATE" : "UPDATE",
                "",
                "OPEN",
                "운행 정보를 저장했습니다.");
        activity();

        return toRide(
                ride,
                access,
                rights(access),
                states(List.of(ride.getCarpoolRideId()), id(access)).get(ride.getCarpoolRideId()),
                now);
    }

    /**
     * 운전자·승객의 권한에 따라 동승 신청과 운행 상태를 변경한다.
     *
     * 처리 규칙: 작업 번호 재시도와 버전을 검증하고 승인 시 활성 회원·남은 좌석·시간 충돌을 확인한다.
     *
     * 주의: 운행 완료는 승인된 신청만 완료로 남기고 그 외 미처리 신청은 취소로 종결한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "카풀 처리")
    @RecordPersonalAchievements(value = {Metric.DRIVEN_CARPOOLS, Metric.RIDDEN_CARPOOLS})
    public Event command(
            Long clubId, Long rideId, String userKey, EventRequest body, boolean admin) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        if (admin) {
            requireView(rights);
        }

        if (body == null) {
            throw validation("처리 내용을 입력해주세요.");
        }

        String action = text(body.actionCode(), 30, true).toUpperCase(Locale.ROOT),
                note = text(body.note(), 1000, true),
                key = key(body.operationKey());

        target(action, body.requestId());
        nonnegative(body.expectedVersion());

        CarpoolRide ride = ride(clubId, rideId);
        CarpoolRequest request =
                body.requestId() == null ? null : request(clubId, rideId, body.requestId());

        if (request != null
                && !isDriver(ride, access)
                && !rights.view()
                && !id(access).equals(request.getRiderClubProfileId())) {
            throw notFound("CarpoolRequest", request.getCarpoolRequestId());
        }

        authorize(action, ride, request, access, rights);

        String hash =
                hash(id(access), action, rideId, body.expectedVersion(), body.requestId(), note);
        CarpoolOperation previous =
                operations.findByClubIdAndOperationKey(clubId, key).orElse(null);

        if (previous != null) {
            if (!hash.equals(previous.getPayloadHash())) {
                throw conflict("이 작업 번호는 다른 내용 또는 행위자가 이미 사용했습니다.");
            }

            return toEvent(
                    events.findById(previous.getCarpoolEventId()).orElseThrow(), access, true);
        }

        version(body.expectedVersion(), ride.getVersion());

        if (!"OPEN".equals(ride.getStatusCode())) {
            throw conflict("이미 종결된 운행입니다.");
        }

        LocalDateTime now = now();

        if (!Set.of("CANCEL_RIDE", "COMPLETE_RIDE").contains(action)) {
            requireFuture(ride, now);
        }

        if ("COMPLETE_RIDE".equals(action) && ride.getArrivesAt().isAfter(now)) {
            throw conflict("도착 예정 시각이 지난 뒤 운행을 완료할 수 있습니다.");
        }

        ride.advanceVersion();

        String before = request == null ? ride.getStatusCode() : request.getStatusCode();
        String after;

        switch (action) {
            case "APPLY" -> {
                activeProfile(clubId, ride.getDriverClubProfileId(), "운전자가 현재 활동 중인 회원이 아닙니다.");

                if (requests.countActiveRequest(rideId, id(access)) > 0) {
                    throw conflict("이 운행에 이미 신청했거나 승인된 좌석이 있습니다.");
                }
                if (requests.countByCarpoolRideIdAndStatusCode(rideId, "APPROVED")
                        >= ride.getPassengerSeats()) {
                    throw conflict("남은 동승 좌석이 없습니다.");
                }

                request =
                        requests.saveAndFlush(
                                CarpoolRequest.builder()
                                        .clubId(clubId)
                                        .carpoolRideId(rideId)
                                        .riderClubProfileId(id(access))
                                        .riderName(name(access))
                                        .note(note)
                                        .statusCode("REQUESTED")
                                        .build());
                before = "";
                after = "REQUESTED";
            }
            case "APPROVE" -> {
                requireState(request.getStatusCode(), Set.of("REQUESTED"));

                activeProfile(clubId, ride.getDriverClubProfileId(), "운전자가 현재 활동 중인 회원이 아닙니다.");
                activeProfile(clubId, request.getRiderClubProfileId(), "신청자가 현재 활동 중인 회원이 아닙니다.");

                if (requests.countByCarpoolRideIdAndStatusCode(rideId, "APPROVED")
                        >= ride.getPassengerSeats()) {
                    throw conflict("남은 동승 좌석이 없습니다.");
                }
                requireNoOverlap(
                        clubId,
                        request.getRiderClubProfileId(),
                        rideId,
                        ride.getDepartsAt(),
                        ride.getArrivesAt());

                request.close("APPROVED");
                after = "APPROVED";
            }
            case "REJECT" -> {
                requireState(request.getStatusCode(), Set.of("REQUESTED"));

                request.close("REJECTED");
                after = "REJECTED";
            }
            case "CANCEL_REQUEST" -> {
                requireState(request.getStatusCode(), UNCLOSED);

                request.close("CANCELLED");
                after = "CANCELLED";
            }
            case "CANCEL_RIDE", "COMPLETE_RIDE" -> {
                boolean complete = "COMPLETE_RIDE".equals(action);
                List<CarpoolRequest> unclosed;

                while (!(unclosed = requests.findUnclosed(rideId, PageRequest.of(0, 30)))
                        .isEmpty()) {
                    for (CarpoolRequest row : unclosed) {
                        String previousState = row.getStatusCode();
                        boolean completed = complete && "APPROVED".equals(previousState);

                        row.close(completed ? "COMPLETED" : "CANCELLED");

                        CarpoolEvent event =
                                saveEvent(
                                        ride,
                                        access,
                                        row,
                                        completed ? "COMPLETE_REQUEST" : "CANCEL_REQUEST",
                                        previousState,
                                        row.getStatusCode(),
                                        note);

                        notifyRider(event);
                    }
                }

                after = complete ? "COMPLETED" : "CANCELLED";
                ride.close(after);
            }
            default -> throw validation("지원하지 않는 카풀 작업입니다.");
        }

        CarpoolEvent event = saveEvent(ride, access, request, action, before, after, note);

        operations.saveAndFlush(
                CarpoolOperation.builder()
                        .clubId(clubId)
                        .operationKey(key)
                        .payloadHash(hash)
                        .actorClubProfileId(id(access))
                        .carpoolEventId(event.getCarpoolEventId())
                        .build());

        if (request != null) {
            notifyRider(event);
        }

        notifyPerson(ride.getDriverClubProfileId(), event, false);

        activity();

        return toEvent(event, access, true);
    }

    private void authorize(
            String action,
            CarpoolRide ride,
            CarpoolRequest request,
            ClubAccess access,
            Access rights) {
        switch (action) {
            case "APPROVE", "COMPLETE_RIDE" -> requireDriver(ride, access);
            case "REJECT", "CANCEL_RIDE" -> {
                if (!isDriver(ride, access) && !rights.manage()) {
                    throw forbidden("운전자 또는 카풀 운영 담당자만 처리할 수 있습니다.");
                }
            }
            case "CANCEL_REQUEST" -> {
                if (!isDriver(ride, access)
                        && !rights.manage()
                        && !id(access).equals(request.getRiderClubProfileId())) {
                    throw forbidden("본인의 동승 신청만 취소할 수 있습니다.");
                }
            }
            case "APPLY" -> {
                if (isDriver(ride, access)) {
                    throw conflict("운전자는 본인 운행의 동승자로 신청할 수 없습니다.");
                }
            }
            default -> throw validation("지원하지 않는 카풀 작업입니다.");
        }
    }

    private CarpoolEvent saveEvent(
            CarpoolRide ride,
            ClubAccess actor,
            CarpoolRequest request,
            String action,
            String before,
            String after,
            String note) {
        CarpoolEvent event =
                events.saveAndFlush(
                        CarpoolEvent.builder()
                                .clubId(ride.getClubId())
                                .carpoolRideId(ride.getCarpoolRideId())
                                .carpoolRequestId(
                                        request == null ? null : request.getCarpoolRequestId())
                                .actionCode(action)
                                .fromStatusCode(before)
                                .toStatusCode(after)
                                .note(note)
                                .actorClubProfileId(id(actor))
                                .subjectClubProfileId(
                                        request == null ? null : request.getRiderClubProfileId())
                                .actorName(name(actor))
                                .subjectName(request == null ? "" : request.getRiderName())
                                .version(ride.getVersion())
                                .build());

        entityManager.detach(event);

        return events.findById(event.getCarpoolEventId()).orElseThrow();
    }

    private record RideState(
            long approved,
            boolean history,
            boolean ownHistory,
            boolean ownActive,
            boolean ownApproved,
            boolean activeDriver) {}

    private Map<Long, RideState> states(List<Long> rideIds, Long profileId) {
        if (rideIds.isEmpty()) {
            return Map.of();
        }

        Set<Long> activeDriverRides = Set.copyOf(rides.findActiveDriverRideIds(rideIds));
        var counts =
                requests.countForRides(rideIds, profileId).stream()
                        .collect(
                                Collectors.toMap(
                                        CarpoolRequestRepository.RideCounts::getRideId,
                                        row -> row));

        return rideIds.stream()
                .collect(
                        Collectors.toMap(
                                rideId -> rideId,
                                rideId -> {
                                    var row = counts.get(rideId);

                                    return row == null
                                            ? new RideState(
                                                    0,
                                                    false,
                                                    false,
                                                    false,
                                                    false,
                                                    activeDriverRides.contains(rideId))
                                            : new RideState(
                                                    row.getApprovedCount(),
                                                    row.getHistoryCount() > 0,
                                                    row.getOwnHistoryCount() > 0,
                                                    row.getOwnActiveCount() > 0,
                                                    row.getOwnApprovedCount() > 0,
                                                    activeDriverRides.contains(rideId));
                                }));
    }

    private Ride toRide(
            CarpoolRide ride,
            ClubAccess access,
            Access rights,
            RideState state,
            LocalDateTime now) {
        boolean driver = isDriver(ride, access);
        List<String> actions = new ArrayList<>();

        if (future(ride, now)) {
            if (driver && !state.history()) {
                actions.add("UPDATE");
            }

            if (!driver
                    && state.activeDriver()
                    && !state.ownActive()
                    && state.approved() < ride.getPassengerSeats()) {
                actions.add("APPLY");
            }
        }

        if ("OPEN".equals(ride.getStatusCode())) {
            if (driver || rights.manage()) {
                actions.add("CANCEL_RIDE");
            }

            if (driver && !ride.getArrivesAt().isAfter(now)) {
                actions.add("COMPLETE_RIDE");
            }
        }

        return new Ride(
                ride.getCarpoolRideId(),
                ride.getTitle(),
                ride.getOriginArea(),
                ride.getDestinationArea(),
                ride.getInstructions(),
                ride.getDepartsAt(),
                ride.getArrivesAt(),
                ride.getPassengerSeats(),
                state.approved(),
                Math.max(0, ride.getPassengerSeats() - state.approved()),
                ride.getStatusCode(),
                ride.getVersion(),
                ride.getDriverClubProfileId(),
                ride.getDriverName(),
                driver,
                driver || state.ownHistory(),
                driver || ("OPEN".equals(ride.getStatusCode()) && state.ownApproved()),
                actions);
    }

    private Request toRequest(
            CarpoolRequest row,
            CarpoolRide ride,
            ClubAccess access,
            Access rights,
            LocalDateTime now) {
        boolean mine = id(access).equals(row.getRiderClubProfileId()),
                driver = isDriver(ride, access);
        List<String> actions = new ArrayList<>();

        if (future(ride, now) && UNCLOSED.contains(row.getStatusCode())) {
            if (mine || driver || rights.manage()) {
                actions.add("CANCEL_REQUEST");
            }

            if ("REQUESTED".equals(row.getStatusCode())) {
                if (driver) {
                    actions.add("APPROVE");
                }

                if (driver || rights.manage()) {
                    actions.add("REJECT");
                }
            }
        }

        return new Request(
                row.getCarpoolRequestId(),
                row.getRiderClubProfileId(),
                row.getRiderName(),
                row.getNote(),
                row.getStatusCode(),
                mine,
                time(row.getCreatedAt()),
                time(row.getUpdatedAt()),
                actions);
    }

    private Event toEvent(CarpoolEvent row, ClubAccess access, boolean all) {
        boolean reveal =
                all
                        || id(access).equals(row.getActorClubProfileId())
                        || id(access).equals(row.getSubjectClubProfileId());

        return new Event(
                row.getCarpoolEventId(),
                row.getCarpoolRideId(),
                row.getCarpoolRequestId(),
                row.getActionCode(),
                row.getFromStatusCode(),
                row.getToStatusCode(),
                reveal ? row.getNote() : "",
                reveal ? row.getActorName() : "",
                reveal ? row.getActorMode() : null,
                reveal ? row.getSubjectName() : "",
                row.getVersion(),
                time(row.getCreatedAt()));
    }

    private void notifyRider(CarpoolEvent event) {
        if (event.getSubjectClubProfileId() != null) {
            notifyPerson(event.getSubjectClubProfileId(), event, false);
        }
    }

    private void notifyPerson(Long person, CarpoolEvent event, boolean admin) {
        notifications.notifyClubProfile(
                person,
                new NotificationCommand(
                        event.getClubId(),
                        "CARPOOL_STATUS",
                        "카풀 처리 알림",
                        "카풀의 처리 상태가 변경되었습니다. 공개 운행 정보와 내 신청 이력을 확인해주세요.",
                        "CARPOOL_RIDE",
                        event.getCarpoolRideId(),
                        "/clubs/"
                                + event.getClubId()
                                + "/"
                                + (admin ? "admin/" : "")
                                + "more/carpool?status=ALL&rideId="
                                + event.getCarpoolRideId(),
                        "carpool-event:" + event.getCarpoolEventId()));
    }

    private record Access(boolean view, boolean manage) {}

    private Access scopedRights(ClubAccess access, boolean admin) {
        Access rights = rights(access);

        if (admin) {
            requireView(rights);

            return rights;
        }

        return new Access(false, false);
    }

    private Access rights(ClubAccess access) {
        boolean manage = permissions.hasPermission(access, ClubCapability.CARPOOL_MANAGE);

        return new Access(
                manage || permissions.hasPermission(access, ClubCapability.CARPOOL_VIEW), manage);
    }

    private ClubAccess writeAccess(Long clubId, String userKey) {
        clubs.findForUpdate(clubId)
                .filter(Club::isActive)
                .orElseThrow(() -> notFound("Club", clubId));

        return access(clubId, userKey);
    }

    private ClubAccess access(Long clubId, String userKey) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "CARPOOL", "카풀");

        return access;
    }

    private void requireNoOverlap(
            Long clubId,
            Long profileId,
            Long except,
            LocalDateTime departure,
            LocalDateTime arrival) {
        if (rides.countCommitmentOverlaps(clubId, profileId, except, departure, arrival) > 0) {
            throw conflict("이미 운전 또는 동승으로 확정된 다른 카풀 시간과 겹칩니다.");
        }
    }

    private void activeProfile(Long clubId, Long profileId, String message) {
        ClubProfile person =
                profiles.findById(profileId).orElseThrow(() -> notFound("ClubProfile", profileId));
        ClubMember member =
                members.findById(person.getClubMemberId())
                        .filter(row -> clubId.equals(row.getClubId()))
                        .orElseThrow(() -> notFound("ClubProfile", profileId));

        if (!"ACTIVE".equals(member.getMembershipStatus())) {
            throw conflict(message);
        }
    }

    private CarpoolRide ride(Long clubId, Long rideId) {
        return rides.findByCarpoolRideIdAndClubId(rideId, clubId)
                .orElseThrow(() -> notFound("CarpoolRide", rideId));
    }

    private CarpoolRequest request(Long clubId, Long rideId, Long requestId) {
        return requests.findByCarpoolRequestIdAndCarpoolRideIdAndClubId(requestId, rideId, clubId)
                .orElseThrow(() -> notFound("CarpoolRequest", requestId));
    }

    private static boolean isDriver(CarpoolRide ride, ClubAccess access) {
        return id(access).equals(ride.getDriverClubProfileId());
    }

    private static void requireDriver(CarpoolRide ride, ClubAccess access) {
        if (!isDriver(ride, access)) {
            throw forbidden("이 운행의 운전자만 처리할 수 있습니다.");
        }
    }

    private static void requireView(Access rights) {
        if (!rights.view()) {
            throw forbidden("카풀 운영 이력을 조회할 권한이 없습니다.");
        }
    }

    private static boolean future(CarpoolRide ride, LocalDateTime now) {
        return "OPEN".equals(ride.getStatusCode()) && ride.getDepartsAt().isAfter(now);
    }

    private static void requireFuture(CarpoolRide ride, LocalDateTime now) {
        if (!future(ride, now)) {
            throw conflict("이미 출발했거나 종결된 운행은 동승 신청·승인·취소를 변경할 수 없습니다.");
        }
    }

    private static void target(String action, Long requestId) {
        if (NO_TARGET.contains(action)) {
            if (requestId != null) {
                throw validation("이 작업에는 신청 대상을 입력하지 않습니다.");
            }
        } else if (REQUEST_TARGET.contains(action)) {
            if (requestId == null || requestId < 1) {
                throw validation("동승 신청을 선택해주세요.");
            }
        } else {
            throw validation("지원하지 않는 카풀 작업입니다.");
        }
    }

    private static LocalDateTime inputTime(String value) {
        try {
            LocalDateTime time = LocalDateTime.parse(value == null ? "" : value, INPUT_TIME);

            if (time.getYear() < 2000 || time.getYear() > 2100) {
                throw validation("시간은 2000~2100년 범위여야 합니다.");
            }

            return time;
        } catch (DateTimeParseException exception) {
            throw validation("날짜와 시각을 분 단위로 정확히 입력해주세요.");
        }
    }

    private static void requireState(String state, Set<String> allowed) {
        if (!allowed.contains(state)) {
            throw conflict("현재 신청 상태에서는 처리할 수 없습니다. 최신 이력을 확인해주세요.");
        }
    }

    private static void nonnegative(Integer value) {
        if (value == null || value < 0) {
            throw validation("이전 버전은 0 이상의 정수로 입력해주세요.");
        }
    }

    private static void version(Integer expected, int current) {
        nonnegative(expected);

        if (expected != current || current == Integer.MAX_VALUE) {
            throw conflict("다른 작업으로 운행이 변경되었습니다. 최신 정보를 불러온 뒤 확인해주세요.");
        }
    }

    private static Long id(ClubAccess access) {
        return access.clubProfile().getClubProfileId();
    }

    private static String name(ClubAccess access) {
        return access.clubProfile().getDisplayName();
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(SEOUL).truncatedTo(ChronoUnit.SECONDS);
    }

    private static LocalDateTime time(LocalDateTime value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.SECONDS);
    }

    private static PageRequest page(int page) {
        if (page < 0 || page > 10000) {
            throw validation("페이지 범위를 확인해주세요.");
        }

        return PageRequest.of(page, 30);
    }

    private static String text(String value, int max, boolean required) {
        String text = value == null ? "" : value.trim();

        if ((required && text.isEmpty()) || text.length() > max) {
            throw validation("필수 입력과 " + max + "자 이내 길이를 확인해주세요.");
        }

        return text;
    }

    private static String key(String value) {
        if (value == null
                || !value.trim()
                        .matches(
                                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            throw validation("유효한 작업 번호가 필요합니다.");
        }

        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static String hash(Object... parts) {
        StringBuilder body = new StringBuilder();

        for (Object part : parts) {
            String value = Objects.toString(part, "<null>");

            body.append(value.length()).append(':').append(value);
        }

        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(body.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static void activity() {
        ClubActivityContextHolder.setDetails("카풀 운행·신청 기록을 처리했습니다.", "카풀 처리를 완료하지 못했습니다.");
    }

    private static SemoException.ValidationException validation(String message) {
        return new SemoException.ValidationException(message);
    }

    private static SemoException.ConflictException conflict(String message) {
        return new SemoException.ConflictException(message);
    }

    private static SemoException.ForbiddenException forbidden(String message) {
        return new SemoException.ForbiddenException(message);
    }

    private static SemoException.ResourceNotFoundException notFound(String type, Long id) {
        return new SemoException.ResourceNotFoundException(type, "id", id);
    }
}
