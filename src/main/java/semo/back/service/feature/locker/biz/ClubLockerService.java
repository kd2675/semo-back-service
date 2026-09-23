package semo.back.service.feature.locker.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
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
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;
import semo.back.service.feature.locker.vo.LockerContracts.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubLockerService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter INPUT_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final Set<String> STATES =
            Set.of(
                    "WAITING",
                    "OFFERED",
                    "ASSIGNED",
                    "RENEWAL_PENDING",
                    "RETURN_PENDING",
                    "CLOSED",
                    "CANCELLED",
                    "REJECTED",
                    "OFFER_EXPIRED");
    private static final Set<String> OCCUPIED =
            Set.of("ASSIGNED", "RENEWAL_PENDING", "RETURN_PENDING");
    private static final Set<String> REVIEW_ACTIONS =
            Set.of(
                    "OFFER",
                    "REJECT_REQUEST",
                    "CANCEL_OFFER",
                    "EXPIRE_OFFER",
                    "APPROVE_RENEWAL",
                    "REJECT_RENEWAL",
                    "REQUEST_RETURN",
                    "CONFIRM_EMPTY");

    private final ClubRepository clubs;
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final LockerResourceRepository resources;
    private final LockerAllocationRepository allocations;
    private final LockerEventRepository events;
    private final LockerOperationRepository operations;
    private final ClubNotificationPublisher notifications;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager entityManager;

    public Home getHome(
            Long clubId,
            String userKey,
            boolean admin,
            int resourcePage,
            int allocationPage,
            String query,
            String status,
            Long allocationId) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        String search = text(query, 100, false).toLowerCase(Locale.ROOT),
                filter = text(status, 30, false).toUpperCase(Locale.ROOT);

        if (filter.isEmpty()) {
            filter = admin ? "WAITING" : "ALL";
        }

        if (!"ALL".equals(filter) && !STATES.contains(filter)) {
            throw validation("사물함 신청 상태 필터를 확인해주세요.");
        }

        var resourceFeed = resources.findFeed(clubId, admin, search, page(resourcePage));

        page(allocationPage);

        List<LockerAllocation> rows;
        boolean hasMore;

        if (allocationId != null) {
            LockerAllocation row = allocation(clubId, allocationId);

            if (!admin && !own(row, access)) {
                throw notFound("LockerAllocation", allocationId);
            }

            rows = List.of(row);
            hasMore = false;
        } else {
            var feed =
                    allocations.findFeed(
                            clubId,
                            admin ? null : id(access),
                            filter,
                            search,
                            page(allocationPage));

            rows = feed.getContent();
            hasMore = feed.hasNext();
        }

        LockerAllocation current = allocations.findCurrentOwn(clubId, id(access)).orElse(null);
        Map<Long, LockerAllocation> batch = new LinkedHashMap<>();

        rows.forEach(row -> batch.put(row.getLockerAllocationId(), row));

        if (current != null) {
            batch.put(current.getLockerAllocationId(), current);
        }

        Projection projection = projection(clubId, List.copyOf(batch.values()), rights);
        LocalDateTime now = now();
        Map<Long, String> holders = holders(clubId, resourceFeed.getContent());

        return new Home(
                clubId,
                access.club().getName(),
                rights.view(),
                rights.manage(),
                now,
                resourceFeed.stream()
                        .map(
                                row ->
                                        toResource(
                                                row,
                                                admin && rights.manage(),
                                                holders.get(row.getLockerResourceId())))
                        .toList(),
                resourceFeed.hasNext(),
                rows.stream()
                        .map(row -> toAllocation(row, access, rights, projection, now))
                        .toList(),
                hasMore,
                current == null ? null : toAllocation(current, access, rights, projection, now),
                admin
                        ? allocations.countAdminPending(clubId, now, now.toLocalDate())
                        : allocations.countOwnPending(clubId, id(access), now, now.toLocalDate()),
                admin
                        ? allocations.countAdminOverdue(clubId, now, now.toLocalDate())
                        : allocations.countOwnOverdue(clubId, id(access), now.toLocalDate()),
                current == null);
    }

    public Detail getDetail(
            Long clubId, Long allocationId, String userKey, boolean admin, int eventPage) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        LockerAllocation row = allocation(clubId, allocationId);

        visible(row, access, rights);

        Projection projection = projection(clubId, List.of(row), rights);
        var history =
                events.findByLockerAllocationIdOrderByLockerEventIdDesc(
                        allocationId, page(eventPage));
        LocalDateTime now = now();

        return new Detail(
                toAllocation(row, access, rights, projection, now),
                history.stream().map(this::toEvent).toList(),
                history.hasNext(),
                eventPage,
                rights.view(),
                rights.manage(),
                now,
                projection.waitingCount());
    }

    public ResourceDetail getResourceDetail(
            Long clubId, Long resourceId, String userKey, int eventPage) {
        ClubAccess access = access(clubId, userKey);
        Access rights = rights(access);

        requireView(rights);

        LockerResource row = resource(clubId, resourceId);
        var history =
                events.findByLockerResourceIdOrderByLockerEventIdDesc(resourceId, page(eventPage));

        return new ResourceDetail(
                toResource(row, rights.manage(), holders(clubId, List.of(row)).get(resourceId)),
                history.stream().map(this::toEvent).toList(),
                history.hasNext(),
                eventPage,
                rights.manage(),
                now());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "사물함 배정")
    public Resource saveResource(
            Long clubId, Long resourceId, String userKey, ResourceRequest body) {
        ClubAccess access = writeAccess(clubId, userKey);

        requireManage(rights(access));
        if (body == null) {
            throw validation("사물함 정보를 입력해주세요.");
        }

        LockerResource row =
                resourceId == null
                        ? LockerResource.builder().clubId(clubId).build()
                        : resource(clubId, resourceId);
        String before = resourceId == null ? "" : row.isActive() ? "ACTIVE" : "INACTIVE";

        if (resourceId == null) {
            if (body.expectedVersion() != null) {
                throw validation("새 사물함에는 이전 버전을 입력하지 않습니다.");
            }
        } else {
            version(body.expectedVersion(), row.getVersion());

            if (allocations.countHolding(clubId, resourceId) > 0) {
                throw conflict("예약·배정 중인 사물함은 변경할 수 없습니다. 비움 확인 또는 제안 해제 후 수정해주세요.");
            }

            row.incrementVersion();
        }

        String label = text(body.resourceLabel(), 80, true);

        if (body.active() == null) {
            throw validation("사물함 사용 여부를 입력해주세요.");
        }
        if (resources.countLabelConflict(clubId, resourceId, label) > 0) {
            throw conflict("같은 이름의 사물함이 있습니다. 구별되는 이름을 사용해주세요.");
        }

        row.update(
                label,
                text(body.location(), 200, false),
                text(body.description(), 2000, false),
                text(body.pickupInstructions(), 2000, true),
                body.active());
        resources.saveAndFlush(row);
        saveEvent(
                access,
                null,
                row,
                null,
                resourceId == null ? "CREATE_RESOURCE" : "UPDATE_RESOURCE",
                before,
                "사물함 정보를 저장했습니다.",
                null,
                null);
        activity();

        return toResource(row, true, null);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "사물함 배정")
    public Event requestAllocation(
            Long clubId, String userKey, RequestRequest body, boolean admin) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        if (admin) {
            requireView(rights);
        }

        if (body == null) {
            throw validation("대기 신청 사유를 입력해주세요.");
        }

        String key = key(body.operationKey()),
                note = text(body.note(), 1000, true),
                signature = hash(id(access), "REQUEST", note);
        var prior = replay(clubId, key, access, signature);

        if (prior.isPresent()) {
            return toEvent(prior.get());
        }

        if (allocations.findCurrentOwn(clubId, id(access)).isPresent()) {
            throw conflict("진행 중인 사물함 신청 또는 배정이 있습니다. 기존 내역을 먼저 확인해주세요.");
        }

        LockerAllocation row =
                allocations.saveAndFlush(
                        LockerAllocation.builder()
                                .clubId(clubId)
                                .claimantClubProfileId(id(access))
                                .memberName(name(access))
                                .requestNote(note)
                                .queuedAt(now())
                                .statusCode("WAITING")
                                .resourceLabel("")
                                .location("")
                                .pickupInstructions("")
                                .build());
        LockerEvent event = saveEvent(access, row, null, null, "REQUEST", "", note, null, null);

        saveOperation(clubId, key, signature, access, event);

        notifyEvent(event);

        activity();

        return toEvent(event);
    }

    /**
     * 사물함의 선착순 제안·수락·갱신·반납 확인을 처리한다.
     *
     * 처리 규칙: 최신 원본 이력과 버전을 확인하고 앞선 대기자 우선 제안·중복 점유 제한·대기 중 갱신 제한을 적용한다.
     *
     * 주의: 반납 요청만으로 점유를 해제하지 않고 비움 확인이 끝나야 재배정할 수 있다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "사물함 배정")
    public Event command(
            Long clubId, Long allocationId, String userKey, EventRequest body, boolean admin) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        if (admin) {
            requireView(rights);
        }

        LockerAllocation row = allocation(clubId, allocationId);

        visible(row, access, rights);

        if (body == null) {
            throw validation("처리 내용을 입력해주세요.");
        }

        Action action = action(body.actionCode());

        authorize(action, row, access, rights);
        target(action, body);

        String key = key(body.operationKey()), note = text(body.note(), 1000, true);

        nonnegative(body.expectedVersion());
        events.findByLockerEventIdAndLockerAllocationIdAndClubId(
                        body.sourceEventId(), allocationId, clubId)
                .orElseThrow(() -> notFound("LockerEvent", body.sourceEventId()));

        LockerResource resource =
                body.resourceId() != null
                        ? resource(clubId, body.resourceId())
                        : row.getLockerResourceId() == null
                                ? null
                                : resource(clubId, row.getLockerResourceId());
        LocalDate proposed = body.proposedEndsOn() == null ? null : date(body.proposedEndsOn()),
                requested = body.requestedEndsOn() == null ? null : date(body.requestedEndsOn());
        String signature =
                hash(
                        id(access),
                        allocationId,
                        action,
                        body.expectedVersion(),
                        body.sourceEventId(),
                        body.resourceId(),
                        body.expectedResourceVersion(),
                        proposed,
                        requested,
                        note);
        var prior = replay(clubId, key, access, signature);

        if (prior.isPresent()) {
            return toEvent(prior.get());
        }

        version(body.expectedVersion(), row.getVersion());

        Sources sources = sources(List.of(row)).get(allocationId);

        requireLatest(sourceFor(action, row, sources), body.sourceEventId());

        LocalDateTime now = now();
        LocalDate today = now.toLocalDate(),
                beforeEnd = row.getEndsOn(),
                beforeRequested = row.getRequestedEndsOn();
        String before = row.getStatusCode();
        boolean resourceChanged = false;

        switch (action) {
            case CANCEL_REQUEST, REJECT_REQUEST -> {
                requireState(before, Set.of("WAITING"));

                row.transition(action == Action.CANCEL_REQUEST ? "CANCELLED" : "REJECTED");
            }
            case OFFER -> {
                requireState(before, Set.of("WAITING"));
                requireMemberActive(clubId, row);
                if (!allocations
                        .findFirstByClubIdAndStatusCodeOrderByQueuedAtAscLockerAllocationIdAsc(
                                clubId, "WAITING")
                        .map(LockerAllocation::getLockerAllocationId)
                        .filter(allocationId::equals)
                        .isPresent()) {
                    throw conflict("대기 순서가 앞선 신청부터 제안해주세요. 비활성 회원의 신청도 먼저 명시적으로 처리해야 합니다.");
                }
                if (!resource.isActive()) {
                    throw conflict("사용 중인 사물함을 선택해주세요.");
                }

                version(body.expectedResourceVersion(), resource.getVersion());

                if (allocations.countHolding(clubId, resource.getLockerResourceId()) > 0) {
                    throw conflict("이미 예약·배정 중인 사물함입니다. 만료 또는 비움 확인 전에는 새로 배정할 수 없습니다.");
                }
                if (allocations.countOtherCurrent(
                                clubId, row.getClaimantClubProfileId(), allocationId)
                        > 0) {
                    throw conflict("회원의 다른 진행 중인 신청을 먼저 처리해주세요.");
                }

                LocalDateTime deadline = now.plusHours(72);

                if (!proposed.isAfter(deadline.toLocalDate())
                        || proposed.isAfter(today.plusDays(366))) {
                    throw validation("배정 종료일은 수락 기한의 다음 날 이후이며 오늘부터 366일 이내여야 합니다.");
                }

                advance(resource);
                resourceChanged = true;
                row.offer(resource, deadline, proposed);
            }
            case ACCEPT -> {
                requireState(before, Set.of("OFFERED"));
                requireOfferOpen(row, now);
                requireMemberActive(clubId, row);
                if (!resource.isActive()
                        || allocations.countHolding(clubId, resource.getLockerResourceId()) != 1
                        || allocations.countOtherCurrent(
                                        clubId, row.getClaimantClubProfileId(), allocationId)
                                > 0) {
                    throw conflict("현재 사물함과 회원의 배정 상태를 확인해주세요.");
                }

                advance(resource);
                resourceChanged = true;
                row.accept(now);
            }
            case DECLINE, CANCEL_OFFER, EXPIRE_OFFER -> {
                requireState(before, Set.of("OFFERED"));

                if (action == Action.EXPIRE_OFFER) {
                    if (!now.isAfter(row.getOfferDueAt())) {
                        throw conflict("수락 기한이 지난 제안만 만료 처리할 수 있습니다.");
                    }
                } else {
                    requireOfferOpen(row, now);
                }

                advance(resource);
                resourceChanged = true;
                row.transition(action == Action.EXPIRE_OFFER ? "OFFER_EXPIRED" : "CANCELLED");
            }
            case REQUEST_RENEWAL -> {
                requireState(before, Set.of("ASSIGNED"));
                if (!requested.isAfter(row.getEndsOn())
                        || !requested.isAfter(today)
                        || requested.isAfter(today.plusDays(366))) {
                    throw validation("갱신 종료일은 현재 종료일과 오늘보다 늦고 오늘부터 366일 이내여야 합니다.");
                }

                row.requestRenewal(requested);
            }
            case APPROVE_RENEWAL, REJECT_RENEWAL -> {
                requireState(before, Set.of("RENEWAL_PENDING"));

                if (action == Action.APPROVE_RENEWAL) {
                    requireMemberActive(clubId, row);
                    if (allocations.countByClubIdAndStatusCode(clubId, "WAITING") > 0) {
                        throw conflict("대기 중인 회원이 있어 갱신을 승인할 수 없습니다. 대기 신청을 먼저 처리해주세요.");
                    }
                    if (!row.getRequestedEndsOn().isAfter(today)
                            || !row.getRequestedEndsOn().isAfter(row.getEndsOn())) {
                        throw conflict("갱신 요청 기한이 지났습니다. 반려 후 새로운 종료일로 요청해주세요.");
                    }
                }

                row.finishRenewal(action == Action.APPROVE_RENEWAL);
            }
            case REQUEST_RETURN -> {
                requireState(before, Set.of("ASSIGNED", "RENEWAL_PENDING"));

                row.requestReturn();
            }
            case CONFIRM_EMPTY -> {
                requireState(before, Set.of("RETURN_PENDING"));

                advance(resource);
                resourceChanged = true;
                row.transition("CLOSED");
            }
        }

        row.incrementVersion();

        if (resourceChanged) {
            resources.saveAndFlush(resource);
        }

        allocations.saveAndFlush(row);

        LockerEvent event =
                saveEvent(
                        access,
                        row,
                        resource,
                        body.sourceEventId(),
                        action.name(),
                        before,
                        note,
                        beforeEnd,
                        beforeRequested);

        saveOperation(clubId, key, signature, access, event);

        notifyEvent(event);

        activity();

        return toEvent(event);
    }

    private LockerEvent saveEvent(
            ClubAccess actor,
            LockerAllocation row,
            LockerResource resource,
            Long source,
            String action,
            String before,
            String note,
            LocalDate beforeEnd,
            LocalDate beforeRequested) {
        LockerEvent event =
                events.saveAndFlush(
                        LockerEvent.builder()
                                .clubId(actor.club().getClubId())
                                .lockerAllocationId(
                                        row == null ? null : row.getLockerAllocationId())
                                .lockerResourceId(
                                        resource == null ? null : resource.getLockerResourceId())
                                .sourceEventId(source)
                                .actorClubProfileId(id(actor))
                                .claimantClubProfileId(
                                        row == null ? null : row.getClaimantClubProfileId())
                                .actorName(name(actor))
                                .memberName(row == null ? "" : row.getMemberName())
                                .actionCode(action)
                                .fromStatusCode(before)
                                .toStatusCode(
                                        row == null
                                                ? resource.isActive() ? "ACTIVE" : "INACTIVE"
                                                : row.getStatusCode())
                                .note(note)
                                .resourceLabel(resource == null ? "" : resource.getResourceLabel())
                                .location(resource == null ? "" : resource.getLocation())
                                .description(resource == null ? "" : resource.getDescription())
                                .pickupInstructions(
                                        resource == null ? "" : resource.getPickupInstructions())
                                .resourceActive(resource == null ? null : resource.isActive())
                                .resourceVersion(resource == null ? null : resource.getVersion())
                                .queuedAt(row == null ? null : row.getQueuedAt())
                                .offerDueAt(row == null ? null : row.getOfferDueAt())
                                .proposedEndsOn(row == null ? null : row.getProposedEndsOn())
                                .assignedAt(row == null ? null : row.getAssignedAt())
                                .beforeEndsOn(beforeEnd)
                                .afterEndsOn(row == null ? null : row.getEndsOn())
                                .beforeRequestedEndsOn(beforeRequested)
                                .afterRequestedEndsOn(row == null ? null : row.getRequestedEndsOn())
                                .version(row == null ? resource.getVersion() : row.getVersion())
                                .build());

        entityManager.detach(event);

        return events.findById(event.getLockerEventId()).orElseThrow();
    }

    private Optional<LockerEvent> replay(
            Long clubId, String key, ClubAccess actor, String signature) {
        var prior = operations.findByClubIdAndOperationKey(clubId, key);

        if (prior.isEmpty()) {
            return Optional.empty();
        }

        if (!id(actor).equals(prior.get().getActorClubProfileId())
                || !signature.equals(prior.get().getPayloadHash())) {
            throw conflict("같은 작업 번호로 다른 내용을 처리할 수 없습니다.");
        }

        return Optional.of(events.findById(prior.get().getLockerEventId()).orElseThrow());
    }

    private void saveOperation(
            Long clubId, String key, String signature, ClubAccess actor, LockerEvent event) {
        operations.saveAndFlush(
                LockerOperation.builder()
                        .clubId(clubId)
                        .operationKey(key)
                        .payloadHash(signature)
                        .actorClubProfileId(id(actor))
                        .lockerEventId(event.getLockerEventId())
                        .build());
    }

    private record Sources(
            Long request, Long offer, Long term, Long renewal, Long returned, String reviewNote) {}

    private Map<Long, Sources> sources(List<LockerAllocation> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }

        var latest =
                events
                        .findLatestSources(
                                rows.stream().map(LockerAllocation::getLockerAllocationId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(LockerEvent::getLockerAllocationId));

        return rows.stream()
                .collect(
                        Collectors.toMap(
                                LockerAllocation::getLockerAllocationId,
                                row -> {
                                    List<LockerEvent> all =
                                            latest.getOrDefault(
                                                    row.getLockerAllocationId(), List.of());

                                    return new Sources(
                                            latestId(all, Set.of("REQUEST")),
                                            latestId(all, Set.of("OFFER")),
                                            latestId(all, Set.of("ACCEPT", "APPROVE_RENEWAL")),
                                            latestId(all, Set.of("REQUEST_RENEWAL")),
                                            latestId(all, Set.of("REQUEST_RETURN")),
                                            all.stream()
                                                    .filter(
                                                            event ->
                                                                    REVIEW_ACTIONS.contains(
                                                                            event.getActionCode()))
                                                    .max(
                                                            Comparator.comparing(
                                                                    LockerEvent::getLockerEventId))
                                                    .map(LockerEvent::getNote)
                                                    .orElse(""));
                                }));
    }

    private static Long latestId(List<LockerEvent> rows, Set<String> actions) {
        return rows.stream()
                .filter(row -> actions.contains(row.getActionCode()))
                .map(LockerEvent::getLockerEventId)
                .max(Long::compare)
                .orElse(null);
    }

    private static Long sourceFor(Action action, LockerAllocation row, Sources sources) {
        if (sources == null) {
            return null;
        }

        return switch (action) {
            case OFFER, CANCEL_REQUEST, REJECT_REQUEST -> sources.request();
            case ACCEPT, DECLINE, CANCEL_OFFER, EXPIRE_OFFER -> sources.offer();
            case REQUEST_RENEWAL -> sources.term();
            case APPROVE_RENEWAL, REJECT_RENEWAL -> sources.renewal();
            case REQUEST_RETURN ->
                    "RENEWAL_PENDING".equals(row.getStatusCode())
                            ? sources.renewal()
                            : sources.term();
            case CONFIRM_EMPTY -> sources.returned();
        };
    }

    private record Projection(
            Map<Long, Sources> sources,
            Map<Long, Long> positions,
            Set<Long> active,
            long waitingCount) {}

    private Projection projection(Long clubId, List<LockerAllocation> rows, Access rights) {
        Map<Long, Long> positions =
                rows.isEmpty()
                        ? Map.of()
                        : allocations
                                .findQueuePositions(
                                        rows.stream()
                                                .map(LockerAllocation::getLockerAllocationId)
                                                .toList())
                                .stream()
                                .collect(
                                        Collectors.toMap(
                                                LockerAllocationRepository.QueuePosition
                                                        ::getAllocationId,
                                                LockerAllocationRepository.QueuePosition
                                                        ::getQueuePosition));
        Set<Long> active =
                rows.isEmpty()
                        ? Set.of()
                        : Set.copyOf(
                                allocations.findActiveProfiles(
                                        clubId,
                                        rows.stream()
                                                .map(LockerAllocation::getClaimantClubProfileId)
                                                .distinct()
                                                .toList()));

        return new Projection(
                sources(rows),
                positions,
                active,
                rights.view() ? allocations.countByClubIdAndStatusCode(clubId, "WAITING") : 0);
    }

    private Map<Long, String> holders(Long clubId, List<LockerResource> rows) {
        return rows.isEmpty()
                ? Map.of()
                : allocations
                        .findHolders(
                                clubId,
                                rows.stream().map(LockerResource::getLockerResourceId).toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        LockerAllocation::getLockerResourceId,
                                        row ->
                                                "OFFERED".equals(row.getStatusCode())
                                                        ? "RESERVED"
                                                        : "OCCUPIED"));
    }

    private Resource toResource(LockerResource row, boolean manage, String holder) {
        return new Resource(
                row.getLockerResourceId(),
                row.getResourceLabel(),
                row.getLocation(),
                row.getDescription(),
                row.getPickupInstructions(),
                row.isActive(),
                row.getVersion(),
                holder == null ? "AVAILABLE" : holder,
                manage && holder == null ? List.of("UPDATE") : List.of());
    }

    private Allocation toAllocation(
            LockerAllocation row,
            ClubAccess actor,
            Access rights,
            Projection p,
            LocalDateTime now) {
        boolean mine = own(row, actor),
                active = p.active().contains(row.getClaimantClubProfileId());
        String state = row.getStatusCode();
        Long position = p.positions().get(row.getLockerAllocationId());
        Sources source = p.sources().get(row.getLockerAllocationId());
        boolean expired = "OFFERED".equals(state) && now.isAfter(row.getOfferDueAt()),
                overdue = OCCUPIED.contains(state) && row.getEndsOn().isBefore(now.toLocalDate());
        List<String> actions = new ArrayList<>();

        switch (state) {
            case "WAITING" -> {
                if (mine) {
                    actions.add("CANCEL_REQUEST");
                }

                if (rights.manage()) {
                    actions.add("REJECT_REQUEST");

                    if (active && Objects.equals(position, 1L)) {
                        actions.add("OFFER");
                    }
                }
            }
            case "OFFERED" -> {
                if (!expired && mine) {
                    actions.addAll(List.of("ACCEPT", "DECLINE"));
                }

                if (rights.manage()) {
                    actions.add(expired ? "EXPIRE_OFFER" : "CANCEL_OFFER");
                }
            }
            case "ASSIGNED" -> {
                if (mine) {
                    actions.add("REQUEST_RENEWAL");
                }

                if (mine || rights.manage()) {
                    actions.add("REQUEST_RETURN");
                }
            }
            case "RENEWAL_PENDING" -> {
                if (rights.manage()) {
                    if (active
                            && p.waitingCount() == 0
                            && row.getRequestedEndsOn().isAfter(now.toLocalDate())
                            && row.getRequestedEndsOn().isAfter(row.getEndsOn())) {
                        actions.add("APPROVE_RENEWAL");
                    }

                    actions.add("REJECT_RENEWAL");
                }

                if (mine || rights.manage()) {
                    actions.add("REQUEST_RETURN");
                }
            }
            case "RETURN_PENDING" -> {
                if (rights.manage()) {
                    actions.add("CONFIRM_EMPTY");
                }
            }
            default -> {}
        }

        return new Allocation(
                row.getLockerAllocationId(),
                row.getClaimantClubProfileId(),
                row.getMemberName(),
                mine,
                active,
                state,
                row.getVersion(),
                row.getRequestNote(),
                row.getQueuedAt(),
                position,
                row.getLockerResourceId(),
                row.getResourceLabel(),
                row.getLocation(),
                row.getPickupInstructions(),
                row.getOfferDueAt(),
                row.getProposedEndsOn(),
                row.getAssignedAt(),
                row.getEndsOn(),
                row.getRequestedEndsOn(),
                source.request(),
                source.offer(),
                source.term(),
                source.renewal(),
                source.returned(),
                source.reviewNote(),
                expired,
                overdue,
                time(row.getCreatedAt()),
                time(row.getUpdatedAt()),
                actions);
    }

    private Event toEvent(LockerEvent row) {
        return new Event(
                row.getLockerEventId(),
                row.getLockerAllocationId(),
                row.getLockerResourceId(),
                row.getSourceEventId(),
                row.getActionCode(),
                row.getFromStatusCode(),
                row.getToStatusCode(),
                row.getNote(),
                row.getActorName(),
                row.getActorMode(),
                row.getMemberName(),
                row.getResourceLabel(),
                row.getLocation(),
                row.getDescription(),
                row.getPickupInstructions(),
                row.getResourceActive(),
                row.getResourceVersion(),
                row.getQueuedAt(),
                row.getOfferDueAt(),
                row.getProposedEndsOn(),
                row.getAssignedAt(),
                row.getBeforeEndsOn(),
                row.getAfterEndsOn(),
                row.getBeforeRequestedEndsOn(),
                row.getAfterRequestedEndsOn(),
                row.getVersion(),
                time(row.getCreatedAt()));
    }

    private void notifyEvent(LockerEvent event) {
        if (event.getClaimantClubProfileId() == null) {
            return;
        }

        notifications.notifyClubProfile(
                event.getClaimantClubProfileId(),
                new NotificationCommand(
                        event.getClubId(),
                        "LOCKER_STATUS",
                        "사물함 배정 처리 알림",
                        "사물함 신청 또는 배정 상태가 변경되었습니다. 내 신청 내용을 확인해주세요.",
                        "LOCKER_ALLOCATION",
                        event.getLockerAllocationId(),
                        "/clubs/"
                                + event.getClubId()
                                + "/more/lockers?status=ALL&allocationId="
                                + event.getLockerAllocationId(),
                        "locker-event:" + event.getLockerEventId()));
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
        boolean manage = permissions.hasPermission(access, ClubCapability.LOCKER_MANAGE);

        return new Access(
                manage || permissions.hasPermission(access, ClubCapability.LOCKER_VIEW), manage);
    }

    private ClubAccess writeAccess(Long clubId, String key) {
        clubs.findForUpdate(clubId)
                .filter(Club::isActive)
                .orElseThrow(() -> notFound("Club", clubId));

        return access(clubId, key);
    }

    private ClubAccess access(Long clubId, String key) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, key);

        features.requireFeatureEnabled(clubId, "LOCKER_ALLOCATION", "사물함 배정");

        return access;
    }

    private LockerResource resource(Long clubId, Long id) {
        positive(id);

        return resources
                .findByLockerResourceIdAndClubId(id, clubId)
                .orElseThrow(() -> notFound("LockerResource", id));
    }

    private LockerAllocation allocation(Long clubId, Long id) {
        positive(id);

        return allocations
                .findByLockerAllocationIdAndClubId(id, clubId)
                .orElseThrow(() -> notFound("LockerAllocation", id));
    }

    private static void visible(LockerAllocation row, ClubAccess actor, Access rights) {
        if (!rights.view() && !own(row, actor)) {
            throw notFound("LockerAllocation", row.getLockerAllocationId());
        }
    }

    private static boolean own(LockerAllocation row, ClubAccess actor) {
        return id(actor).equals(row.getClaimantClubProfileId());
    }

    private static void requireOwn(LockerAllocation row, ClubAccess actor) {
        if (!own(row, actor)) {
            throw forbidden("본인의 신청 또는 배정만 처리할 수 있습니다.");
        }
    }

    private static void requireView(Access rights) {
        if (!rights.view()) {
            throw forbidden("사물함 운영 조회 권한이 필요합니다.");
        }
    }

    private static void requireManage(Access rights) {
        if (!rights.manage()) {
            throw forbidden("사물함 운영 권한이 필요합니다.");
        }
    }

    private static void authorize(
            Action action, LockerAllocation row, ClubAccess actor, Access rights) {
        switch (action) {
            case CANCEL_REQUEST, ACCEPT, DECLINE, REQUEST_RENEWAL -> requireOwn(row, actor);
            case REQUEST_RETURN -> {
                if (!rights.manage()) {
                    requireOwn(row, actor);
                }
            }
            default -> requireManage(rights);
        }
    }

    private void requireMemberActive(Long clubId, LockerAllocation row) {
        if (!allocations
                .findActiveProfiles(clubId, List.of(row.getClaimantClubProfileId()))
                .contains(row.getClaimantClubProfileId())) {
            throw conflict("현재 활성 회원만 제안·수락 또는 갱신 승인할 수 있습니다. 기존 신청은 반려하거나 반환 처리해주세요.");
        }
    }

    private static void target(Action action, EventRequest body) {
        positive(body.sourceEventId());

        if (body.resourceId() != null) {
            positive(body.resourceId());
        }

        if (body.expectedResourceVersion() != null) {
            nonnegative(body.expectedResourceVersion());
        }

        boolean valid =
                switch (action) {
                    case OFFER ->
                            body.resourceId() != null
                                    && body.expectedResourceVersion() != null
                                    && body.proposedEndsOn() != null
                                    && body.requestedEndsOn() == null;
                    case REQUEST_RENEWAL ->
                            body.resourceId() == null
                                    && body.expectedResourceVersion() == null
                                    && body.proposedEndsOn() == null
                                    && body.requestedEndsOn() != null;
                    default ->
                            body.resourceId() == null
                                    && body.expectedResourceVersion() == null
                                    && body.proposedEndsOn() == null
                                    && body.requestedEndsOn() == null;
                };

        if (!valid) {
            throw validation("이 작업에 필요한 사물함·기한 입력만 정확히 선택해주세요.");
        }
    }

    private static Action action(String value) {
        try {
            return Action.valueOf(text(value, 30, true).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw validation("지원하지 않는 사물함 처리입니다.");
        }
    }

    private static void requireLatest(Long expected, Long actual) {
        if (expected == null || !expected.equals(actual)) {
            throw conflict("처리할 원본이 변경되었습니다. 최신 제안·갱신·반환 이력을 확인해주세요.");
        }
    }

    private static void requireState(String state, Set<String> allowed) {
        if (!allowed.contains(state)) {
            throw conflict("현재 상태에서는 처리할 수 없습니다. 최신 신청 이력을 확인해주세요.");
        }
    }

    private static void requireOfferOpen(LockerAllocation row, LocalDateTime now) {
        if (now.isAfter(row.getOfferDueAt())) {
            throw conflict("제안 수락 기한이 지났습니다. 운영자의 만료 처리가 필요합니다.");
        }
    }

    private static LocalDate date(String value) {
        try {
            if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}")) {
                throw validation("날짜는 연-월-일 형식으로 입력해주세요.");
            }

            LocalDate result = LocalDate.parse(value, INPUT_DATE);

            if (result.getYear() < 2000 || result.getYear() > 2100) {
                throw validation("날짜는 2000~2100년 범위여야 합니다.");
            }

            return result;
        } catch (DateTimeParseException exception) {
            throw validation("유효한 날짜를 입력해주세요.");
        }
    }

    private static void positive(Long value) {
        if (value == null || value < 1) {
            throw validation("유효한 대상을 선택해주세요.");
        }
    }

    private static void nonnegative(Integer value) {
        if (value == null || value < 0) {
            throw validation("이전 버전은 0 이상의 정수여야 합니다.");
        }
    }

    private static void version(Integer expected, int current) {
        nonnegative(expected);

        if (expected != current || current == Integer.MAX_VALUE) {
            throw conflict("다른 작업으로 내용이 변경되었습니다. 최신 정보를 확인해주세요.");
        }
    }

    private static void advance(LockerResource row) {
        if (row.getVersion() == Integer.MAX_VALUE) {
            throw conflict("사물함 변경 한도를 확인해주세요.");
        }

        row.incrementVersion();
    }

    private static Long id(ClubAccess access) {
        return access.clubProfile().getClubProfileId();
    }

    private static String name(ClubAccess access) {
        return access.clubProfile().getDisplayName();
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(SEOUL).truncatedTo(ChronoUnit.MINUTES);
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
        ClubActivityContextHolder.setDetails("사물함 신청·배정 기록을 처리했습니다.", "사물함 처리를 완료하지 못했습니다.");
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
