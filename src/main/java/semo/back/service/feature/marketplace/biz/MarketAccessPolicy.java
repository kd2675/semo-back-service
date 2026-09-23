package semo.back.service.feature.marketplace.biz;

import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.MarketItem;
import semo.back.service.database.pub.repository.MarketItemRepository;
import semo.back.service.database.pub.repository.MarketApplicationRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Component
@RequiredArgsConstructor
public class MarketAccessPolicy {
    public static final String FEATURE = "MEMBER_MARKET";

    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final MarketItemRepository items;
    private final MarketApplicationRepository applications;

    public void enabled(ClubAccess access) {
        features.requireFeatureEnabled(access.club().getClubId(), FEATURE, "회원 나눔·중고 장터");
    }

    public boolean manage(ClubAccess access) {
        return permissions.hasPermission(access, ClubCapability.MARKET_MANAGE);
    }

    public boolean operate(ClubAccess access) {
        return permissions.hasAnyPermission(
                access, ClubCapability.MARKET_VIEW, ClubCapability.MARKET_MANAGE);
    }

    public boolean own(ClubAccess access, MarketItem item) {
        return Objects.equals(item.getSellerProfileId(), access.clubProfile().getClubProfileId());
    }

    public void visible(ClubAccess access, MarketItem item, boolean admin) {
        enabled(access);

        if (admin && !operate(access)) {
            throw new SemoException.ForbiddenException("장터 운영 조회 권한이 없습니다.");
        }
        if (!admin
                && (item.isHidden() || "WITHDRAWN".equals(item.getStatus()))
                && !own(access, item)
                && applications
                        .findByItemIdAndApplicantProfileId(
                                item.getItemId(), access.clubProfile().getClubProfileId())
                        .isEmpty()) {
            throw new SemoException.ResourceNotFoundException("장터 물품", "itemId", item.getItemId());
        }
    }

    public boolean editablePhotos(ClubAccess access, MarketItem item) {
        return own(access, item)
                && !item.isHidden()
                && "OPEN".equals(item.getStatus())
                && applications.countByItemId(item.getItemId()) == 0;
    }

    /**
     * 사진 쓰기와 첫 신청을 같은 물품 잠금으로 직렬화한다.
     *
     * 처리 규칙: 첫 신청이 접수되면 사진은 거래 판단 근거로 보존하고 추가·삭제를 막는다.
     */
    public String attach(ClubAccess access, Long id) {
        enabled(access);

        MarketItem item =
                items.lock(id, access.club().getClubId())
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "장터 물품", "id", id));

        if (!editablePhotos(access, item)) {
            throw new SemoException.ForbiddenException("사진은 등록자가 첫 신청 전 공개 중인 물품에만 변경할 수 있습니다.");
        }

        return "CLUB";
    }

    public void viewAttachment(ClubAccess access, Long id) {
        MarketItem item =
                items.findByItemIdAndClubId(id, access.club().getClubId())
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "장터 물품", "id", id));

        visible(access, item, operate(access));
    }
}
