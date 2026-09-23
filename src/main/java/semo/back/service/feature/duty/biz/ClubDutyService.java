package semo.back.service.feature.duty.biz;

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
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.duty.vo.DutyContracts.*;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubDutyService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter INPUT_TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm")
                    .withResolverStyle(ResolverStyle.STRICT);
    private static final Set<String> NONTERMINAL = Set.of("OPEN", "REVIEW_PENDING");
    private static final Set<String> MANAGEMENT =
            Set.of("APPROVE", "REJECT", "UNASSIGN", "COMPLETE_SHIFT", "CANCEL_SHIFT");
    private static final Set<String> NO_TARGET = Set.of("APPLY", "COMPLETE_SHIFT", "CANCEL_SHIFT");
    private static final Set<String> ASSIGNMENT_TARGET = Set.of("REQUEST_REPLACEMENT", "UNASSIGN");
    private static final Set<String> REQUEST_TARGET =
            Set.of("OFFER_REPLACEMENT", "WITHDRAW_OFFER", "APPROVE", "REJECT", "CANCEL_REQUEST");

    private final ClubRepository clubs;
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final DutyShiftRepository shifts;
    private final DutyAssignmentRepository assignments;
    private final DutyRequestRepository requests;
    private final DutyEventRepository events;
    private final DutyOperationRepository operations;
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
            Long shiftId) {
        ClubAccess access = access(clubId, userKey);

        if (admin) {
            requireView(access);
        }

        PageRequest paging = page(page);
        String search = text(query, 100, false).toLowerCase(Locale.ROOT);
        String filter = text(status, 20, true).toUpperCase(Locale.ROOT);

        if (!Set.of("ALL", "OPEN", "COMPLETED", "CANCELLED").contains(filter)) {
            throw validation("당번 상태 필터를 확인해주세요.");
        }

        List<DutyShift> rows;
        boolean hasMore;

        if (shiftId != null) {
            rows = List.of(shift(clubId, shiftId));
            hasMore = false;
        } else {
            var feed = shifts.findFeed(clubId, id(access), filter, search, myOnly, paging);

            rows = feed.getContent();
            hasMore = feed.hasNext();
        }

        LocalDateTime now = now();
        boolean manage = admin && canManage(access);
        Map<Long, ShiftState> states =
                shiftStates(rows.stream().map(DutyShift::getDutyShiftId).toList(), id(access));
        long review = requests.countReviewable(clubId, admin ? null : id(access), now);

        return new Home(
                clubId,
                access.club().getName(),
                canView(access),
                manage,
                now,
                rows.stream()
                        .map(row -> toShift(row, now, states.get(row.getDutyShiftId()), manage))
                        .toList(),
                hasMore,
                (admin
                                ? shifts.countNeedsAttention(clubId, now)
                                : assignments.countUpcomingAssigned(clubId, id(access), now))
                        + review,
                admin ? shifts.countOverdue(clubId, now) : 0,
                admin ? shifts.countFutureVacancies(clubId, now) : 0,
                admin ? review : 0);
    }

    public Detail getDetail(
            Long clubId,
            Long shiftId,
            String userKey,
            boolean admin,
            int requestPage,
            int eventPage) {
        ClubAccess access = access(clubId, userKey);

        if (admin) {
            requireView(access);
        }

        DutyShift shift = shift(clubId, shiftId);
        LocalDateTime now = now();
        boolean manage = admin && canManage(access);
        ShiftState state = shiftStates(List.of(shiftId), id(access)).get(shiftId);
        var requestRows =
                requests.findVisible(shiftId, admin ? null : id(access), page(requestPage));
        var eventRows = events.findVisible(shiftId, admin ? null : id(access), page(eventPage));
        var roster =
                assignments.findByDutyShiftIdAndStatusCodeOrderByDutyAssignmentIdAsc(
                        shiftId, "ACTIVE");
        Set<Long> pendingAssignments =
                roster.isEmpty()
                        ? Set.of()
                        : Set.copyOf(
                                requests.findAssignmentsWithPendingReplacement(
                                        roster.stream()
                                                .map(DutyAssignment::getDutyAssignmentId)
                                                .toList()));

        return new Detail(
                toShift(shift, now, state, manage),
                roster.stream()
                        .map(
                                row ->
                                        new Assignment(
                                                row.getDutyAssignmentId(),
                                                row.getClubProfileId(),
                                                row.getDisplayName(),
                                                id(access).equals(row.getClubProfileId()),
                                                future(shift, now)
                                                        && id(access).equals(row.getClubProfileId())
                                                        && !pendingAssignments.contains(
                                                                row.getDutyAssignmentId()),
                                                future(shift, now) && manage))
                        .toList(),
                requestRows.stream()
                        .map(row -> toRequest(row, shift, access, now, state, manage))
                        .toList(),
                eventRows.stream().map(row -> toEvent(row, access, admin)).toList(),
                requestRows.hasNext(),
                eventRows.hasNext(),
                requestPage,
                eventPage,
                canView(access),
                manage);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "교대·당번")
    @RecordPersonalAchievements(value = {Metric.COMPLETED_DUTIES})
    public Shift saveShift(Long clubId, Long shiftId, String userKey, ShiftRequest request) {
        ClubAccess access = writeAccess(clubId, userKey);

        requireManage(access);
        if (request == null) {
            throw validation("당번 정보를 입력해주세요.");
        }

        String title = text(request.title(), 120, true),
                location = text(request.location(), 200, false),
                instructions = text(request.instructions(), 1000, true);
        LocalDateTime start = inputTime(request.startsAt()),
                end = inputTime(request.endsAt()),
                now = now();

        if (!start.isAfter(now)
                || !end.isAfter(start)
                || Duration.between(start, end).compareTo(Duration.ofHours(24)) > 0) {
            throw validation("앞으로 시작하고 24시간 이내에 끝나는 당번 시간을 입력해주세요.");
        }
        if (request.capacity() == null || request.capacity() < 1 || request.capacity() > 50) {
            throw validation("정원은 1~50 사이의 정수로 입력해주세요.");
        }

        DutyShift shift =
                shiftId == null
                        ? DutyShift.builder().clubId(clubId).statusCode("OPEN").build()
                        : shift(clubId, shiftId);

        if (shiftId == null) {
            if (request.expectedVersion() != null) {
                throw validation("새 당번에는 이전 버전을 입력하지 않습니다.");
            }
        } else {
            version(request.expectedVersion(), shift.getVersion());

            requireFuture(shift, now);
            if (requests.existsByDutyShiftId(shiftId) || assignments.existsByDutyShiftId(shiftId)) {
                throw conflict("참여 이력이 있는 당번은 수정할 수 없습니다. 취소 후 새 당번으로 등록해주세요.");
            }
        }

        shift.update(title, location, instructions, start, end, request.capacity());
        shifts.saveAndFlush(shift);
        saveEvent(
                shift,
                access,
                null,
                null,
                shiftId == null ? "CREATE" : "UPDATE",
                "",
                "OPEN",
                "당번 정보를 저장했습니다.",
                null,
                null,
                "");
        activity();

        return toShift(shift, access, now);
    }

    /**
     * 당번 신청·대체·배정·종결을 하나의 상태 변경 경로로 처리한다.
     *
     * 처리 규칙: 작업 번호·행위자·요청 해시와 버전을 검증하고 승인 시 공석·중복 배정·시간 충돌을 다시 확인한 뒤 이력과 알림을 저장한다.
     *
     * 주의: 대체 승인은 기존 배정 해제와 새 배정을 함께 수행하며 당번 종결은 남은 신청도 정리한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "교대·당번 처리")
    @RecordPersonalAchievements(value = {Metric.COMPLETED_DUTIES})
    public Event command(Long clubId, Long shiftId, String userKey, EventRequest body) {
        ClubAccess access = writeAccess(clubId, userKey);

        if (body == null) {
            throw validation("처리 내용을 입력해주세요.");
        }

        String action = text(body.actionCode(), 30, true).toUpperCase(Locale.ROOT),
                note = text(body.note(), 1000, true),
                key = key(body.operationKey());

        target(action, body.requestId(), body.assignmentId());
        nonnegative(body.expectedVersion());

        DutyShift shift = shift(clubId, shiftId);
        DutyRequest request =
                body.requestId() == null ? null : request(clubId, shiftId, body.requestId());
        DutyAssignment assignment =
                body.assignmentId() == null
                        ? null
                        : assignment(clubId, shiftId, body.assignmentId());
        boolean manage = canManage(access);

        if (MANAGEMENT.contains(action)) {
            requireManage(access);
        }

        String hash =
                hash(
                        id(access),
                        action,
                        shiftId,
                        body.expectedVersion(),
                        body.requestId(),
                        body.assignmentId(),
                        note);
        DutyOperation previous = operations.findByClubIdAndOperationKey(clubId, key).orElse(null);

        if (previous != null) {
            if (!hash.equals(previous.getPayloadHash())) {
                throw conflict("이 작업 번호는 다른 내용 또는 행위자가 이미 사용했습니다.");
            }
            requireCancelAccess(action, request, access, manage);

            return toEvent(events.findById(previous.getDutyEventId()).orElseThrow(), access, true);
        }

        if (request != null
                && !canView(access)
                && !id(access).equals(request.getRequesterClubProfileId())
                && !id(access).equals(request.getCandidateClubProfileId())
                && !("REPLACEMENT".equals(request.getKind())
                        && "OPEN".equals(request.getStatusCode()))) {
            throw notFound("DutyRequest", request.getDutyRequestId());
        }
        requireCancelAccess(action, request, access, manage);

        version(body.expectedVersion(), shift.getVersion());

        if (!"OPEN".equals(shift.getStatusCode())) {
            throw conflict("이미 종결된 당번입니다.");
        }

        LocalDateTime now = now();

        if (!Set.of("COMPLETE_SHIFT", "CANCEL_SHIFT").contains(action)) {
            requireFuture(shift, now);
        }

        if ("COMPLETE_SHIFT".equals(action) && shift.getEndsAt().isAfter(now)) {
            throw conflict("당번 종료 시각이 지난 뒤 운영을 완료할 수 있습니다.");
        }

        shift.advanceVersion();

        String from =
                request != null
                        ? request.getStatusCode()
                        : assignment != null ? assignment.getStatusCode() : shift.getStatusCode();
        String to;
        String subject = "";
        Long requesterId = null, candidateId = null;

        switch (action) {
            case "APPLY" -> {
                requireCandidateAvailable(shift, id(access));
                if (activeCount(shift) >= shift.getCapacity()) {
                    throw conflict("현재 공석이 없습니다.");
                }

                request =
                        requests.saveAndFlush(
                                DutyRequest.builder()
                                        .clubId(clubId)
                                        .dutyShiftId(shiftId)
                                        .kind("JOIN")
                                        .statusCode("REVIEW_PENDING")
                                        .requesterClubProfileId(id(access))
                                        .requesterName(name(access))
                                        .candidateClubProfileId(id(access))
                                        .candidateName(name(access))
                                        .note(note)
                                        .build());
                from = "";
                to = "REVIEW_PENDING";
            }
            case "REQUEST_REPLACEMENT" -> {
                if (!id(access).equals(assignment.getClubProfileId())) {
                    throw forbidden("본인 당번만 대체자를 모집할 수 있습니다.");
                }
                requireState(assignment.getStatusCode(), Set.of("ACTIVE"));
                if (requests.countReplacementPending(assignment.getDutyAssignmentId()) > 0) {
                    throw conflict("이미 처리 중인 대체 요청이 있습니다.");
                }

                request =
                        requests.saveAndFlush(
                                DutyRequest.builder()
                                        .clubId(clubId)
                                        .dutyShiftId(shiftId)
                                        .kind("REPLACEMENT")
                                        .statusCode("OPEN")
                                        .fromAssignmentId(assignment.getDutyAssignmentId())
                                        .requesterClubProfileId(id(access))
                                        .requesterName(name(access))
                                        .candidateName("")
                                        .note(note)
                                        .build());
                from = "";
                to = "OPEN";
            }
            case "OFFER_REPLACEMENT" -> {
                requireKind(request, "REPLACEMENT");
                requireState(request.getStatusCode(), Set.of("OPEN"));
                if (id(access).equals(request.getRequesterClubProfileId())) {
                    throw conflict("본인의 대체 요청에는 자원할 수 없습니다.");
                }

                originalAssignment(clubId, shiftId, request);

                requireCandidateAvailable(shift, id(access));

                request.offer(id(access), name(access));
                to = "REVIEW_PENDING";
            }
            case "WITHDRAW_OFFER" -> {
                requireKind(request, "REPLACEMENT");
                requireState(request.getStatusCode(), Set.of("REVIEW_PENDING"));
                if (!id(access).equals(request.getCandidateClubProfileId())) {
                    throw forbidden("본인의 대체 자원만 철회할 수 있습니다.");
                }

                candidateId = request.getCandidateClubProfileId();
                subject = request.getCandidateName();
                request.withdraw();
                to = "OPEN";
            }
            case "CANCEL_REQUEST" -> {
                requireState(request.getStatusCode(), NONTERMINAL);

                request.close("CANCELLED");
                to = "CANCELLED";
            }
            case "APPROVE" -> {
                requireState(request.getStatusCode(), Set.of("REVIEW_PENDING"));

                ClubProfile candidate = activeProfile(clubId, request.getCandidateClubProfileId());

                if (activeAssignment(shiftId, candidate.getClubProfileId()) != null) {
                    throw conflict("이미 이 당번에 배정된 회원입니다.");
                }
                if (assignments.countOverlaps(
                                clubId,
                                candidate.getClubProfileId(),
                                shiftId,
                                shift.getStartsAt(),
                                shift.getEndsAt())
                        > 0) {
                    throw conflict("후보자의 다른 당번 시간과 겹칩니다.");
                }

                if ("JOIN".equals(request.getKind())) {
                    if (activeCount(shift) >= shift.getCapacity()) {
                        throw conflict("남은 공석이 없습니다.");
                    }
                } else {
                    DutyAssignment original = originalAssignment(clubId, shiftId, request);

                    original.close("RELEASED");
                    saveEvent(
                            shift,
                            access,
                            request,
                            original,
                            "RELEASE_ASSIGNMENT",
                            "ACTIVE",
                            "RELEASED",
                            note,
                            original.getClubProfileId(),
                            request.getCandidateClubProfileId(),
                            original.getDisplayName());
                }

                assignment =
                        assignments.saveAndFlush(
                                DutyAssignment.builder()
                                        .clubId(clubId)
                                        .dutyShiftId(shiftId)
                                        .clubProfileId(candidate.getClubProfileId())
                                        .displayName(candidate.getDisplayName())
                                        .statusCode("ACTIVE")
                                        .build());
                request.close("APPROVED");
                to = "APPROVED";
            }
            case "REJECT" -> {
                requireState(request.getStatusCode(), Set.of("REVIEW_PENDING"));

                request.close("REJECTED");
                to = "REJECTED";
            }
            case "UNASSIGN" -> {
                requireState(assignment.getStatusCode(), Set.of("ACTIVE"));

                assignment.close("RELEASED");

                for (DutyRequest pending :
                        requests.findReplacementPending(assignment.getDutyAssignmentId())) {
                    closeRequest(shift, access, pending, note);
                }

                requesterId = assignment.getClubProfileId();
                subject = assignment.getDisplayName();
                to = "RELEASED";
            }
            case "COMPLETE_SHIFT", "CANCEL_SHIFT" -> {
                boolean complete = "COMPLETE_SHIFT".equals(action);

                to = complete ? "COMPLETED" : "CANCELLED";

                for (DutyAssignment active :
                        assignments.findByDutyShiftIdAndStatusCodeOrderByDutyAssignmentIdAsc(
                                shiftId, "ACTIVE")) {
                    active.close(complete ? "COMPLETED" : "RELEASED");

                    DutyEvent closed =
                            saveEvent(
                                    shift,
                                    access,
                                    null,
                                    active,
                                    complete ? "COMPLETE_ASSIGNMENT" : "RELEASE_ASSIGNMENT",
                                    "ACTIVE",
                                    active.getStatusCode(),
                                    note,
                                    active.getClubProfileId(),
                                    null,
                                    active.getDisplayName());

                    notifyParticipants(closed);
                }

                List<DutyRequest> pending;

                while (!(pending = requests.findPending(shiftId, PageRequest.of(0, 30)))
                        .isEmpty()) {
                    for (DutyRequest row : pending) {
                        closeRequest(shift, access, row, note);
                    }
                }

                shift.close(to);
            }
            default -> throw validation("지원하지 않는 당번 작업입니다.");
        }

        if (request != null) {
            requesterId = request.getRequesterClubProfileId();

            if (candidateId == null) {
                candidateId = request.getCandidateClubProfileId();
            }

            if (subject.isEmpty()) {
                subject =
                        request.getCandidateName().isEmpty()
                                ? request.getRequesterName()
                                : request.getCandidateName();
            }
        }

        DutyEvent event =
                saveEvent(
                        shift,
                        access,
                        request,
                        assignment,
                        action,
                        from,
                        to,
                        note,
                        requesterId,
                        candidateId,
                        subject);

        operations.saveAndFlush(
                DutyOperation.builder()
                        .clubId(clubId)
                        .operationKey(key)
                        .payloadHash(hash)
                        .actorClubProfileId(id(access))
                        .dutyEventId(event.getDutyEventId())
                        .build());

        notifyParticipants(event);

        if (Set.of(
                        "APPLY",
                        "REQUEST_REPLACEMENT",
                        "OFFER_REPLACEMENT",
                        "WITHDRAW_OFFER",
                        "CANCEL_REQUEST")
                .contains(action)) {
            notifyOperators(event);
        }

        activity();

        return toEvent(event, access, true);
    }

    private void closeRequest(DutyShift shift, ClubAccess actor, DutyRequest request, String note) {
        String before = request.getStatusCode();

        request.close("CANCELLED");

        DutyEvent event =
                saveEvent(
                        shift,
                        actor,
                        request,
                        null,
                        "CANCEL_REQUEST",
                        before,
                        "CANCELLED",
                        note,
                        request.getRequesterClubProfileId(),
                        request.getCandidateClubProfileId(),
                        request.getCandidateName());

        notifyParticipants(event);
    }

    private DutyEvent saveEvent(
            DutyShift shift,
            ClubAccess actor,
            DutyRequest request,
            DutyAssignment assignment,
            String action,
            String before,
            String after,
            String note,
            Long requesterId,
            Long candidateId,
            String subject) {
        DutyEvent event =
                events.saveAndFlush(
                        DutyEvent.builder()
                                .clubId(shift.getClubId())
                                .dutyShiftId(shift.getDutyShiftId())
                                .dutyRequestId(request == null ? null : request.getDutyRequestId())
                                .dutyAssignmentId(
                                        assignment == null
                                                ? null
                                                : assignment.getDutyAssignmentId())
                                .actionCode(action)
                                .fromStatusCode(before)
                                .toStatusCode(after)
                                .note(note)
                                .actorClubProfileId(id(actor))
                                .requesterClubProfileId(requesterId)
                                .candidateClubProfileId(candidateId)
                                .actorName(name(actor))
                                .subjectName(subject)
                                .version(shift.getVersion())
                                .build());

        entityManager.detach(event);

        return events.findById(event.getDutyEventId()).orElseThrow();
    }

    private record ShiftState(
            long assignedCount,
            long ownAssignmentId,
            boolean hasAssignments,
            boolean hasRequests,
            boolean candidatePending,
            boolean ownReplacementPending,
            boolean hasOpenReplacement) {}

    private Map<Long, ShiftState> shiftStates(List<Long> shiftIds, Long profileId) {
        if (shiftIds.isEmpty()) {
            return Map.of();
        }

        var assignmentStats =
                assignments.countForShifts(shiftIds, profileId).stream()
                        .collect(
                                Collectors.toMap(
                                        DutyAssignmentRepository.ShiftCounts::getShiftId,
                                        row -> row));
        var requestStats =
                requests.countForShifts(shiftIds, profileId).stream()
                        .collect(
                                Collectors.toMap(
                                        DutyRequestRepository.ShiftCounts::getShiftId, row -> row));
        var ownAssignmentIds =
                assignmentStats.values().stream()
                        .map(DutyAssignmentRepository.ShiftCounts::getOwnAssignmentId)
                        .filter(value -> value > 0)
                        .toList();
        Set<Long> pending =
                ownAssignmentIds.isEmpty()
                        ? Set.of()
                        : Set.copyOf(
                                requests.findAssignmentsWithPendingReplacement(ownAssignmentIds));

        return shiftIds.stream()
                .collect(
                        Collectors.toMap(
                                shiftId -> shiftId,
                                shiftId -> {
                                    var a = assignmentStats.get(shiftId);
                                    var r = requestStats.get(shiftId);
                                    long own = a == null ? 0 : a.getOwnAssignmentId();

                                    return new ShiftState(
                                            a == null ? 0 : a.getActiveCount(),
                                            own,
                                            a != null && a.getHistoryCount() > 0,
                                            r != null && r.getHistoryCount() > 0,
                                            r != null && r.getCandidatePendingCount() > 0,
                                            pending.contains(own),
                                            r != null && r.getOpenReplacementCount() > 0);
                                }));
    }

    private Shift toShift(DutyShift shift, ClubAccess access, LocalDateTime now) {
        return toShift(
                shift,
                now,
                shiftStates(List.of(shift.getDutyShiftId()), id(access))
                        .get(shift.getDutyShiftId()),
                canManage(access));
    }

    private Shift toShift(DutyShift shift, LocalDateTime now, ShiftState state, boolean manage) {
        long count = state.assignedCount();
        boolean own = state.ownAssignmentId() > 0;
        List<String> actions = new ArrayList<>();

        if (future(shift, now)) {
            if (!own && count < shift.getCapacity() && !state.candidatePending()) {
                actions.add("APPLY");
            }

            if (own && !state.ownReplacementPending()) {
                actions.add("REQUEST_REPLACEMENT");
            }

            if (manage && !state.hasRequests() && !state.hasAssignments()) {
                actions.add("EDIT");
            }
        }

        if (manage && "OPEN".equals(shift.getStatusCode())) {
            actions.add("CANCEL_SHIFT");

            if (!shift.getEndsAt().isAfter(now)) {
                actions.add("COMPLETE_SHIFT");
            }
        }

        return new Shift(
                shift.getDutyShiftId(),
                shift.getTitle(),
                shift.getLocation(),
                shift.getInstructions(),
                shift.getStartsAt(),
                shift.getEndsAt(),
                shift.getCapacity(),
                count,
                Math.max(0, shift.getCapacity() - count),
                shift.getStatusCode(),
                shift.getVersion(),
                own,
                state.hasOpenReplacement(),
                actions);
    }

    private Request toRequest(
            DutyRequest row,
            DutyShift shift,
            ClubAccess access,
            LocalDateTime now,
            ShiftState state,
            boolean manage) {
        boolean mine = id(access).equals(row.getRequesterClubProfileId()),
                offered = id(access).equals(row.getCandidateClubProfileId());
        List<String> actions = new ArrayList<>();

        if (future(shift, now) && NONTERMINAL.contains(row.getStatusCode())) {
            if (mine || manage) {
                actions.add("CANCEL_REQUEST");
            }

            if ("REPLACEMENT".equals(row.getKind())
                    && "OPEN".equals(row.getStatusCode())
                    && !mine
                    && state.ownAssignmentId() == 0
                    && !state.candidatePending()) {
                actions.add("OFFER_REPLACEMENT");
            }

            if ("REVIEW_PENDING".equals(row.getStatusCode())) {
                if ("REPLACEMENT".equals(row.getKind()) && offered) {
                    actions.add("WITHDRAW_OFFER");
                }

                if (manage) {
                    actions.add("APPROVE");
                    actions.add("REJECT");
                }
            }
        }

        return new Request(
                row.getDutyRequestId(),
                row.getKind(),
                row.getStatusCode(),
                row.getFromAssignmentId(),
                row.getRequesterName(),
                row.getCandidateName(),
                row.getNote(),
                mine,
                offered,
                time(row.getCreatedAt()),
                time(row.getUpdatedAt()),
                actions);
    }

    private Event toEvent(DutyEvent row, ClubAccess access, boolean admin) {
        boolean involved =
                id(access).equals(row.getActorClubProfileId())
                        || id(access).equals(row.getRequesterClubProfileId())
                        || id(access).equals(row.getCandidateClubProfileId());
        boolean reveal = admin || involved;

        return new Event(
                row.getDutyEventId(),
                row.getDutyShiftId(),
                row.getDutyRequestId(),
                row.getDutyAssignmentId(),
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

    private void notifyParticipants(DutyEvent event) {
        if (event.getRequesterClubProfileId() != null) {
            notify(event.getRequesterClubProfileId(), event, false);
        }

        if (event.getCandidateClubProfileId() != null
                && !event.getCandidateClubProfileId().equals(event.getRequesterClubProfileId())) {
            notify(event.getCandidateClubProfileId(), event, false);
        }
    }

    private void notifyOperators(DutyEvent event) {
        long after = 0;
        List<Long> recipients;

        while (!(recipients =
                        events.findOperatorProfiles(
                                event.getClubId(), after, PageRequest.of(0, 100)))
                .isEmpty()) {
            for (Long person : recipients) {
                notify(person, event, true);
            }

            after = recipients.getLast();
        }
    }

    private void notify(Long person, DutyEvent event, boolean admin) {
        notifications.notifyClubProfile(
                person,
                new NotificationCommand(
                        event.getClubId(),
                        "DUTY_STATUS",
                        "교대·당번 처리 알림",
                        "교대·당번의 처리 상태가 변경되었습니다. 상세 이력을 확인해주세요.",
                        "DUTY_SHIFT",
                        event.getDutyShiftId(),
                        "/clubs/"
                                + event.getClubId()
                                + "/"
                                + (admin ? "admin/" : "")
                                + "more/duties?status=ALL&shiftId="
                                + event.getDutyShiftId(),
                        "duty-event:" + event.getDutyEventId()));
    }

    private ClubAccess writeAccess(Long clubId, String userKey) {
        clubs.findForUpdate(clubId)
                .filter(Club::isActive)
                .orElseThrow(() -> notFound("Club", clubId));

        return access(clubId, userKey);
    }

    private ClubAccess access(Long clubId, String userKey) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "SHIFT_DUTY", "교대·당번");

        return access;
    }

    private boolean canManage(ClubAccess access) {
        return permissions.hasPermission(access, ClubCapability.DUTY_MANAGE);
    }

    private boolean canView(ClubAccess access) {
        return canManage(access) || permissions.hasPermission(access, ClubCapability.DUTY_VIEW);
    }

    private void requireManage(ClubAccess access) {
        if (!canManage(access)) {
            throw forbidden("교대·당번을 운영할 권한이 없습니다.");
        }
    }

    private void requireView(ClubAccess access) {
        if (!canView(access)) {
            throw forbidden("당번 운영 이력을 조회할 권한이 없습니다.");
        }
    }

    private DutyShift shift(Long clubId, Long shiftId) {
        return shifts.findByDutyShiftIdAndClubId(shiftId, clubId)
                .orElseThrow(() -> notFound("DutyShift", shiftId));
    }

    private DutyRequest request(Long clubId, Long shiftId, Long requestId) {
        return requests.findByDutyRequestIdAndDutyShiftIdAndClubId(requestId, shiftId, clubId)
                .orElseThrow(() -> notFound("DutyRequest", requestId));
    }

    private DutyAssignment assignment(Long clubId, Long shiftId, Long assignmentId) {
        return assignments
                .findByDutyAssignmentIdAndDutyShiftIdAndClubId(assignmentId, shiftId, clubId)
                .orElseThrow(() -> notFound("DutyAssignment", assignmentId));
    }

    private DutyAssignment activeAssignment(Long shiftId, Long profileId) {
        return assignments
                .findByDutyShiftIdAndClubProfileIdAndStatusCode(shiftId, profileId, "ACTIVE")
                .orElse(null);
    }

    private DutyAssignment originalAssignment(Long clubId, Long shiftId, DutyRequest request) {
        DutyAssignment row = assignment(clubId, shiftId, request.getFromAssignmentId());

        requireState(row.getStatusCode(), Set.of("ACTIVE"));
        if (!row.getClubProfileId().equals(request.getRequesterClubProfileId())) {
            throw conflict("원래 배정 정보가 변경되었습니다.");
        }

        return row;
    }

    private long activeCount(DutyShift shift) {
        return assignments.countByDutyShiftIdAndStatusCode(shift.getDutyShiftId(), "ACTIVE");
    }

    private void requireCandidateAvailable(DutyShift shift, Long person) {
        if (activeAssignment(shift.getDutyShiftId(), person) != null
                || requests.countCandidatePending(shift.getDutyShiftId(), person) > 0) {
            throw conflict("이 당번에 이미 배정되었거나 처리 중인 내 신청이 있습니다.");
        }
    }

    private ClubProfile activeProfile(Long clubId, Long profileId) {
        if (profileId == null) {
            throw conflict("동의한 대체자 또는 신청자가 없습니다.");
        }

        ClubProfile person =
                profiles.findById(profileId).orElseThrow(() -> notFound("ClubProfile", profileId));
        ClubMember member =
                members.findById(person.getClubMemberId())
                        .filter(row -> clubId.equals(row.getClubId()))
                        .orElseThrow(() -> notFound("ClubProfile", profileId));

        if (!"ACTIVE".equals(member.getMembershipStatus())) {
            throw conflict("현재 활동 중인 회원만 승인할 수 있습니다.");
        }

        return person;
    }

    private static void target(String action, Long requestId, Long assignmentId) {
        if (NO_TARGET.contains(action)) {
            if (requestId != null || assignmentId != null) {
                throw validation("이 작업에는 신청 또는 배정 대상을 입력하지 않습니다.");
            }
        } else if (ASSIGNMENT_TARGET.contains(action)) {
            if (assignmentId == null || assignmentId < 1 || requestId != null) {
                throw validation("배정 대상만 선택해주세요.");
            }
        } else if (REQUEST_TARGET.contains(action)) {
            if (requestId == null || requestId < 1 || assignmentId != null) {
                throw validation("신청 대상만 선택해주세요.");
            }
        } else {
            throw validation("지원하지 않는 당번 작업입니다.");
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

    private static boolean future(DutyShift shift, LocalDateTime now) {
        return "OPEN".equals(shift.getStatusCode()) && shift.getStartsAt().isAfter(now);
    }

    private static void requireFuture(DutyShift shift, LocalDateTime now) {
        if (!future(shift, now)) {
            throw conflict("이미 시작했거나 종결된 당번은 참여·배정을 변경할 수 없습니다.");
        }
    }

    private static void requireKind(DutyRequest request, String kind) {
        if (!kind.equals(request.getKind())) {
            throw validation("이 종류의 신청에서는 지원하지 않는 작업입니다.");
        }
    }

    private static void requireCancelAccess(
            String action, DutyRequest request, ClubAccess access, boolean manage) {
        if ("CANCEL_REQUEST".equals(action)
                && !manage
                && !id(access).equals(request.getRequesterClubProfileId())) {
            throw forbidden("본인이 만든 신청만 취소할 수 있습니다. 대체 자원자는 자원 철회를 이용해주세요.");
        }
    }

    private static void requireState(String state, Set<String> allowed) {
        if (!allowed.contains(state)) {
            throw conflict("현재 상태에서는 처리할 수 없습니다. 최신 이력을 확인해주세요.");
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
            throw conflict("다른 작업으로 당번이 변경되었습니다. 최신 정보를 불러온 뒤 확인해주세요.");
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
        ClubActivityContextHolder.setDetails("교대·당번 운영 기록을 처리했습니다.", "교대·당번 처리를 완료하지 못했습니다.");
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
