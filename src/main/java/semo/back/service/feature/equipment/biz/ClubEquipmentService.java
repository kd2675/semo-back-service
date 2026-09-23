package semo.back.service.feature.equipment.biz;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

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
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.equipment.vo.EquipmentContracts.*;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubEquipmentService {
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final EquipmentItemRepository items;
    private final EquipmentLoanRepository loans;
    private final ClubProfileRepository profiles;
    private final ClubNotificationPublisher notifications;

    public Home getHome(
            Long clubId,
            String userKey,
            boolean admin,
            int itemPage,
            int page,
            boolean activeOnly) {
        var access = requireAccess(clubId, userKey);
        boolean canManage = canManage(access);
        boolean canView =
                canManage || permissions.hasPermission(access, ClubCapability.EQUIPMENT_VIEW);

        if (admin && !canView) {
            throw new SemoException.ForbiddenException("물품 대여 운영 내역을 조회할 권한이 없습니다.");
        }

        var catalog = items.findCatalog(clubId, admin, paging(itemPage));
        var feed =
                loans.findFeed(
                        clubId,
                        admin ? null : access.clubProfile().getClubProfileId(),
                        activeOnly,
                        paging(page));
        var itemIds = catalog.stream().map(EquipmentItem::getEquipmentItemId).toList();
        var unavailable =
                itemIds.isEmpty()
                        ? Set.<Long>of()
                        : new HashSet<>(loans.findUnavailableItemIds(itemIds));
        var ownActive =
                itemIds.isEmpty()
                        ? Set.<Long>of()
                        : new HashSet<>(
                                loans.findOwnActiveItemIds(
                                        itemIds, access.clubProfile().getClubProfileId()));
        var itemById =
                items
                        .findAllById(
                                feed.stream()
                                        .map(EquipmentLoan::getEquipmentItemId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        EquipmentItem::getEquipmentItemId, Function.identity()));
        var profileById =
                profiles
                        .findAllById(
                                feed.stream()
                                        .map(EquipmentLoan::getRequesterClubProfileId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        ClubProfile::getClubProfileId, Function.identity()));
        Long scope = admin ? null : access.clubProfile().getClubProfileId();

        return new Home(
                clubId,
                canView,
                admin && canManage,
                catalog.stream()
                        .map(
                                item ->
                                        toItem(
                                                item,
                                                !unavailable.contains(item.getEquipmentItemId()),
                                                ownActive.contains(item.getEquipmentItemId())))
                        .toList(),
                catalog.hasNext(),
                feed.stream()
                        .map(
                                loan ->
                                        toLoan(
                                                loan,
                                                itemById.get(loan.getEquipmentItemId()),
                                                profileById.get(loan.getRequesterClubProfileId()),
                                                access))
                        .toList(),
                feed.hasNext(),
                loans.countPending(clubId, scope),
                loans.countOverdue(clubId, scope, LocalDateTime.now()));
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager")
    @RecordClubActivity(subject = "물품대여")
    @RecordPersonalAchievements(value = {Metric.RETURNED_LOANS})
    public Item saveItem(Long clubId, Long itemId, String userKey, CatalogRequest request) {
        var access = requireAccess(clubId, userKey);
        requireManage(access);

        String name = text(request.name(), 120, true);
        EquipmentItem item =
                itemId == null
                        ? EquipmentItem.builder().clubId(clubId).build()
                        : lockItem(clubId, itemId);
        boolean held = itemId != null && !loans.findHeldForUpdate(itemId).isEmpty();

        if (!request.active() && held) {
            throw new SemoException.ConflictException("승인 또는 대여 중인 물품은 반납 후 사용 중지할 수 있습니다.");
        }

        item.update(
                name,
                text(request.description(), 1000, false),
                text(request.location(), 200, false),
                request.active());
        items.save(item);
        activity(name, "물품 정보를 저장했습니다.");

        boolean ownActive =
                loans.existsByEquipmentItemIdAndRequesterClubProfileIdAndStatusCodeIn(
                        item.getEquipmentItemId(),
                        access.clubProfile().getClubProfileId(),
                        List.of("REQUESTED", "APPROVED", "BORROWED"));

        return toItem(item, !held, ownActive);
    }

    /**
     * 대여 가능한 물품에 회원의 반납 예정 정보를 포함한 신청을 등록한다.
     *
     * 처리 규칙: 물품 행을 잠근 뒤 비활성 물품·지난 반납 기한·본인 중복 신청·이미 확보된 대여를 검사한다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    @RecordClubActivity(subject = "물품대여")
    public Loan requestLoan(Long clubId, String userKey, LoanRequest request) {
        var access = requireAccess(clubId, userKey);
        EquipmentItem item = lockItem(clubId, request.equipmentItemId());

        if (!item.isActive()) {
            throw new SemoException.ConflictException("현재 대여 신청을 받지 않는 물품입니다.");
        }
        if (request.dueAt() == null || !request.dueAt().isAfter(LocalDateTime.now())) {
            throw new SemoException.ValidationException("반납 예정 시각은 현재보다 늦어야 합니다.");
        }
        if (!loans.findOwnActiveForUpdate(
                        item.getEquipmentItemId(), access.clubProfile().getClubProfileId())
                .isEmpty()) {
            throw new SemoException.ConflictException("이 물품에 진행 중인 내 대여 신청이 있습니다.");
        }
        if (!loans.findHeldForUpdate(item.getEquipmentItemId()).isEmpty()) {
            throw new SemoException.ConflictException("이미 승인 또는 대여 중인 물품입니다. 반납 후 신청해주세요.");
        }

        EquipmentLoan loan =
                loans.save(
                        EquipmentLoan.builder()
                                .clubId(clubId)
                                .equipmentItemId(item.getEquipmentItemId())
                                .requesterClubProfileId(access.clubProfile().getClubProfileId())
                                .statusCode("REQUESTED")
                                .dueAt(request.dueAt())
                                .purpose(text(request.purpose(), 500, true))
                                .build());

        notifyAdmins(clubId, loan.getEquipmentLoanId(), item.getName());

        activity(item.getName(), "대여를 신청했습니다.");

        return toLoan(loan, item, access.clubProfile(), access);
    }

    /**
     * 물품 대여의 승인·인도·반납 또는 취소를 처리한다.
     *
     * 처리 규칙: 물품을 먼저 잠그고 대여 행을 잠근 뒤 전이 규칙을 검사하며 승인 시 다른 확정 대여가 없는지 다시 확인한다.
     *
     * 주의: 본인 취소와 운영 처리는 권한이 다르며 이미 대여한 물품은 취소 대신 반납으로 종료한다.
     */
    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager")
    @RecordClubActivity(subject = "물품대여")
    @RecordPersonalAchievements(value = {Metric.RETURNED_LOANS})
    public Loan changeStatus(
            Long clubId, Long loanId, String userKey, StatusRequest request, boolean selfCancel) {
        var access = requireAccess(clubId, userKey);

        if (!selfCancel) {
            requireManage(access);
        }

        Long itemId = loans.findResourceId(loanId, clubId).orElseThrow(() -> notFound(loanId));
        EquipmentItem item = lockItem(clubId, itemId);
        EquipmentLoan loan =
                loans.findForUpdate(loanId, clubId).orElseThrow(() -> notFound(loanId));
        boolean mine =
                loan.getRequesterClubProfileId().equals(access.clubProfile().getClubProfileId());

        if (selfCancel && !mine) {
            throw new SemoException.ForbiddenException("본인의 대여 신청만 취소할 수 있습니다.");
        }

        String next = selfCancel ? "CANCELLED" : text(request.statusCode(), 20, true);
        String current = loan.getStatusCode();
        boolean allowed =
                switch (current) {
                    case "REQUESTED" -> Set.of("APPROVED", "REJECTED", "CANCELLED").contains(next);
                    case "APPROVED" -> Set.of("BORROWED", "CANCELLED").contains(next);
                    case "BORROWED" -> "RETURNED".equals(next);
                    default -> false;
                };

        if (!allowed) {
            throw new SemoException.ConflictException(
                    "대여 상태가 변경되었거나 처리할 수 없는 단계입니다. 목록을 새로고침해주세요.");
        }

        if ("APPROVED".equals(next)) {
            if (!item.isActive() || !loan.getDueAt().isAfter(LocalDateTime.now())) {
                throw new SemoException.ConflictException("사용 중지된 물품이거나 반납 기한이 지난 신청입니다.");
            }
            if (!loans.findHeldForUpdate(itemId).isEmpty()) {
                throw new SemoException.ConflictException("다른 신청이 이미 승인되어 이 물품을 대여할 수 없습니다.");
            }
        }

        if ("BORROWED".equals(next) && !loan.getDueAt().isAfter(LocalDateTime.now())) {
            throw new SemoException.ConflictException("반납 기한이 지난 신청입니다. 취소 후 다시 신청해주세요.");
        }

        String note =
                selfCancel
                        ? "신청자 취소"
                        : text(request.note(), 500, Set.of("REJECTED", "CANCELLED").contains(next));

        loan.transition(next, note, access.clubProfile().getClubProfileId());
        notifications.notifyClubProfile(
                loan.getRequesterClubProfileId(),
                new NotificationCommand(
                        clubId,
                        "EQUIPMENT_STATUS_CHANGED",
                        "물품 대여 상태가 변경되었습니다",
                        item.getName() + " · " + label(next),
                        "EQUIPMENT_LOAN",
                        loanId,
                        "/clubs/" + clubId + "/more/equipment",
                        "equipment:" + loanId + ":" + next));

        if (selfCancel) {
            notifyAdmins(clubId, loanId, item.getName() + " · 신청자 취소");
        }

        activity(item.getName(), label(next) + " 처리했습니다.");

        return toLoan(
                loan,
                item,
                profiles.findById(loan.getRequesterClubProfileId()).orElse(null),
                access);
    }

    private ClubAccessResolver.ClubAccess requireAccess(Long clubId, String userKey) {
        var access = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "EQUIPMENT_RENTAL", "공용 물품 대여");

        return access;
    }

    private boolean canManage(ClubAccessResolver.ClubAccess access) {
        return permissions.hasPermission(access, ClubCapability.EQUIPMENT_MANAGE);
    }

    private void requireManage(ClubAccessResolver.ClubAccess access) {
        if (!canManage(access)) {
            throw new SemoException.ForbiddenException("물품 대여를 운영할 권한이 없습니다.");
        }
    }

    private EquipmentItem lockItem(Long clubId, Long itemId) {
        if (itemId == null) {
            throw new SemoException.ValidationException("물품을 선택해주세요.");
        }

        return items.findForUpdate(itemId, clubId).orElseThrow(() -> notFound(itemId));
    }

    private SemoException notFound(Long id) {
        return new SemoException.ResourceNotFoundException("Equipment", "id", id);
    }

    private PageRequest paging(int page) {
        if (page < 0 || page > 10000) {
            throw new SemoException.ValidationException("페이지 범위를 확인해주세요.");
        }

        return PageRequest.of(page, 30);
    }

    private Item toItem(EquipmentItem item, boolean available, boolean hasActiveRequest) {
        return new Item(
                item.getEquipmentItemId(),
                item.getName(),
                item.getDescription(),
                item.getLocation(),
                item.isActive(),
                item.isActive() && available,
                hasActiveRequest);
    }

    private Loan toLoan(
            EquipmentLoan loan,
            EquipmentItem item,
            ClubProfile profile,
            ClubAccessResolver.ClubAccess access) {
        return new Loan(
                loan.getEquipmentLoanId(),
                loan.getEquipmentItemId(),
                item == null ? "보존된 물품" : item.getName(),
                profile == null ? "알 수 없는 회원" : profile.getDisplayName(),
                loan.getStatusCode(),
                loan.getDueAt(),
                loan.getPurpose(),
                loan.getReviewNote(),
                loan.getCreatedAt(),
                loan.getProcessedAt(),
                loan.getRequesterClubProfileId().equals(access.clubProfile().getClubProfileId()),
                "BORROWED".equals(loan.getStatusCode())
                        && loan.getDueAt().isBefore(LocalDateTime.now()));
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
        ClubActivityContextHolder.setDetails(name + " · " + action, "물품 대여 처리에 실패했습니다.");
    }

    private void notifyAdmins(Long clubId, Long loanId, String name) {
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
                                                "EQUIPMENT_REQUEST",
                                                "물품 대여 신청을 확인해주세요",
                                                name,
                                                "EQUIPMENT_LOAN",
                                                loanId,
                                                "/clubs/" + clubId + "/admin/more/equipment",
                                                "equipment-request:" + loanId + ":" + name)));
    }

    private String label(String status) {
        return switch (status) {
            case "APPROVED" -> "승인";
            case "REJECTED" -> "반려";
            case "BORROWED" -> "대여 중";
            case "RETURNED" -> "반납 확인";
            default -> "취소";
        };
    }
}
