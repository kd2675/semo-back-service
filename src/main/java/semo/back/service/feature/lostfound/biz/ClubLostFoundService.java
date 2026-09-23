package semo.back.service.feature.lostfound.biz;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import semo.back.service.feature.profile.biz.RecordPersonalAchievements;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.LostFoundClaim;
import semo.back.service.database.pub.entity.LostFoundItem;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.LostFoundClaimRepository;
import semo.back.service.database.pub.repository.LostFoundItemRepository;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.lostfound.vo.LostFoundDtos;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubLostFoundService {
    public static final String FEATURE_KEY = "LOST_FOUND";

    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final LostFoundItemRepository items;
    private final LostFoundClaimRepository claims;
    private final ClubProfileRepository profiles;
    private final ClubNotificationPublisher notifications;

    public LostFoundDtos.ItemPage list(Long clubId, String userKey, boolean operator, int page) {
        ClubAccess access = access(clubId, userKey, operator, false);
        var result = items.findVisible(clubId, operator, page(page));
        List<Long> itemIds = result.stream().map(LostFoundItem::getItemId).toList();
        Map<Long, LostFoundClaim> mine =
                itemIds.isEmpty()
                        ? Map.of()
                        : claims
                                .findByItemIdInAndClaimantClubProfileId(itemIds, actor(access))
                                .stream()
                                .collect(
                                        Collectors.toMap(
                                                LostFoundClaim::getItemId, Function.identity()));

        return new LostFoundDtos.ItemPage(
                result.stream()
                        .map(item -> view(item, access, mine.get(item.getItemId()), operator))
                        .toList(),
                page,
                result.hasNext(),
                canOperate(access),
                operator && canManage(access));
    }

    public LostFoundDtos.Item detail(Long clubId, String userKey, Long itemId, boolean operator) {
        ClubAccess access = access(clubId, userKey, operator, false);
        LostFoundItem item = item(clubId, itemId);
        LostFoundClaim mine =
                claims.findByItemIdAndClaimantClubProfileId(itemId, actor(access)).orElse(null);

        if (!operator
                && "ARCHIVED".equals(item.getStatusCode())
                && mine == null
                && !Objects.equals(item.getFoundByClubProfileId(), actor(access))) {
            throw missing(itemId);
        }

        return view(item, access, mine, operator);
    }

    public LostFoundDtos.ClaimPage claims(Long clubId, String userKey, Long itemId, int page) {
        ClubAccess access = access(clubId, userKey, true, false);

        item(clubId, itemId);

        var result = claims.findByItemIdAndClubIdOrderByClaimIdDesc(itemId, clubId, page(page));
        Map<Long, ClubProfile> names =
                profiles
                        .findAllById(
                                result.stream()
                                        .map(LostFoundClaim::getClaimantClubProfileId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        ClubProfile::getClubProfileId, Function.identity()));

        return new LostFoundDtos.ClaimPage(
                result.stream()
                        .map(
                                claim ->
                                        claimView(
                                                claim,
                                                access,
                                                names.containsKey(claim.getClaimantClubProfileId())
                                                        ? names.get(
                                                                        claim
                                                                                .getClaimantClubProfileId())
                                                                .getDisplayName()
                                                        : "탈퇴 회원"))
                        .toList(),
                page,
                result.hasNext());
    }

    public LostFoundDtos.ClaimPage pendingClaims(Long clubId, String userKey, int page) {
        ClubAccess access = access(clubId, userKey, true, false);
        var result =
                claims.findByClubIdAndStatusCodeInOrderByClaimIdAsc(
                        clubId, List.of("PENDING", "APPROVED"), page(page));
        Map<Long, ClubProfile> names =
                profiles
                        .findAllById(
                                result.stream()
                                        .map(LostFoundClaim::getClaimantClubProfileId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        ClubProfile::getClubProfileId, Function.identity()));

        return new LostFoundDtos.ClaimPage(
                result.stream()
                        .map(
                                claim ->
                                        claimView(
                                                claim,
                                                access,
                                                names.containsKey(claim.getClaimantClubProfileId())
                                                        ? names.get(
                                                                        claim
                                                                                .getClaimantClubProfileId())
                                                                .getDisplayName()
                                                        : "탈퇴 회원"))
                        .toList(),
                page,
                result.hasNext());
    }

    public LostFoundDtos.ClaimPage myClaims(Long clubId, String userKey, int page) {
        ClubAccess access = access(clubId, userKey, false, false);
        var result =
                claims.findByClubIdAndClaimantClubProfileIdOrderByClaimIdDesc(
                        clubId, actor(access), page(page));

        return new LostFoundDtos.ClaimPage(
                result.stream()
                        .map(
                                claim ->
                                        claimView(
                                                claim,
                                                access,
                                                access.clubProfile().getDisplayName()))
                        .toList(),
                page,
                result.hasNext());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "분실물", successDetail = "습득물을 등록했습니다.")
    public LostFoundDtos.Item create(
            Long clubId, String userKey, LostFoundDtos.CreateItem request) {
        ClubAccess access = access(clubId, userKey, false, false);

        if (request == null
                || request.foundDate() == null
                || request.foundDate().isAfter(LocalDate.now())) {
            throw new SemoException.ValidationException("습득일은 오늘 또는 이전 날짜로 입력해주세요.");
        }

        LostFoundItem item =
                items.saveAndFlush(
                        LostFoundItem.builder()
                                .clubId(clubId)
                                .foundByClubProfileId(actor(access))
                                .title(required(request.title(), 200, "물품명"))
                                .description(required(request.description(), 2000, "설명"))
                                .foundPlace(required(request.foundPlace(), 200, "습득 장소"))
                                .foundDate(request.foundDate())
                                .statusCode("OPEN")
                                .build());

        return view(item, access, null, false);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "분실물 찾기", successDetail = "물품 찾기 신청을 비공개로 보냈습니다.")
    public LostFoundDtos.Claim claim(
            Long clubId, String userKey, Long itemId, LostFoundDtos.CreateClaim request) {
        ClubAccess access = access(clubId, userKey, false, false);
        LostFoundItem item = locked(clubId, itemId);

        if (!"OPEN".equals(item.getStatusCode())) {
            throw new SemoException.ConflictException("현재 찾기 신청을 받는 물품이 아닙니다.");
        }
        if (Objects.equals(item.getFoundByClubProfileId(), actor(access))) {
            throw new SemoException.ValidationException("직접 등록한 습득물에는 찾기 신청을 할 수 없습니다.");
        }
        if (claims.findByItemIdAndClaimantClubProfileId(itemId, actor(access)).isPresent()) {
            throw new SemoException.ConflictException("이미 신청한 물품입니다. 기존 신청 상태를 확인해주세요.");
        }
        if (claims.countByItemId(itemId) >= 200) {
            throw new SemoException.ConflictException("이 물품은 신청 한도에 도달했습니다. 운영자에게 문의해주세요.");
        }
        if (request == null) {
            throw new SemoException.ValidationException("소유 확인 정보를 입력해주세요.");
        }

        LostFoundClaim claim =
                claims.saveAndFlush(
                        LostFoundClaim.builder()
                                .itemId(itemId)
                                .clubId(clubId)
                                .claimantClubProfileId(actor(access))
                                .evidence(required(request.evidence(), 2000, "소유 확인 정보"))
                                .contactHint(required(request.contactHint(), 200, "연락 방법"))
                                .statusCode("PENDING")
                                .build());

        return claimView(claim, access, access.clubProfile().getDisplayName());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "분실물 찾기", successDetail = "본인의 찾기 신청을 취소했습니다.")
    public LostFoundDtos.Claim cancel(Long clubId, String userKey, Long itemId, Long claimId) {
        ClubAccess access = access(clubId, userKey, false, false);
        LostFoundItem item = locked(clubId, itemId);
        LostFoundClaim claim = claim(clubId, itemId, claimId);

        if (!Objects.equals(claim.getClaimantClubProfileId(), actor(access))) {
            throw new SemoException.ForbiddenException("본인의 신청만 취소할 수 있습니다.");
        }
        if (!List.of("PENDING", "APPROVED").contains(claim.getStatusCode())) {
            throw new SemoException.ConflictException("이미 종료된 신청입니다.");
        }

        if ("APPROVED".equals(claim.getStatusCode())) {
            item.releaseApproval();
        }

        claim.cancel();
        claims.flush();

        return claimView(claim, access, access.clubProfile().getDisplayName());
    }

    /**
     * 분실물 찾기 신청을 확인하거나 사유와 함께 반려한다.
     *
     * 처리 규칙: 물품 잠금 아래 신청 상태를 검증하고 승인 대상을 한 명으로 제한하며 기존 승인 반려 시 물품의 승인 상태도 해제한다.
     *
     * 주의: 운영자라도 본인의 찾기 신청은 직접 확인할 수 없다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "분실물 확인")
    public LostFoundDtos.Claim review(
            Long clubId,
            String userKey,
            Long itemId,
            Long claimId,
            LostFoundDtos.ReviewClaim request) {
        ClubAccess access = access(clubId, userKey, true, true);
        LostFoundItem item = locked(clubId, itemId);
        LostFoundClaim claim = claim(clubId, itemId, claimId);

        if (request == null || !List.of("APPROVED", "REJECTED").contains(request.decision())) {
            throw new SemoException.ValidationException("확인 또는 반려를 선택해주세요.");
        }
        if (Objects.equals(claim.getClaimantClubProfileId(), actor(access))) {
            throw new SemoException.ForbiddenException("본인의 찾기 신청은 다른 운영자가 확인해야 합니다.");
        }
        if (!List.of("PENDING", "APPROVED").contains(claim.getStatusCode())) {
            throw new SemoException.ConflictException("이미 처리된 신청입니다.");
        }

        String note = optional(request.note(), 1000, "확인 사유");

        if ("APPROVED".equals(request.decision())) {
            if (!"PENDING".equals(claim.getStatusCode()) || !"OPEN".equals(item.getStatusCode())) {
                throw new SemoException.ConflictException("다른 신청이 확인되었거나 이미 종료된 물품입니다.");
            }

            item.approve(claim.getClaimantClubProfileId(), actor(access));
        } else {
            note = required(note, 1000, "반려 사유");

            if ("APPROVED".equals(claim.getStatusCode())) {
                item.releaseApproval();
            }
        }

        claim.review(request.decision(), note, actor(access));
        claims.flush();

        notify(
                claim,
                "APPROVED".equals(request.decision())
                        ? "찾기 신청이 확인되었습니다. 운영자와 인계 일정을 조율해주세요."
                        : "찾기 신청이 반려되었습니다. 신청 내역에서 사유를 확인해주세요.");
        ClubActivityContextHolder.setDetails(
                "물품 #"
                        + itemId
                        + "의 찾기 신청을 "
                        + ("APPROVED".equals(request.decision()) ? "확인했습니다." : "반려했습니다."),
                "찾기 신청을 처리하지 못했습니다.");

        return claimView(
                claim,
                access,
                profiles.findById(claim.getClaimantClubProfileId())
                        .map(ClubProfile::getDisplayName)
                        .orElse("탈퇴 회원"));
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "분실물 인계", successDetail = "확인된 신청자에게 물품 인계를 완료했습니다.")
    @RecordPersonalAchievements(value = {Metric.RETURNED_FINDS})
    public LostFoundDtos.Item handOver(
            Long clubId, String userKey, Long itemId, LostFoundDtos.ItemAction request) {
        ClubAccess access = access(clubId, userKey, true, true);
        LostFoundItem item = locked(clubId, itemId);

        revision(item, request);
        if (!"CLAIM_APPROVED".equals(item.getStatusCode())) {
            throw new SemoException.ConflictException("소유 확인이 끝난 물품만 인계할 수 있습니다.");
        }

        LostFoundClaim claim =
                claims.findByItemIdAndClaimantClubProfileId(
                                itemId, item.getApprovedClaimantClubProfileId())
                        .orElseThrow(() -> missing(itemId));

        if (Objects.equals(claim.getClaimantClubProfileId(), actor(access))) {
            throw new SemoException.ForbiddenException("본인에게 인계 완료 처리를 할 수 없습니다.");
        }
        if (!"APPROVED".equals(claim.getStatusCode())) {
            throw new SemoException.ConflictException("찾기 신청 상태가 변경되었습니다.");
        }

        item.handOver(actor(access));
        claim.review("HANDED_OVER", "물품 인계 완료", actor(access));
        closePending(itemId, actor(access), "다른 신청자에게 물품 인계가 완료되었습니다.");
        items.flush();

        notify(claim, "물품 인계가 완료되었습니다.");

        return view(item, access, null, true);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "분실물 보관", successDetail = "분실물의 공개와 신청 접수를 종료했습니다.")
    @RecordPersonalAchievements(value = {Metric.RETURNED_FINDS})
    public LostFoundDtos.Item archive(
            Long clubId, String userKey, Long itemId, LostFoundDtos.ItemAction request) {
        ClubAccess access = access(clubId, userKey, true, true);
        LostFoundItem item = locked(clubId, itemId);

        revision(item, request);
        if (!List.of("OPEN", "HANDED_OVER").contains(item.getStatusCode())) {
            throw new SemoException.ConflictException("확인된 신청이 있으면 먼저 인계하거나 확인을 취소해주세요.");
        }

        String reason =
                "OPEN".equals(item.getStatusCode())
                        ? required(request.reason(), 1000, "종료 사유")
                        : optional(request.reason(), 1000, "종료 사유");

        item.archive(reason, actor(access));
        closePending(itemId, actor(access), "물품 접수가 종료되었습니다. 자세한 내용은 운영자에게 문의해주세요.");
        items.flush();

        return view(item, access, null, true);
    }

    public long countPendingClaims(Long clubId) {
        return claims.countByClubIdAndStatusCodeIn(clubId, List.of("PENDING", "APPROVED"));
    }

    public long countMyApprovedClaims(Long clubId, Long clubProfileId) {
        return claims.countByClubIdAndClaimantClubProfileIdAndStatusCode(
                clubId, clubProfileId, "APPROVED");
    }

    private void closePending(Long itemId, Long actor, String reason) {
        for (LostFoundClaim pending : claims.findByItemIdAndStatusCode(itemId, "PENDING")) {
            pending.review("REJECTED", reason, actor);

            notify(pending, reason);
        }
    }

    private void notify(LostFoundClaim claim, String message) {
        notifications.notifyClubProfile(
                claim.getClaimantClubProfileId(),
                new NotificationCommand(
                        claim.getClubId(),
                        "LOST_FOUND_STATUS",
                        "분실물 찾기 신청 안내",
                        message,
                        "LOST_FOUND_ITEM",
                        claim.getItemId(),
                        "/clubs/" + claim.getClubId() + "/more/lost-found/" + claim.getItemId(),
                        "lost-found:" + claim.getClaimId() + ":" + claim.getStatusCode()));
    }

    private ClubAccess access(Long clubId, String userKey, boolean operator, boolean manage) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        if (!features.isFeatureEnabled(clubId, FEATURE_KEY)) {
            throw new SemoException.ForbiddenException("분실물센터 기능이 활성화되지 않았습니다.");
        }
        if (operator && !canOperate(access) || manage && !canManage(access)) {
            throw new SemoException.ForbiddenException("분실물 운영 권한이 없습니다.");
        }

        return access;
    }

    private Long actor(ClubAccess access) {
        return access.clubProfile().getClubProfileId();
    }

    private boolean canManage(ClubAccess access) {
        return permissions.hasPermission(access, ClubCapability.LOST_FOUND_MANAGE);
    }

    private boolean canOperate(ClubAccess access) {
        return canManage(access)
                || permissions.hasPermission(access, ClubCapability.LOST_FOUND_VIEW);
    }

    private LostFoundItem item(Long clubId, Long id) {
        return items.findByItemIdAndClubId(id, clubId).orElseThrow(() -> missing(id));
    }

    private LostFoundItem locked(Long clubId, Long id) {
        return items.findForUpdate(id, clubId).orElseThrow(() -> missing(id));
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("분실물", "itemId", id);
    }

    private LostFoundClaim claim(Long clubId, Long itemId, Long claimId) {
        return claims.findByClaimIdAndItemIdAndClubId(claimId, itemId, clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "찾기 신청", "claimId", claimId));
    }

    private LostFoundDtos.Item view(
            LostFoundItem item, ClubAccess access, LostFoundClaim mine, boolean operator) {
        return new LostFoundDtos.Item(
                item.getItemId(),
                item.getTitle(),
                item.getDescription(),
                item.getFoundPlace(),
                item.getFoundDate(),
                item.getStatusCode(),
                operator ? item.getClosureReason() : null,
                item.getHandedOverAt(),
                operator ? item.getRevision() : null,
                Objects.equals(item.getFoundByClubProfileId(), actor(access)),
                canOperate(access),
                canManage(access),
                mine == null
                        ? null
                        : claimView(mine, access, access.clubProfile().getDisplayName()));
    }

    private LostFoundDtos.Claim claimView(LostFoundClaim claim, ClubAccess access, String name) {
        return new LostFoundDtos.Claim(
                claim.getClaimId(),
                claim.getItemId(),
                claim.getEvidence(),
                claim.getContactHint(),
                claim.getStatusCode(),
                claim.getReviewNote(),
                name,
                Objects.equals(claim.getClaimantClubProfileId(), actor(access)),
                claim.getCreatedAt());
    }

    private void revision(LostFoundItem item, LostFoundDtos.ItemAction request) {
        if (request == null
                || request.revision() == null
                || !Objects.equals(item.getRevision(), request.revision())) {
            throw new SemoException.ConflictException("물품 상태가 변경되었습니다. 최신 정보를 다시 확인해주세요.");
        }
    }

    private String required(String value, int max, String label) {
        if (value == null || value.isBlank() || value.trim().length() > max) {
            throw new SemoException.ValidationException(label + "은 1~" + max + "자로 입력해주세요.");
        }

        return value.trim();
    }

    private String optional(String value, int max, String label) {
        return value == null || value.isBlank() ? null : required(value, max, label);
    }

    private PageRequest page(int page) {
        if (page < 0 || page > 10000) {
            throw new SemoException.ValidationException("페이지 번호가 올바르지 않습니다.");
        }

        return PageRequest.of(page, 20);
    }
}
