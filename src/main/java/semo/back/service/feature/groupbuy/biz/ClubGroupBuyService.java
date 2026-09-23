package semo.back.service.feature.groupbuy.biz;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.GroupBuyCampaign;
import semo.back.service.database.pub.entity.GroupBuyOption;
import semo.back.service.database.pub.entity.GroupBuyOrder;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.GroupBuyCampaignRepository;
import semo.back.service.database.pub.repository.GroupBuyOptionRepository;
import semo.back.service.database.pub.repository.GroupBuyOrderRepository;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.groupbuy.vo.GroupBuyCampaignRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyCampaignResponse;
import semo.back.service.feature.groupbuy.vo.GroupBuyDetailResponse;
import semo.back.service.feature.groupbuy.vo.GroupBuyHomeResponse;
import semo.back.service.feature.groupbuy.vo.GroupBuyOptionRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyOptionResponse;
import semo.back.service.feature.groupbuy.vo.GroupBuyOrderRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyOrderCloseRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyOrderResponse;
import semo.back.service.feature.groupbuy.vo.GroupBuyStatusRequest;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubGroupBuyService {
    private static final String FEATURE = "GROUP_BUY";
    private static final int PAGE_SIZE = 20;
    private static final int ORDER_PAGE_SIZE = 50;
    private static final Set<String> CANCELLABLE =
            Set.of("DRAFT", "OPEN", "CLOSED", "DISTRIBUTING");

    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService featureService;
    private final ClubPositionPermissionEvaluator permissionEvaluator;
    private final GroupBuyCampaignRepository campaigns;
    private final GroupBuyOptionRepository options;
    private final GroupBuyOrderRepository orders;
    private final ClubProfileRepository profiles;
    private final ClubNotificationPublisher notifications;

    public GroupBuyHomeResponse getHome(Long clubId, String userKey, boolean admin, int page) {
        ClubAccess access = requireAccess(clubId, userKey, admin, false);

        requirePage(page);

        List<GroupBuyCampaign> rows =
                campaigns.findPage(clubId, admin, PageRequest.of(page, PAGE_SIZE));
        boolean hasMore =
                !campaigns.findPage(clubId, admin, PageRequest.of(page + 1, PAGE_SIZE)).isEmpty();

        return new GroupBuyHomeResponse(
                clubId,
                access.club().getName(),
                admin && canManage(access),
                rows.stream().map(this::campaignResponse).toList(),
                page,
                hasMore);
    }

    public GroupBuyDetailResponse getDetail(
            Long clubId, Long campaignId, String userKey, boolean admin, int page) {
        ClubAccess access = requireAccess(clubId, userKey, admin, false);

        requirePage(page);

        GroupBuyCampaign campaign = getCampaign(clubId, campaignId, false);

        if (!admin && "DRAFT".equals(campaign.getStatusCode())) {
            throw new SemoException.ResourceNotFoundException("GroupBuy", "campaignId", campaignId);
        }

        return detail(access, campaign, admin, page);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "공동구매")
    public GroupBuyDetailResponse create(
            Long clubId, String userKey, GroupBuyCampaignRequest request) {
        ClubAccess access = requireAccess(clubId, userKey, true, true);

        validateCampaign(request);

        GroupBuyCampaign campaign =
                GroupBuyCampaign.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(access.clubProfile().getClubProfileId())
                        .statusCode("DRAFT")
                        .cancelReason("")
                        .build();

        applyCampaign(campaign, request);
        campaigns.save(campaign);
        saveOptions(campaign.getCampaignId(), request.options());
        activity("공동구매 초안을 만들었습니다.");

        return detail(access, campaign, true, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "공동구매")
    public GroupBuyDetailResponse update(
            Long clubId, Long campaignId, String userKey, GroupBuyCampaignRequest request) {
        ClubAccess access = requireAccess(clubId, userKey, true, true);
        GroupBuyCampaign campaign = getCampaign(clubId, campaignId, true);

        if (!"DRAFT".equals(campaign.getStatusCode())) {
            throw conflict("모집 시작 전 초안만 수정할 수 있습니다.");
        }
        validateCampaign(request);

        applyCampaign(campaign, request);
        options.deleteByCampaignId(campaignId);
        options.flush();
        saveOptions(campaignId, request.options());
        activity("공동구매 초안을 수정했습니다.");

        return detail(access, campaign, true, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "공동구매")
    public GroupBuyDetailResponse changeStatus(
            Long clubId, Long campaignId, String userKey, GroupBuyStatusRequest request) {
        ClubAccess access = requireAccess(clubId, userKey, true, true);
        GroupBuyCampaign campaign = getCampaign(clubId, campaignId, true);
        String target = request == null ? "" : text(request.statusCode(), 20, true, "상태");
        String current = campaign.getStatusCode();

        if (current.equals(target)) {
            return detail(access, campaign, true, 0);
        }

        if ("CANCELLED".equals(target)) {
            if (!CANCELLABLE.contains(current)
                    || orders.countByCampaignIdAndStatusCode(campaignId, "DISTRIBUTED") > 0) {
                throw conflict("이미 수령한 신청이 있거나 종료된 공동구매는 취소할 수 없습니다.");
            }

            campaign.setCancelReason(text(request.reason(), 500, true, "취소 사유"));
        } else {
            String allowed =
                    switch (current) {
                        case "DRAFT" -> "OPEN";
                        case "OPEN" -> "CLOSED";
                        case "CLOSED" -> "DISTRIBUTING";
                        case "DISTRIBUTING" -> "COMPLETED";
                        default -> "";
                    };

            if (!allowed.equals(target)) {
                throw conflict("현재 상태에서 요청한 단계로 변경할 수 없습니다.");
            }
            if ("OPEN".equals(target) && !campaign.getClosesAt().isAfter(LocalDateTime.now())) {
                throw conflict("마감 시각을 미래로 수정한 뒤 모집을 시작해주세요.");
            }
            if ("COMPLETED".equals(target)
                    && orders.countByCampaignIdAndStatusCode(campaignId, "APPLIED") > 0) {
                throw conflict("모든 신청을 수령 확인 또는 미수령 종료한 뒤 완료해주세요.");
            }
        }

        campaign.setStatusCode(target);
        activity("공동구매 상태를 " + statusLabel(target) + "로 변경했습니다.");

        if (Set.of("CLOSED", "DISTRIBUTING", "CANCELLED").contains(target)) {
            notifyApplicants(campaign, target);
        }

        return detail(access, campaign, true, 0);
    }

    /**
     * 공동구매 옵션의 잔여 수량 안에서 회원 신청을 확정한다.
     *
     * 처리 규칙: 모집 중인 캠페인을 잠그고 중복 신청·옵션 소속·수량 한도를 검증하며 신청 당시 옵션명과 단가·총액을 주문에 보존한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "공동구매 신청")
    public GroupBuyOrderResponse apply(
            Long clubId, Long campaignId, String userKey, GroupBuyOrderRequest request) {
        ClubAccess access = requireAccess(clubId, userKey, false, false);
        GroupBuyCampaign campaign = getCampaign(clubId, campaignId, true);

        requireOpen(campaign);
        if (request == null
                || request.optionId() == null
                || request.quantity() == null
                || request.quantity() < 1
                || request.quantity() > 1000) {
            throw new SemoException.ValidationException("옵션과 1~1000 사이의 신청 수량을 확인해주세요.");
        }

        GroupBuyOption option =
                options.findById(request.optionId())
                        .filter(item -> campaignId.equals(item.getCampaignId()))
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "GroupBuyOption", "optionId", request.optionId()));
        Long memberId = access.clubProfile().getClubProfileId();
        GroupBuyOrder order =
                orders.findByCampaignIdAndClubProfileId(campaignId, memberId).orElse(null);

        if (order != null && !"CANCELLED".equals(order.getStatusCode())) {
            throw conflict("이미 신청했습니다. 모집 중에는 기존 신청을 취소한 뒤 다시 신청할 수 있습니다.");
        }
        if (orders.sumOrderedQuantity(campaignId, option.getOptionId()) + request.quantity()
                > option.getQuantityLimit()) {
            throw conflict("남은 수량이 부족합니다. 최신 수량을 확인해주세요.");
        }

        if (order == null) {
            order = GroupBuyOrder.builder().campaignId(campaignId).clubProfileId(memberId).build();
        }

        order.setOptionId(option.getOptionId());
        order.setOptionName(option.getName());
        order.setUnitPrice(option.getUnitPrice());
        order.setQuantity(request.quantity());
        order.setTotalAmount(
                option.getUnitPrice()
                        .multiply(BigDecimal.valueOf(request.quantity()))
                        .setScale(2, RoundingMode.UNNECESSARY));
        order.setStatusCode("APPLIED");
        order.setClosureReason("");
        order.setDistributedAt(null);
        order.setDistributedByClubProfileId(null);
        orders.saveAndFlush(order);
        activity("공동구매를 신청했습니다.");

        return orderResponse(order, access.clubProfile().getDisplayName());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "공동구매 신청")
    public GroupBuyOrderResponse cancelMine(Long clubId, Long campaignId, String userKey) {
        ClubAccess access = requireAccess(clubId, userKey, false, false);
        GroupBuyCampaign campaign = getCampaign(clubId, campaignId, true);
        GroupBuyOrder order =
                orders.findByCampaignIdAndClubProfileId(
                                campaignId, access.clubProfile().getClubProfileId())
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "GroupBuyOrder", "campaignId", campaignId));

        if ("CANCELLED".equals(order.getStatusCode())) {
            return orderResponse(order, access.clubProfile().getDisplayName());
        }

        requireOpen(campaign);
        if (!"APPLIED".equals(order.getStatusCode())) {
            throw conflict("수령이 확인된 신청은 취소할 수 없습니다.");
        }

        order.setStatusCode("CANCELLED");
        activity("본인의 공동구매 신청을 취소했습니다.");

        return orderResponse(order, access.clubProfile().getDisplayName());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "공동구매 배부")
    public GroupBuyOrderResponse distribute(
            Long clubId, Long campaignId, Long orderId, String userKey) {
        ClubAccess access = requireAccess(clubId, userKey, true, true);
        GroupBuyCampaign campaign = getCampaign(clubId, campaignId, true);
        GroupBuyOrder order =
                orders.findByOrderIdAndCampaignId(orderId, campaignId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "GroupBuyOrder", "orderId", orderId));

        if ("DISTRIBUTED".equals(order.getStatusCode())) {
            return orderResponse(order, profileName(order.getClubProfileId()));
        }

        if (!"DISTRIBUTING".equals(campaign.getStatusCode())
                || !"APPLIED".equals(order.getStatusCode())) {
            throw conflict("배부 중인 공동구매의 유효한 신청만 수령 확인할 수 있습니다.");
        }

        order.setStatusCode("DISTRIBUTED");
        order.setDistributedByClubProfileId(access.clubProfile().getClubProfileId());
        order.setDistributedAt(LocalDateTime.now());
        notifications.notifyClubProfile(
                order.getClubProfileId(),
                command(campaign, "DISTRIBUTED", "신청한 물품의 수령이 확인되었습니다.", "order:" + orderId));
        activity("공동구매 물품의 수령을 확인했습니다.");

        return orderResponse(order, profileName(order.getClubProfileId()));
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "공동구매 배부")
    public GroupBuyOrderResponse closeUncollected(
            Long clubId,
            Long campaignId,
            Long orderId,
            String userKey,
            GroupBuyOrderCloseRequest request) {
        ClubAccess access = requireAccess(clubId, userKey, true, true);
        GroupBuyCampaign campaign = getCampaign(clubId, campaignId, true);
        GroupBuyOrder order =
                orders.findByOrderIdAndCampaignId(orderId, campaignId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "GroupBuyOrder", "orderId", orderId));
        String reason = text(request == null ? null : request.reason(), 500, true, "미수령 종료 사유");

        if ("UNCOLLECTED".equals(order.getStatusCode())) {
            return orderResponse(order, profileName(order.getClubProfileId()));
        }

        if (!"DISTRIBUTING".equals(campaign.getStatusCode())
                || !"APPLIED".equals(order.getStatusCode())) {
            throw conflict("배부 중인 공동구매의 미수령 신청만 종료할 수 있습니다.");
        }

        order.setStatusCode("UNCOLLECTED");
        order.setClosureReason(reason);
        notifications.notifyClubProfile(
                order.getClubProfileId(),
                command(
                        campaign,
                        "UNCOLLECTED",
                        "신청한 물품을 미수령 상태로 종료했습니다. 사유: " + reason,
                        "order:" + orderId));
        activity("공동구매 미수령 신청을 종료했습니다. 사유: " + reason);

        return orderResponse(order, profileName(order.getClubProfileId()));
    }

    public long countUserPending(Long clubId, Long clubProfileId) {
        return orders.countUserPending(clubId, clubProfileId);
    }

    public long countAdminPending(Long clubId) {
        return orders.countAdminPending(clubId)
                + campaigns.countOverdue(clubId, LocalDateTime.now());
    }

    public long countOverdue(Long clubId) {
        return campaigns.countOverdue(clubId, LocalDateTime.now());
    }

    private ClubAccess requireAccess(Long clubId, String userKey, boolean admin, boolean manage) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        featureService.requireFeatureEnabled(clubId, FEATURE, "공동구매");

        if (manage && !canManage(access)) {
            throw new SemoException.ForbiddenException("공동구매 운영 권한이 필요합니다.");
        }
        if (admin
                && !canManage(access)
                && !permissionEvaluator.hasPermission(access, ClubCapability.GROUP_BUY_VIEW)) {
            throw new SemoException.ForbiddenException("공동구매 운영 조회 권한이 필요합니다.");
        }

        return access;
    }

    private boolean canManage(ClubAccess access) {
        return permissionEvaluator.hasPermission(access, ClubCapability.GROUP_BUY_MANAGE);
    }

    private GroupBuyCampaign getCampaign(Long clubId, Long campaignId, boolean lock) {
        return (lock
                        ? campaigns.findForUpdate(campaignId, clubId)
                        : campaigns.findByCampaignIdAndClubId(campaignId, clubId))
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "GroupBuy", "campaignId", campaignId));
    }

    private void requireOpen(GroupBuyCampaign campaign) {
        if (!"OPEN".equals(campaign.getStatusCode())
                || !campaign.getClosesAt().isAfter(LocalDateTime.now())) {
            throw conflict("모집이 마감되어 신청을 변경할 수 없습니다.");
        }
    }

    private void requirePage(int page) {
        if (page < 0 || page > 10000) {
            throw new SemoException.ValidationException("페이지 범위를 확인해주세요.");
        }
    }

    private void validateCampaign(GroupBuyCampaignRequest request) {
        if (request == null) {
            throw new SemoException.ValidationException("공동구매 내용을 입력해주세요.");
        }

        text(request.title(), 120, true, "제목");
        text(request.description(), 2000, false, "설명");
        text(request.paymentInstructions(), 1000, false, "납부 안내");
        text(request.pickupInstructions(), 1000, false, "수령 안내");

        if (request.closesAt() == null || !request.closesAt().isAfter(LocalDateTime.now())) {
            throw new SemoException.ValidationException("마감 시각은 현재 이후로 입력해주세요.");
        }
        if (request.options() == null
                || request.options().isEmpty()
                || request.options().size() > 12) {
            throw new SemoException.ValidationException("옵션을 1~12개 등록해주세요.");
        }

        Set<String> names = new HashSet<>();

        for (GroupBuyOptionRequest option : request.options()) {
            if (option == null) {
                throw new SemoException.ValidationException("옵션 내용을 확인해주세요.");
            }
            if (!names.add(text(option.name(), 80, true, "옵션명").toLowerCase(Locale.ROOT))) {
                throw new SemoException.ValidationException("옵션 이름은 서로 다르게 입력해주세요.");
            }
            if (option.unitPrice() == null
                    || option.unitPrice().signum() <= 0
                    || option.unitPrice().stripTrailingZeros().scale() > 2
                    || option.unitPrice().compareTo(new BigDecimal("999999999.99")) > 0) {
                throw new SemoException.ValidationException(
                        "단가는 0보다 크고 999,999,999.99 이하이며 소수점 둘째 자리까지 입력할 수 있습니다.");
            }
            if (option.quantityLimit() == null
                    || option.quantityLimit() < 1
                    || option.quantityLimit() > 10000) {
                throw new SemoException.ValidationException("옵션별 수량 한도는 1~10,000개로 입력해주세요.");
            }
        }
    }

    private void applyCampaign(GroupBuyCampaign campaign, GroupBuyCampaignRequest request) {
        campaign.setTitle(text(request.title(), 120, true, "제목"));
        campaign.setDescription(text(request.description(), 2000, false, "설명"));
        campaign.setPaymentInstructions(text(request.paymentInstructions(), 1000, false, "납부 안내"));
        campaign.setPickupInstructions(text(request.pickupInstructions(), 1000, false, "수령 안내"));
        campaign.setClosesAt(request.closesAt());
    }

    private void saveOptions(Long campaignId, List<GroupBuyOptionRequest> inputs) {
        for (int index = 0; index < inputs.size(); index++) {
            GroupBuyOptionRequest input = inputs.get(index);

            options.save(
                    GroupBuyOption.builder()
                            .campaignId(campaignId)
                            .name(input.name().trim())
                            .unitPrice(input.unitPrice().setScale(2, RoundingMode.UNNECESSARY))
                            .quantityLimit(input.quantityLimit())
                            .sortOrder(index)
                            .build());
        }

        options.flush();
    }

    private GroupBuyDetailResponse detail(
            ClubAccess access, GroupBuyCampaign campaign, boolean admin, int page) {
        Long campaignId = campaign.getCampaignId();
        Map<Long, Long> quantities =
                orders.sumQuantities(campaignId).stream()
                        .collect(
                                Collectors.toMap(
                                        GroupBuyOrderRepository.OptionQuantity::getOptionId,
                                        GroupBuyOrderRepository.OptionQuantity::getQuantity));
        List<GroupBuyOptionResponse> optionRows =
                options.findByCampaignIdOrderBySortOrderAscOptionIdAsc(campaignId).stream()
                        .map(
                                option ->
                                        new GroupBuyOptionResponse(
                                                option.getOptionId(),
                                                option.getName(),
                                                option.getUnitPrice().toPlainString(),
                                                option.getQuantityLimit(),
                                                quantities.getOrDefault(option.getOptionId(), 0L)))
                        .toList();
        GroupBuyOrder mine =
                orders.findByCampaignIdAndClubProfileId(
                                campaignId, access.clubProfile().getClubProfileId())
                        .orElse(null);
        List<GroupBuyOrder> roster =
                admin
                        ? orders.findByCampaignIdOrderByOrderIdDesc(
                                campaignId, PageRequest.of(page, ORDER_PAGE_SIZE))
                        : List.of();
        Map<Long, ClubProfile> names =
                profiles
                        .findAllById(
                                roster.stream()
                                        .map(GroupBuyOrder::getClubProfileId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        ClubProfile::getClubProfileId, Function.identity()));
        boolean hasMore =
                admin
                        && !orders.findByCampaignIdOrderByOrderIdDesc(
                                        campaignId, PageRequest.of(page + 1, ORDER_PAGE_SIZE))
                                .isEmpty();

        return new GroupBuyDetailResponse(
                campaign.getClubId(),
                access.club().getName(),
                admin && canManage(access),
                campaignResponse(campaign),
                optionRows,
                mine == null ? null : orderResponse(mine, access.clubProfile().getDisplayName()),
                roster.stream()
                        .map(
                                order ->
                                        orderResponse(
                                                order,
                                                names.containsKey(order.getClubProfileId())
                                                        ? names.get(order.getClubProfileId())
                                                                .getDisplayName()
                                                        : "탈퇴한 멤버"))
                        .toList(),
                page,
                hasMore,
                admin
                        ? orders.countByCampaignIdAndStatusCode(campaignId, "APPLIED")
                        : mine != null && "APPLIED".equals(mine.getStatusCode()) ? 1 : 0);
    }

    private GroupBuyCampaignResponse campaignResponse(GroupBuyCampaign c) {
        return new GroupBuyCampaignResponse(
                c.getCampaignId(),
                c.getTitle(),
                c.getDescription(),
                c.getPaymentInstructions(),
                c.getPickupInstructions(),
                c.getClosesAt(),
                c.getStatusCode(),
                c.getCancelReason());
    }

    private GroupBuyOrderResponse orderResponse(GroupBuyOrder o, String name) {
        return new GroupBuyOrderResponse(
                o.getOrderId(),
                o.getClubProfileId(),
                name,
                o.getOptionId(),
                o.getOptionName(),
                o.getUnitPrice().toPlainString(),
                o.getQuantity(),
                o.getTotalAmount().toPlainString(),
                o.getStatusCode(),
                o.getDistributedAt(),
                o.getClosureReason());
    }

    private String profileName(Long id) {
        return profiles.findById(id).map(ClubProfile::getDisplayName).orElse("탈퇴한 멤버");
    }

    private void notifyApplicants(GroupBuyCampaign campaign, String status) {
        int page = 0;
        List<GroupBuyOrder> batch;

        do {
            batch =
                    orders.findByCampaignIdAndStatusCodeOrderByOrderIdAsc(
                            campaign.getCampaignId(), "APPLIED", PageRequest.of(page++, 200));

            for (GroupBuyOrder order : batch) {
                notifications.notifyClubProfile(
                        order.getClubProfileId(),
                        command(
                                campaign,
                                status,
                                "공동구매가 "
                                        + statusLabel(status)
                                        + " 상태가 되었습니다."
                                        + ("CANCELLED".equals(status)
                                                ? " 사유: " + campaign.getCancelReason()
                                                : ""),
                                "campaign:" + campaign.getCampaignId()));
            }
        } while (batch.size() == 200);
    }

    private NotificationCommand command(
            GroupBuyCampaign campaign, String status, String message, String event) {
        return new NotificationCommand(
                campaign.getClubId(),
                "GROUP_BUY_STATUS",
                campaign.getTitle(),
                message,
                FEATURE,
                campaign.getCampaignId(),
                "/clubs/"
                        + campaign.getClubId()
                        + "/more/group-buy?campaignId="
                        + campaign.getCampaignId(),
                "group-buy:" + event + ":" + status);
    }

    private static String text(String value, int max, boolean required, String label) {
        String normalized = value == null ? "" : value.trim();

        if ((required && normalized.isEmpty()) || normalized.length() > max) {
            throw new SemoException.ValidationException(
                    label + "은 " + (required ? "1~" : "") + max + "자 이내로 입력해주세요.");
        }

        return normalized;
    }

    private static String statusLabel(String status) {
        return switch (status) {
            case "OPEN" -> "모집 중";
            case "CLOSED" -> "모집 마감";
            case "DISTRIBUTING" -> "배부 중";
            case "COMPLETED" -> "완료";
            case "CANCELLED" -> "취소";
            default -> "초안";
        };
    }

    private static SemoException.ConflictException conflict(String message) {
        return new SemoException.ConflictException(message);
    }

    private static void activity(String message) {
        ClubActivityContextHolder.setDetails(message, "공동구매 변경을 완료하지 못했습니다.");
    }
}
