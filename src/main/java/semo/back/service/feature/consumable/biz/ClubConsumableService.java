package semo.back.service.feature.consumable.biz;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.ConsumableItem;
import semo.back.service.database.pub.entity.ConsumableMovement;
import semo.back.service.database.pub.entity.ConsumableRequest;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ConsumableItemRepository;
import semo.back.service.database.pub.repository.ConsumableMovementRepository;
import semo.back.service.database.pub.repository.ConsumableRequestRepository;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.consumable.vo.ConsumableContracts.*;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubConsumableService {
    private static final int MAX_QUANTITY = 1_000_000;
    private static final Set<String> STATUSES =
            Set.of("ALL", "REQUESTED", "FULFILLED", "REJECTED", "CANCELLED");

    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ConsumableItemRepository items;
    private final ConsumableRequestRepository requests;
    private final ConsumableMovementRepository movements;
    private final ClubProfileRepository profiles;
    private final ClubNotificationPublisher notifications;

    public Home getHome(
            Long clubId,
            String userKey,
            boolean admin,
            int itemPage,
            int page,
            String itemQuery,
            String requestQuery,
            String status,
            boolean includeInactive,
            boolean lowStockOnly,
            Long requestId) {
        ClubAccess access = requireAccess(clubId, userKey);

        if (admin) {
            requireView(access);
        }

        PageRequest requestPage = paging(page);
        String normalizedStatus = text(status, 20, true).toUpperCase(Locale.ROOT);

        if (!STATUSES.contains(normalizedStatus)) {
            throw validation("신청 상태 필터를 확인해주세요.");
        }

        String search = search(requestQuery);
        var catalog =
                items.findCatalog(
                        clubId,
                        admin && includeInactive,
                        lowStockOnly,
                        search(itemQuery),
                        paging(itemPage));
        Long scope = admin ? null : access.clubProfile().getClubProfileId();
        List<ConsumableRequest> rows;
        boolean hasMore;

        if (requestId != null) {
            rows =
                    List.of(
                            requests.findVisible(requestId, clubId, scope)
                                    .orElseThrow(() -> notFound("ConsumableRequest", requestId)));
            hasMore = false;
        } else {
            var feed = requests.findFeed(clubId, scope, normalizedStatus, search, requestPage);

            rows = feed.getContent();
            hasMore = feed.hasNext();
        }

        Map<Long, ClubProfile> people =
                profileMap(
                        rows.stream().map(ConsumableRequest::getRequesterClubProfileId).toList());

        return new Home(
                clubId,
                access.club().getName(),
                canView(access),
                admin && canManage(access),
                catalog.stream().map(this::toItem).toList(),
                catalog.hasNext(),
                rows.stream()
                        .map(
                                row ->
                                        toRequest(
                                                row,
                                                people.get(row.getRequesterClubProfileId()),
                                                access))
                        .toList(),
                hasMore,
                requests.countPending(clubId, scope),
                items.countLowStock(clubId));
    }

    public MovementHistory getMovements(Long clubId, Long itemId, String userKey, int page) {
        requireView(requireAccess(clubId, userKey));

        ConsumableItem item =
                items.findByConsumableItemIdAndClubId(itemId, clubId)
                        .orElseThrow(() -> notFound("ConsumableItem", itemId));
        var rows =
                movements.findByClubIdAndConsumableItemIdOrderByConsumableMovementIdDesc(
                        clubId, itemId, paging(page));
        var people =
                profileMap(rows.stream().map(ConsumableMovement::getActorClubProfileId).toList());

        return new MovementHistory(
                toItem(item),
                rows.stream()
                        .map(row -> toMovement(row, people.get(row.getActorClubProfileId())))
                        .toList(),
                rows.hasNext(),
                page);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "소모품 재고")
    public Item saveItem(Long clubId, Long itemId, String userKey, CatalogRequest request) {
        requireManage(requireAccess(clubId, userKey));
        if (request == null) {
            throw validation("품목 내용을 입력해주세요.");
        }

        String name = text(request.name(), 120, true);
        String unit = text(request.unit(), 20, true);
        int threshold = quantity(request.lowStockThreshold(), 0);
        ConsumableItem item =
                itemId == null
                        ? ConsumableItem.builder().clubId(clubId).quantity(0).build()
                        : lockItem(clubId, itemId);

        if (itemId != null) {
            if (!request.active() && !requests.findPendingForUpdate(itemId, null).isEmpty()) {
                throw conflict("지급 대기 신청을 먼저 반려하거나 취소한 뒤 품목을 중지해주세요.");
            }
            if (!unit.equals(item.getUnit())
                    && (requests.existsByConsumableItemId(itemId)
                            || movements.existsByConsumableItemId(itemId))) {
                throw conflict("이력이 있는 품목의 단위는 변경할 수 없습니다. 다른 단위는 새 품목으로 등록해주세요.");
            }
        }

        item.update(
                name,
                text(request.description(), 1000, false),
                text(request.location(), 200, false),
                unit,
                threshold,
                request.active());
        items.saveAndFlush(item);
        activity(name, "품목 정보를 저장했습니다.");

        return toItem(item);
    }

    /**
     * 소모품 입고 또는 실사 조정을 재고 원장과 함께 기록한다.
     *
     * 처리 규칙: 품목 잠금 아래 작업 번호와 요청 내용을 대조해 재시도를 복구하며 실사 조정은 사용자가 확인한 기준 재고와 현재 수량이 같아야 한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "소모품 입출고")
    public Movement addMovement(Long clubId, Long itemId, String userKey, MovementRequest request) {
        ClubAccess access = requireAccess(clubId, userKey);
        requireManage(access);
        if (request == null) {
            throw validation("입고 또는 실사 내용을 입력해주세요.");
        }

        String operationKey = operationKey(request.operationKey());
        String type = text(request.typeCode(), 20, true).toUpperCase(Locale.ROOT);

        if (!Set.of("RECEIPT", "ADJUSTMENT").contains(type)) {
            throw validation("입고 또는 실사 조정 유형을 선택해주세요.");
        }

        int amount = quantity(request.quantity(), "RECEIPT".equals(type) ? 1 : 0);
        String reason = text(request.reason(), 500, true);

        if ("ADJUSTMENT".equals(type)) {
            quantity(request.expectedQuantity(), 0);
        } else if (request.expectedQuantity() != null) {
            throw validation("입고에는 실사 기준 수량을 입력하지 않습니다.");
        }

        ConsumableItem item = lockItem(clubId, itemId);
        ConsumableMovement previous =
                movements.findOperationForUpdate(clubId, operationKey).orElse(null);

        if (previous != null) {
            if (!itemId.equals(previous.getConsumableItemId())
                    || !type.equals(previous.getTypeCode())
                    || previous.getQuantity() != amount
                    || !Objects.equals(previous.getExpectedQuantity(), request.expectedQuantity())
                    || !reason.equals(previous.getReason())) {
                throw conflict("이미 사용한 작업 번호의 내용이 다릅니다. 이전 처리 결과를 확인해주세요.");
            }

            return toMovement(
                    previous, profiles.findById(previous.getActorClubProfileId()).orElse(null));
        }

        if (!item.isActive()) {
            throw conflict("중지된 품목은 다시 사용하도록 변경한 뒤 재고를 처리해주세요.");
        }
        if ("ADJUSTMENT".equals(type) && item.getQuantity() != request.expectedQuantity()) {
            throw conflict("실사 기준 재고가 변경되었습니다. 현재 수량을 다시 불러온 뒤 확인해주세요.");
        }

        int next = "RECEIPT".equals(type) ? item.getQuantity() + amount : amount;

        if (next > MAX_QUANTITY) {
            throw conflict("재고는 최대 1,000,000까지 보관할 수 있습니다.");
        }

        int delta = next - item.getQuantity();

        if (delta == 0) {
            throw validation("현재 재고와 실사 수량이 같습니다.");
        }

        ConsumableMovement movement =
                movement(
                        item,
                        access,
                        type,
                        operationKey,
                        amount,
                        request.expectedQuantity(),
                        delta,
                        next,
                        reason,
                        null);

        item.changeQuantity(next);
        saveMovement(movement);
        activity(item.getName(), "RECEIPT".equals(type) ? "입고를 기록했습니다." : "실사 결과를 기록했습니다.");

        return toMovement(movement, access.clubProfile());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "소모품 지급 신청")
    public RequestRow createRequest(Long clubId, String userKey, RequestCreate request) {
        ClubAccess access = requireAccess(clubId, userKey);

        if (request == null) {
            throw validation("신청 내용을 입력해주세요.");
        }

        int amount = quantity(request.quantity(), 1);
        String purpose = text(request.purpose(), 500, true);
        ConsumableItem item = lockItem(clubId, request.itemId());

        if (!item.isActive()) {
            throw conflict("현재 지급 신청을 받지 않는 품목입니다.");
        }
        if (!requests.findPendingForUpdate(
                        item.getConsumableItemId(), access.clubProfile().getClubProfileId())
                .isEmpty()) {
            throw conflict("이 품목에 처리 중인 내 신청이 있습니다. 처리 결과를 기다리거나 기존 신청을 취소해주세요.");
        }

        ConsumableRequest row =
                requests.saveAndFlush(
                        ConsumableRequest.builder()
                                .clubId(clubId)
                                .consumableItemId(item.getConsumableItemId())
                                .requesterClubProfileId(access.clubProfile().getClubProfileId())
                                .itemName(item.getName())
                                .unit(item.getUnit())
                                .quantity(amount)
                                .purpose(purpose)
                                .statusCode("REQUESTED")
                                .reviewNote("")
                                .build());

        notifyOperators(access, row, "REQUESTED");

        activity(item.getName(), "소모품 지급을 신청했습니다.");

        return toRequest(row, access.clubProfile(), access);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "소모품 지급 처리")
    public RequestRow changeStatus(
            Long clubId,
            Long requestId,
            String userKey,
            StatusRequest request,
            boolean selfCancel) {
        ClubAccess access = requireAccess(clubId, userKey);

        if (!selfCancel) {
            requireManage(access);
        }

        String next =
                selfCancel
                        ? "CANCELLED"
                        : text(request == null ? null : request.statusCode(), 20, true)
                                .toUpperCase(Locale.ROOT);

        if (!selfCancel && !Set.of("FULFILLED", "REJECTED").contains(next)) {
            throw validation("지급 또는 반려 처리를 선택해주세요.");
        }

        String note = selfCancel ? "신청자 취소" : text(request.note(), 500, "REJECTED".equals(next));
        Long itemId =
                requests.findItemId(requestId, clubId)
                        .orElseThrow(() -> notFound("ConsumableRequest", requestId));
        ConsumableItem item = lockItem(clubId, itemId);
        ConsumableRequest row =
                requests.findForUpdate(requestId, clubId)
                        .orElseThrow(() -> notFound("ConsumableRequest", requestId));

        if (selfCancel
                && !row.getRequesterClubProfileId()
                        .equals(access.clubProfile().getClubProfileId())) {
            throw new SemoException.ForbiddenException("본인의 지급 신청만 취소할 수 있습니다.");
        }

        if (!"REQUESTED".equals(row.getStatusCode())) {
            if (next.equals(row.getStatusCode()) && note.equals(row.getReviewNote())) {
                return toRequest(
                        row,
                        profiles.findById(row.getRequesterClubProfileId()).orElse(null),
                        access);
            }

            throw conflict("이미 종결된 신청입니다. 최신 처리 결과를 확인해주세요.");
        }

        if ("FULFILLED".equals(next)) {
            if (!item.isActive()) {
                throw conflict("중지된 품목은 지급할 수 없습니다.");
            }
            if (item.getQuantity() < row.getQuantity()) {
                throw conflict("지급할 재고가 부족합니다. 입고 후 다시 처리해주세요.");
            }

            int balance = item.getQuantity() - row.getQuantity();

            saveMovement(
                    movement(
                            item,
                            access,
                            "FULFILLMENT",
                            "request:" + requestId,
                            row.getQuantity(),
                            null,
                            -row.getQuantity(),
                            balance,
                            note.isEmpty() ? "지급 신청 처리" : note,
                            requestId));
            item.changeQuantity(balance);
        }

        row.complete(next, note, access.clubProfile().getClubProfileId());

        if (selfCancel) {
            notifyOperators(access, row, next);
        } else {
            notifications.notifyClubProfile(
                    row.getRequesterClubProfileId(), notification(clubId, row, next, false));
        }

        activity(item.getName(), label(next) + " 처리했습니다.");

        return toRequest(
                row, profiles.findById(row.getRequesterClubProfileId()).orElse(null), access);
    }

    private ConsumableMovement movement(
            ConsumableItem item,
            ClubAccess actor,
            String type,
            String key,
            int amount,
            Integer expected,
            int delta,
            int balance,
            String reason,
            Long requestId) {
        return ConsumableMovement.builder()
                .clubId(item.getClubId())
                .consumableItemId(item.getConsumableItemId())
                .itemName(item.getName())
                .unit(item.getUnit())
                .typeCode(type)
                .operationKey(key)
                .quantity(amount)
                .expectedQuantity(expected)
                .delta(delta)
                .balanceAfter(balance)
                .reason(reason)
                .consumableRequestId(requestId)
                .actorClubProfileId(actor.clubProfile().getClubProfileId())
                .build();
    }

    private void saveMovement(ConsumableMovement movement) {
        try {
            movements.saveAndFlush(movement);
        } catch (DataIntegrityViolationException exception) {
            throw conflict("이 작업 번호 또는 지급 신청은 이미 처리되었습니다. 처리 내역을 다시 확인해주세요.");
        }
    }

    private ClubAccess requireAccess(Long clubId, String userKey) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "CONSUMABLE_STOCK", "소모품 재고");

        return access;
    }

    private boolean canManage(ClubAccess access) {
        return permissions.hasPermission(access, ClubCapability.CONSUMABLE_MANAGE);
    }

    private boolean canView(ClubAccess access) {
        return canManage(access)
                || permissions.hasPermission(access, ClubCapability.CONSUMABLE_VIEW);
    }

    private void requireManage(ClubAccess access) {
        if (!canManage(access)) {
            throw new SemoException.ForbiddenException("소모품 재고를 운영할 권한이 없습니다.");
        }
    }

    private void requireView(ClubAccess access) {
        if (!canView(access)) {
            throw new SemoException.ForbiddenException("소모품 운영 내역을 조회할 권한이 없습니다.");
        }
    }

    private ConsumableItem lockItem(Long clubId, Long itemId) {
        if (itemId == null || itemId < 1) {
            throw validation("품목을 선택해주세요.");
        }

        return items.findForUpdate(itemId, clubId)
                .orElseThrow(() -> notFound("ConsumableItem", itemId));
    }

    private Map<Long, ClubProfile> profileMap(List<Long> ids) {
        return profiles.findAllById(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(ClubProfile::getClubProfileId, Function.identity()));
    }

    private Item toItem(ConsumableItem item) {
        return new Item(
                item.getConsumableItemId(),
                item.getName(),
                item.getDescription(),
                item.getLocation(),
                item.getUnit(),
                item.getQuantity(),
                item.getLowStockThreshold(),
                item.isActive(),
                item.isActive() && item.getQuantity() <= item.getLowStockThreshold());
    }

    private RequestRow toRequest(ConsumableRequest row, ClubProfile person, ClubAccess access) {
        return new RequestRow(
                row.getConsumableRequestId(),
                row.getConsumableItemId(),
                row.getItemName(),
                row.getUnit(),
                row.getQuantity(),
                row.getPurpose(),
                row.getStatusCode(),
                person == null ? "탈퇴한 회원" : person.getDisplayName(),
                row.getReviewNote(),
                row.getCreatedAt(),
                row.getProcessedAt(),
                row.getRequesterClubProfileId().equals(access.clubProfile().getClubProfileId()));
    }

    private Movement toMovement(ConsumableMovement row, ClubProfile actor) {
        return new Movement(
                row.getConsumableMovementId(),
                row.getConsumableItemId(),
                row.getItemName(),
                row.getUnit(),
                row.getTypeCode(),
                row.getDelta(),
                row.getBalanceAfter(),
                row.getReason(),
                row.getConsumableRequestId(),
                actor == null ? "탈퇴한 회원" : actor.getDisplayName(),
                row.getActorMode(),
                row.getCreatedAt());
    }

    private void notifyOperators(ClubAccess access, ConsumableRequest row, String status) {
        accessResolver.getActiveMemberSnapshots(access.club().getClubId()).stream()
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
                                notifications.notifyClubProfile(
                                        member.clubProfile().getClubProfileId(),
                                        notification(
                                                access.club().getClubId(), row, status, true)));
    }

    private NotificationCommand notification(
            Long clubId, ConsumableRequest row, String status, boolean admin) {
        return new NotificationCommand(
                clubId,
                "CONSUMABLE_REQUEST_STATUS",
                "소모품 지급 " + label(status),
                row.getItemName()
                        + " · "
                        + row.getQuantity()
                        + row.getUnit()
                        + " · "
                        + label(status),
                "CONSUMABLE_REQUEST",
                row.getConsumableRequestId(),
                "/clubs/"
                        + clubId
                        + "/"
                        + (admin ? "admin/" : "")
                        + "more/consumables?view=requests&status=ALL&requestId="
                        + row.getConsumableRequestId(),
                "consumable-request:" + row.getConsumableRequestId() + ":" + status);
    }

    private static String label(String status) {
        return switch (status) {
            case "REQUESTED" -> "신청";
            case "FULFILLED" -> "지급 완료";
            case "REJECTED" -> "반려";
            default -> "취소";
        };
    }

    private static void activity(String name, String action) {
        ClubActivityContextHolder.setDetails(name + " · " + action, "소모품 재고 처리를 완료하지 못했습니다.");
    }

    private static int quantity(Integer value, int minimum) {
        if (value == null || value < minimum || value > MAX_QUANTITY) {
            throw validation("수량은 " + minimum + "~1,000,000 사이의 정수로 입력해주세요.");
        }

        return value;
    }

    private static String operationKey(String value) {
        if (value == null
                || !value.trim()
                        .matches(
                                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            throw validation("유효한 작업 번호가 필요합니다. 입력 창을 다시 열어주세요.");
        }

        return UUID.fromString(value.trim()).toString();
    }

    private static String search(String value) {
        return text(value, 100, false).toLowerCase(Locale.ROOT);
    }

    private static String text(String value, int max, boolean required) {
        String normalized = value == null ? "" : value.trim();

        if (required && normalized.isEmpty() || normalized.length() > max) {
            throw validation("필수 입력과 " + max + "자 이내 길이를 확인해주세요.");
        }

        return normalized;
    }

    private static PageRequest paging(int page) {
        if (page < 0 || page > 10000) {
            throw validation("페이지 범위를 확인해주세요.");
        }

        return PageRequest.of(page, 30);
    }

    private static SemoException.ValidationException validation(String message) {
        return new SemoException.ValidationException(message);
    }

    private static SemoException.ConflictException conflict(String message) {
        return new SemoException.ConflictException(message);
    }

    private static SemoException.ResourceNotFoundException notFound(String resource, Long id) {
        return new SemoException.ResourceNotFoundException(resource, "id", id);
    }
}
