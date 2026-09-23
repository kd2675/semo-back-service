package semo.back.service.feature.maintenance.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.maintenance.vo.MaintenanceContracts.*;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubMaintenanceService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Set<String> OPEN =
            Set.of("RECEIVED", "IN_PROGRESS", "AWAITING_VERIFICATION");
    private static final Set<String> FILTERS =
            Set.of(
                    "OPEN",
                    "ALL",
                    "RECEIVED",
                    "IN_PROGRESS",
                    "AWAITING_VERIFICATION",
                    "RESOLVED",
                    "CANCELLED");

    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final MaintenanceFacilityRepository facilities;
    private final MaintenanceTicketRepository tickets;
    private final MaintenanceInspectionRepository inspections;
    private final MaintenanceEventRepository events;
    private final MaintenanceOperationRepository operations;
    private final ClubProfileRepository profiles;
    private final ClubMemberRepository members;
    private final ClubNotificationPublisher notifications;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager entityManager;

    public Home getHome(
            Long clubId,
            String userKey,
            boolean admin,
            int resourcePage,
            int page,
            String resourceQuery,
            String ticketQuery,
            String status,
            boolean includeInactive,
            boolean dueOnly,
            Long ticketId) {
        ClubAccess access = requireAccess(clubId, userKey);

        if (admin) {
            requireView(access);
        }

        var paging = page(page);
        String filter = text(status, 30, true).toUpperCase(Locale.ROOT);

        if (!FILTERS.contains(filter)) {
            throw validation("처리 상태 필터를 확인해주세요.");
        }

        String query = search(ticketQuery);
        var catalog =
                facilities.findCatalog(
                        clubId,
                        admin && includeInactive,
                        dueOnly,
                        today(),
                        search(resourceQuery),
                        page(resourcePage));
        Long scope = admin ? null : profileId(access);
        List<MaintenanceTicket> rows;
        boolean hasMore;

        if (ticketId != null) {
            rows = List.of(visibleTicket(clubId, ticketId, scope));
            hasMore = false;
        } else {
            var feed = tickets.findFeed(clubId, scope, filter, query, paging);

            rows = feed.getContent();
            hasMore = feed.hasNext();
        }

        Map<Long, Long> faultCounts =
                catalog.isEmpty()
                        ? Map.of()
                        : tickets
                                .countOpenByFacilities(
                                        catalog.stream()
                                                .map(MaintenanceFacility::getMaintenanceFacilityId)
                                                .toList())
                                .stream()
                                .collect(
                                        Collectors.toMap(
                                                MaintenanceTicketRepository.FacilityCount
                                                        ::getFacilityId,
                                                MaintenanceTicketRepository.FacilityCount
                                                        ::getOpenCount));
        long due = admin ? facilities.countDue(clubId, today()) : 0;
        List<Assignee> assignees =
                admin && canManage(access)
                        ? accessResolver.getActiveMemberSnapshots(clubId).stream()
                                .map(
                                        member ->
                                                new Assignee(
                                                        member.clubProfile().getClubProfileId(),
                                                        member.clubProfile().getDisplayName()))
                                .toList()
                        : List.of();

        return new Home(
                clubId,
                access.club().getName(),
                canView(access),
                admin && canManage(access),
                catalog.stream()
                        .map(
                                facility ->
                                        toFacility(
                                                facility,
                                                faultCounts.getOrDefault(
                                                        facility.getMaintenanceFacilityId(), 0L)))
                        .toList(),
                catalog.hasNext(),
                rows.stream().map(ticket -> toTicket(ticket, access)).toList(),
                hasMore,
                assignees,
                tickets.countOpenScoped(clubId, scope) + due,
                admin ? facilities.countDue(clubId, today().minusDays(1)) : 0,
                due);
    }

    public TicketDetail getTicket(
            Long clubId, Long ticketId, String userKey, boolean admin, int page) {
        ClubAccess access = requireAccess(clubId, userKey);

        if (admin) {
            requireView(access);
        }

        MaintenanceTicket ticket =
                visibleTicket(clubId, ticketId, admin ? null : profileId(access));
        var history =
                events.findByClubIdAndMaintenanceTicketIdOrderByMaintenanceEventIdDesc(
                        clubId, ticketId, page(page));

        return new TicketDetail(
                toTicket(ticket, access),
                history.stream().map(this::toEvent).toList(),
                history.hasNext(),
                page);
    }

    public InspectionHistory getInspections(
            Long clubId, Long facilityId, String userKey, int page) {
        requireView(requireAccess(clubId, userKey));

        MaintenanceFacility facility =
                facilities
                        .findByMaintenanceFacilityIdAndClubId(facilityId, clubId)
                        .orElseThrow(() -> notFound("MaintenanceFacility", facilityId));
        var history =
                inspections.findByClubIdAndMaintenanceFacilityIdOrderByMaintenanceInspectionIdDesc(
                        clubId, facilityId, page(page));

        return new InspectionHistory(
                toFacility(facility, tickets.countOpenByFacility(facilityId)),
                history.stream().map(this::toInspection).toList(),
                history.hasNext(),
                page);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "시설 점검·수리")
    public Facility saveFacility(
            Long clubId, Long facilityId, String userKey, FacilityRequest request) {
        requireManage(requireAccess(clubId, userKey));
        if (request == null) {
            throw validation("시설 정보를 입력해주세요.");
        }

        String name = text(request.name(), 120, true);
        String location = text(request.location(), 200, false);
        String checklist = text(request.checklist(), 1000, true);

        if (request.inspectionIntervalDays() == null
                || request.inspectionIntervalDays() < 1
                || request.inspectionIntervalDays() > 365) {
            throw validation("점검 주기는 1~365 사이의 정수로 입력해주세요.");
        }

        LocalDate due = date(request.firstInspectionDueDate());
        MaintenanceFacility facility =
                facilityId == null
                        ? MaintenanceFacility.builder().clubId(clubId).build()
                        : lockFacility(clubId, facilityId);

        if (facilityId == null) {
            if (request.expectedVersion() != null) {
                throw validation("새 시설에는 이전 버전을 입력하지 않습니다.");
            }
        } else {
            checkVersion(request.expectedVersion(), facility.getVersion());

            if (!request.active() && tickets.countOpenByFacility(facilityId) > 0) {
                throw conflict("열린 고장 접수를 종결한 뒤 시설을 중지해주세요.");
            }
        }

        facility.update(
                name, location, checklist, request.inspectionIntervalDays(), due, request.active());
        facilities.saveAndFlush(facility);
        activity(name, "시설 정보를 저장했습니다.");

        return toFacility(
                facility, facilityId == null ? 0 : tickets.countOpenByFacility(facilityId));
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "시설 점검")
    public Inspection inspect(
            Long clubId, Long facilityId, String userKey, InspectionRequest request) {
        ClubAccess access = requireAccess(clubId, userKey);
        requireManage(access);
        if (request == null) {
            throw validation("점검 결과를 입력해주세요.");
        }

        String key = key(request.operationKey());
        String result = text(request.resultCode(), 20, true).toUpperCase(Locale.ROOT);

        if (!Set.of("PASS", "ISSUE").contains(result)) {
            throw validation("정상 또는 이상 발견 결과를 선택해주세요.");
        }

        String note = text(request.note(), 1000, true);
        LocalDate expected = date(request.expectedDueDate());

        nonnegative(request.expectedVersion());

        MaintenanceFacility facility = lockFacility(clubId, facilityId);
        String hash =
                hash(
                        profileId(access),
                        "INSPECTION",
                        facilityId,
                        result,
                        note,
                        expected,
                        request.expectedVersion());
        MaintenanceOperation previous = previous(clubId, key, hash);

        if (previous != null) {
            return toInspection(
                    inspections.findById(previous.getMaintenanceInspectionId()).orElseThrow());
        }

        if (!facility.isActive()) {
            throw conflict("중지된 시설은 점검할 수 없습니다.");
        }

        checkVersion(request.expectedVersion(), facility.getVersion());

        if (!expected.equals(facility.getNextInspectionDueDate())) {
            throw conflict("다음 점검일이 변경되었습니다. 시설 정보를 다시 불러온 뒤 확인해주세요.");
        }

        LocalDateTime inspectedAt = LocalDateTime.now(SEOUL).truncatedTo(ChronoUnit.SECONDS);
        LocalDate nextDue = today().plusDays(facility.getInspectionIntervalDays());
        MaintenanceTicket ticket = null;

        if ("ISSUE".equals(result)) {
            ticket = newTicket(facility, access, facility.getName() + " 점검 이상", note);
        }

        MaintenanceInspection inspection =
                inspections.saveAndFlush(
                        MaintenanceInspection.builder()
                                .clubId(clubId)
                                .maintenanceFacilityId(facilityId)
                                .facilityName(facility.getName())
                                .checklist(facility.getChecklist())
                                .resultCode(result)
                                .note(note)
                                .actorClubProfileId(profileId(access))
                                .actorName(access.clubProfile().getDisplayName())
                                .inspectedAt(inspectedAt)
                                .previousDueDate(expected)
                                .nextDueDate(nextDue)
                                .maintenanceTicketId(
                                        ticket == null ? null : ticket.getMaintenanceTicketId())
                                .build());

        facility.inspect(inspectedAt, nextDue);
        saveOperation(
                clubId,
                key,
                hash,
                "INSPECTION",
                access,
                ticket == null ? null : ticket.getMaintenanceTicketId(),
                null,
                inspection.getMaintenanceInspectionId());

        if (ticket != null) {
            notifyOperators(access, ticket, "REPORT", 0);
        }

        activity(facility.getName(), "점검 결과를 기록했습니다.");

        return toInspection(inspection);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "시설 고장 접수")
    public Ticket report(Long clubId, String userKey, TicketRequest request) {
        ClubAccess access = requireAccess(clubId, userKey);

        if (request == null) {
            throw validation("고장 내용을 입력해주세요.");
        }

        String key = key(request.operationKey());
        String title = text(request.title(), 160, true);
        String description = text(request.description(), 1000, true);
        MaintenanceFacility facility = lockFacility(clubId, request.facilityId());
        String hash = hash(profileId(access), "REPORT", request.facilityId(), title, description);
        MaintenanceOperation previous = previous(clubId, key, hash);

        if (previous != null) {
            return originalReport(
                    tickets.findById(previous.getMaintenanceTicketId()).orElseThrow(), access);
        }

        if (!facility.isActive()) {
            throw conflict("현재 고장 접수를 받지 않는 시설입니다.");
        }

        MaintenanceTicket ticket = newTicket(facility, access, title, description);

        saveOperation(
                clubId, key, hash, "REPORT", access, ticket.getMaintenanceTicketId(), null, null);

        notifyOperators(access, ticket, "REPORT", 0);

        activity(facility.getName(), "고장을 접수했습니다.");

        return originalReport(ticket, access);
    }

    /**
     * 시설 수리의 배정·조치 제출·검증·재작업을 구분해 기록한다.
     *
     * 처리 규칙: 시설과 접수 행을 잠근 뒤 작업 번호·버전·행위 권한을 검증하고 각 단계의 담당자 또는 운영자에게 알린다.
     *
     * 주의: 조치 제출은 검증 대기이며 운영자의 확인이 끝나야 해결 상태가 된다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "시설 수리 처리")
    public TicketEvent command(Long clubId, Long ticketId, String userKey, EventRequest request) {
        ClubAccess access = requireAccess(clubId, userKey);

        if (request == null) {
            throw validation("처리 내용을 입력해주세요.");
        }

        String key = key(request.operationKey());
        String action = text(request.actionCode(), 30, true).toUpperCase(Locale.ROOT);
        String note = text(request.note(), 1000, true);

        nonnegative(request.expectedVersion());

        Long facilityId =
                tickets.findFacilityId(ticketId, clubId)
                        .orElseThrow(() -> notFound("MaintenanceTicket", ticketId));

        lockFacility(clubId, facilityId);

        MaintenanceTicket ticket =
                tickets.findForUpdate(ticketId, clubId)
                        .orElseThrow(() -> notFound("MaintenanceTicket", ticketId));
        boolean manage = canManage(access);

        requireCommandAccess(access, ticket, action, manage);
        if (!"ASSIGN".equals(action) && request.assigneeId() != null) {
            throw validation("담당자 배정 작업에서만 담당자를 선택해주세요.");
        }

        String hash =
                hash(
                        profileId(access),
                        "EVENT",
                        ticketId,
                        action,
                        request.expectedVersion(),
                        request.assigneeId(),
                        note);
        MaintenanceOperation previous = previous(clubId, key, hash);

        if (previous != null) {
            return toEvent(events.findById(previous.getMaintenanceEventId()).orElseThrow());
        }

        checkVersion(request.expectedVersion(), ticket.getVersion());

        if (!OPEN.contains(ticket.getStatusCode())) {
            throw conflict("이미 종결된 접수입니다. 최신 이력을 확인해주세요.");
        }

        String before = ticket.getStatusCode();
        Long assigneeId = ticket.getAssigneeClubProfileId();
        String assigneeName = ticket.getAssigneeName();
        String next;

        switch (action) {
            case "ASSIGN" -> {
                requireState(before, Set.of("RECEIVED", "IN_PROGRESS"));

                ClubProfile assignee = activeAssignee(clubId, request.assigneeId());

                assigneeId = assignee.getClubProfileId();
                assigneeName = assignee.getDisplayName();
                next = "IN_PROGRESS";
            }
            case "SUBMIT_REPAIR" -> {
                requireState(before, Set.of("IN_PROGRESS"));

                next = "AWAITING_VERIFICATION";
            }
            case "VERIFY" -> {
                requireState(before, Set.of("AWAITING_VERIFICATION"));

                next = "RESOLVED";
            }
            case "REWORK" -> {
                requireState(before, Set.of("AWAITING_VERIFICATION"));

                next = "IN_PROGRESS";
            }
            case "CANCEL" -> {
                if (!manage) {
                    requireState(before, Set.of("RECEIVED"));
                }

                next = "CANCELLED";
            }
            default -> throw validation("지원하지 않는 처리 작업입니다.");
        }

        ticket.transition(next, assigneeId, assigneeName);

        MaintenanceEvent event = saveEvent(ticket, access, action, note, before);

        saveOperation(
                clubId, key, hash, "EVENT", access, ticketId, event.getMaintenanceEventId(), null);

        if (Set.of("ASSIGN", "REWORK").contains(action) && assigneeId != null) {
            notifyPerson(assigneeId, clubId, ticket, action, event.getVersion(), false);
        }

        if ("SUBMIT_REPAIR".equals(action)) {
            notifyOperators(access, ticket, action, event.getVersion());
        }

        if (Set.of("VERIFY", "CANCEL").contains(action)) {
            notifyPerson(
                    ticket.getReporterClubProfileId(),
                    clubId,
                    ticket,
                    action,
                    event.getVersion(),
                    false);

            if (assigneeId != null && !assigneeId.equals(ticket.getReporterClubProfileId())) {
                notifyPerson(assigneeId, clubId, ticket, action, event.getVersion(), false);
            }
        }

        activity(ticket.getFacilityName(), actionLabel(action) + " 처리했습니다.");

        return toEvent(event);
    }

    private MaintenanceTicket newTicket(
            MaintenanceFacility facility, ClubAccess access, String title, String description) {
        MaintenanceTicket ticket =
                tickets.saveAndFlush(
                        MaintenanceTicket.builder()
                                .clubId(facility.getClubId())
                                .maintenanceFacilityId(facility.getMaintenanceFacilityId())
                                .facilityName(facility.getName())
                                .title(title)
                                .description(description)
                                .statusCode("RECEIVED")
                                .reporterClubProfileId(profileId(access))
                                .reporterName(access.clubProfile().getDisplayName())
                                .assigneeName("")
                                .version(0)
                                .build());

        entityManager.refresh(ticket);
        saveEvent(ticket, access, "REPORT", description, "");

        return ticket;
    }

    private MaintenanceEvent saveEvent(
            MaintenanceTicket ticket,
            ClubAccess access,
            String action,
            String note,
            String before) {
        MaintenanceEvent event =
                events.saveAndFlush(
                        MaintenanceEvent.builder()
                                .clubId(ticket.getClubId())
                                .maintenanceTicketId(ticket.getMaintenanceTicketId())
                                .actionCode(action)
                                .note(note)
                                .fromStatusCode(before)
                                .toStatusCode(ticket.getStatusCode())
                                .assigneeClubProfileId(ticket.getAssigneeClubProfileId())
                                .assigneeName(ticket.getAssigneeName())
                                .actorClubProfileId(profileId(access))
                                .actorName(access.clubProfile().getDisplayName())
                                .version(ticket.getVersion())
                                .build());

        // Reload the database timestamp without refreshing Hibernate's immutable INSERT entry.
        entityManager.detach(event);

        return events.findById(event.getMaintenanceEventId()).orElseThrow();
    }

    private MaintenanceOperation previous(Long clubId, String key, String hash) {
        MaintenanceOperation previous = operations.findForUpdate(clubId, key).orElse(null);

        if (previous != null && !hash.equals(previous.getPayloadHash())) {
            throw conflict("이미 사용한 작업 번호의 내용 또는 행위자가 다릅니다. 이전 처리 결과를 확인해주세요.");
        }

        return previous;
    }

    private void saveOperation(
            Long clubId,
            String key,
            String hash,
            String command,
            ClubAccess actor,
            Long ticketId,
            Long eventId,
            Long inspectionId) {
        try {
            operations.saveAndFlush(
                    MaintenanceOperation.builder()
                            .clubId(clubId)
                            .operationKey(key)
                            .payloadHash(hash)
                            .commandCode(command)
                            .actorClubProfileId(profileId(actor))
                            .maintenanceTicketId(ticketId)
                            .maintenanceEventId(eventId)
                            .maintenanceInspectionId(inspectionId)
                            .build());
        } catch (DataIntegrityViolationException exception) {
            throw conflict("같은 작업 번호가 이미 처리되었습니다. 처리 이력을 다시 확인해주세요.");
        }
    }

    private void requireCommandAccess(
            ClubAccess access, MaintenanceTicket ticket, String action, boolean manage) {
        switch (action) {
            case "ASSIGN", "VERIFY", "REWORK" -> requireManage(access);
            case "SUBMIT_REPAIR" -> {
                if (!manage && !profileId(access).equals(ticket.getAssigneeClubProfileId())) {
                    throw forbidden("현재 배정된 담당자만 조치 결과를 제출할 수 있습니다.");
                }
            }
            case "CANCEL" -> {
                if (!manage && !profileId(access).equals(ticket.getReporterClubProfileId())) {
                    throw forbidden("본인이 접수한 고장만 취소할 수 있습니다.");
                }
            }
            default -> throw validation("지원하지 않는 처리 작업입니다.");
        }
    }

    private ClubProfile activeAssignee(Long clubId, Long profileId) {
        if (profileId == null || profileId < 1) {
            throw validation("담당자를 선택해주세요.");
        }

        ClubProfile person =
                profiles.findById(profileId).orElseThrow(() -> notFound("ClubProfile", profileId));
        ClubMember member =
                members.findById(person.getClubMemberId())
                        .filter(row -> clubId.equals(row.getClubId()))
                        .orElseThrow(() -> notFound("ClubProfile", profileId));

        if (!"ACTIVE".equals(member.getMembershipStatus())) {
            throw conflict("현재 활동 중인 회원만 담당자로 지정할 수 있습니다.");
        }

        return person;
    }

    private MaintenanceTicket visibleTicket(Long clubId, Long id, Long profileId) {
        return tickets.findVisible(id, clubId, profileId)
                .orElseThrow(() -> notFound("MaintenanceTicket", id));
    }

    private MaintenanceFacility lockFacility(Long clubId, Long id) {
        if (id == null || id < 1) {
            throw validation("시설을 선택해주세요.");
        }

        return facilities
                .findForUpdate(id, clubId)
                .orElseThrow(() -> notFound("MaintenanceFacility", id));
    }

    private ClubAccess requireAccess(Long clubId, String userKey) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "FACILITY_MAINTENANCE", "시설 점검·수리");

        return access;
    }

    private boolean canManage(ClubAccess access) {
        return permissions.hasPermission(access, ClubCapability.MAINTENANCE_MANAGE);
    }

    private boolean canView(ClubAccess access) {
        return canManage(access)
                || permissions.hasPermission(access, ClubCapability.MAINTENANCE_VIEW);
    }

    private void requireManage(ClubAccess access) {
        if (!canManage(access)) {
            throw forbidden("시설 점검·수리를 운영할 권한이 없습니다.");
        }
    }

    private void requireView(ClubAccess access) {
        if (!canView(access)) {
            throw forbidden("시설 운영 이력을 조회할 권한이 없습니다.");
        }
    }

    private Facility toFacility(MaintenanceFacility row, long faults) {
        return new Facility(
                row.getMaintenanceFacilityId(),
                row.getName(),
                row.getLocation(),
                row.getChecklist(),
                row.getInspectionIntervalDays(),
                row.getNextInspectionDueDate(),
                time(row.getLastInspectedAt()),
                row.isActive(),
                faults,
                row.isActive() && !row.getNextInspectionDueDate().isAfter(today()),
                row.isActive() && row.getNextInspectionDueDate().isBefore(today()),
                row.getVersion());
    }

    private Ticket toTicket(MaintenanceTicket row, ClubAccess access) {
        return new Ticket(
                row.getMaintenanceTicketId(),
                row.getMaintenanceFacilityId(),
                row.getFacilityName(),
                row.getTitle(),
                row.getDescription(),
                row.getStatusCode(),
                row.getReporterName(),
                row.getAssigneeClubProfileId(),
                row.getAssigneeName(),
                profileId(access).equals(row.getReporterClubProfileId()),
                profileId(access).equals(row.getAssigneeClubProfileId()),
                row.getVersion(),
                time(row.getCreatedAt()),
                time(row.getUpdatedAt()));
    }

    private Ticket originalReport(MaintenanceTicket row, ClubAccess access) {
        return new Ticket(
                row.getMaintenanceTicketId(),
                row.getMaintenanceFacilityId(),
                row.getFacilityName(),
                row.getTitle(),
                row.getDescription(),
                "RECEIVED",
                row.getReporterName(),
                null,
                "",
                profileId(access).equals(row.getReporterClubProfileId()),
                false,
                0,
                time(row.getCreatedAt()),
                time(row.getCreatedAt()));
    }

    private TicketEvent toEvent(MaintenanceEvent row) {
        return new TicketEvent(
                row.getMaintenanceEventId(),
                row.getMaintenanceTicketId(),
                row.getActionCode(),
                row.getNote(),
                row.getFromStatusCode(),
                row.getToStatusCode(),
                row.getAssigneeClubProfileId(),
                row.getAssigneeName(),
                row.getActorName(),
                row.getActorMode(),
                row.getVersion(),
                time(row.getCreatedAt()));
    }

    private Inspection toInspection(MaintenanceInspection row) {
        return new Inspection(
                row.getMaintenanceInspectionId(),
                row.getMaintenanceFacilityId(),
                row.getFacilityName(),
                row.getChecklist(),
                row.getResultCode(),
                row.getNote(),
                row.getActorName(),
                row.getActorMode(),
                time(row.getInspectedAt()),
                row.getPreviousDueDate(),
                row.getNextDueDate(),
                row.getMaintenanceTicketId());
    }

    private void notifyOperators(
            ClubAccess access, MaintenanceTicket ticket, String action, int version) {
        accessResolver.getActiveMemberSnapshots(ticket.getClubId()).stream()
                .filter(
                        member ->
                                canManage(
                                        new ClubAccess(
                                                access.club(),
                                                member.membership(),
                                                member.clubProfile(),
                                                member.profileUser())))
                .forEach(
                        member ->
                                notifyPerson(
                                        member.clubProfile().getClubProfileId(),
                                        ticket.getClubId(),
                                        ticket,
                                        action,
                                        version,
                                        true));
    }

    private void notifyPerson(
            Long profileId,
            Long clubId,
            MaintenanceTicket ticket,
            String action,
            int version,
            boolean admin) {
        notifications.notifyClubProfile(
                profileId,
                new NotificationCommand(
                        clubId,
                        "MAINTENANCE_TICKET_STATUS",
                        "시설 " + actionLabel(action),
                        ticket.getFacilityName() + " · " + ticket.getTitle(),
                        "MAINTENANCE_TICKET",
                        ticket.getMaintenanceTicketId(),
                        "/clubs/"
                                + clubId
                                + "/"
                                + (admin ? "admin/" : "")
                                + "more/maintenance?view=tickets&status=ALL&ticketId="
                                + ticket.getMaintenanceTicketId(),
                        "maintenance:"
                                + ticket.getMaintenanceTicketId()
                                + ":"
                                + version
                                + ":"
                                + action));
    }

    private static String actionLabel(String action) {
        return switch (action) {
            case "REPORT" -> "고장 접수";
            case "ASSIGN" -> "담당 배정";
            case "SUBMIT_REPAIR" -> "조치 제출";
            case "VERIFY" -> "검증 완료";
            case "REWORK" -> "재작업 요청";
            default -> "접수 취소";
        };
    }

    private static Long profileId(ClubAccess access) {
        return access.clubProfile().getClubProfileId();
    }

    private static LocalDate today() {
        return LocalDate.now(SEOUL);
    }

    private static LocalDateTime time(LocalDateTime value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.SECONDS);
    }

    private static void activity(String name, String action) {
        ClubActivityContextHolder.setDetails(name + " · " + action, "시설 점검·수리 처리를 완료하지 못했습니다.");
    }

    private static void requireState(String state, Set<String> allowed) {
        if (!allowed.contains(state)) {
            throw conflict("현재 상태에서는 이 작업을 처리할 수 없습니다. 최신 이력을 확인해주세요.");
        }
    }

    private static void checkVersion(Integer expected, int current) {
        nonnegative(expected);

        if (expected != current || current == Integer.MAX_VALUE) {
            throw conflict("다른 작업으로 내용이 변경되었습니다. 최신 정보를 불러온 뒤 다시 확인해주세요.");
        }
    }

    private static void nonnegative(Integer value) {
        if (value == null || value < 0) {
            throw validation("이전 버전은 0 이상의 정수여야 합니다.");
        }
    }

    private static LocalDate date(LocalDate value) {
        if (value == null || value.getYear() < 2000 || value.getYear() > 2100) {
            throw validation("날짜는 2000~2100년 범위로 입력해주세요.");
        }

        return value;
    }

    private static PageRequest page(int page) {
        if (page < 0 || page > 10000) {
            throw validation("페이지 범위를 확인해주세요.");
        }

        return PageRequest.of(page, 30);
    }

    private static String search(String value) {
        return text(value, 100, false).toLowerCase(Locale.ROOT);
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
            throw validation("유효한 작업 번호가 필요합니다. 입력 창을 다시 열어주세요.");
        }

        return UUID.fromString(value.trim()).toString();
    }

    private static String hash(Object... parts) {
        StringBuilder content = new StringBuilder();

        for (Object part : parts) {
            String text = Objects.toString(part, "<null>");

            content.append(text.length()).append(':').append(text);
        }

        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(content.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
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
