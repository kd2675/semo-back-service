package semo.back.service.feature.groupbuy.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.groupbuy.biz.ClubGroupBuyService;
import semo.back.service.feature.groupbuy.vo.GroupBuyCampaignRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyDetailResponse;
import semo.back.service.feature.groupbuy.vo.GroupBuyHomeResponse;
import semo.back.service.feature.groupbuy.vo.GroupBuyOrderRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyOrderCloseRequest;
import semo.back.service.feature.groupbuy.vo.GroupBuyOrderResponse;
import semo.back.service.feature.groupbuy.vo.GroupBuyStatusRequest;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubGroupBuyController {
    private final ClubGroupBuyService service;

    @GetMapping("/more/group-buy")
    public ResponseDataDTO<GroupBuyHomeResponse> home(
            @PathVariable Long clubId,
            @RequestParam(defaultValue = "0") int page,
            UserContext user) {
        return ResponseDataDTO.of(
                service.getHome(clubId, userKey(user), false, page), "공동구매 조회 성공");
    }

    @GetMapping("/admin/more/group-buy")
    public ResponseDataDTO<GroupBuyHomeResponse> adminHome(
            @PathVariable Long clubId,
            @RequestParam(defaultValue = "0") int page,
            UserContext user) {
        return ResponseDataDTO.of(
                service.getHome(clubId, userKey(user), true, page), "공동구매 운영 조회 성공");
    }

    @GetMapping("/more/group-buy/{campaignId}")
    public ResponseDataDTO<GroupBuyDetailResponse> detail(
            @PathVariable Long clubId, @PathVariable Long campaignId, UserContext user) {
        return ResponseDataDTO.of(
                service.getDetail(clubId, campaignId, userKey(user), false, 0), "공동구매 상세 조회 성공");
    }

    @GetMapping("/admin/more/group-buy/{campaignId}")
    public ResponseDataDTO<GroupBuyDetailResponse> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long campaignId,
            @RequestParam(defaultValue = "0") int page,
            UserContext user) {
        return ResponseDataDTO.of(
                service.getDetail(clubId, campaignId, userKey(user), true, page),
                "공동구매 신청 목록 조회 성공");
    }

    @PostMapping("/admin/more/group-buy")
    public ResponseDataDTO<GroupBuyDetailResponse> create(
            @PathVariable Long clubId,
            @RequestBody GroupBuyCampaignRequest request,
            UserContext user) {
        return ResponseDataDTO.of(service.create(clubId, userKey(user), request), "공동구매 초안 생성 성공");
    }

    @PutMapping("/admin/more/group-buy/{campaignId}")
    public ResponseDataDTO<GroupBuyDetailResponse> update(
            @PathVariable Long clubId,
            @PathVariable Long campaignId,
            @RequestBody GroupBuyCampaignRequest request,
            UserContext user) {
        return ResponseDataDTO.of(
                service.update(clubId, campaignId, userKey(user), request), "공동구매 초안 수정 성공");
    }

    @PutMapping("/admin/more/group-buy/{campaignId}/status")
    public ResponseDataDTO<GroupBuyDetailResponse> status(
            @PathVariable Long clubId,
            @PathVariable Long campaignId,
            @RequestBody GroupBuyStatusRequest request,
            UserContext user) {
        return ResponseDataDTO.of(
                service.changeStatus(clubId, campaignId, userKey(user), request), "공동구매 상태 변경 성공");
    }

    @PostMapping("/more/group-buy/{campaignId}/orders")
    public ResponseDataDTO<GroupBuyOrderResponse> apply(
            @PathVariable Long clubId,
            @PathVariable Long campaignId,
            @RequestBody GroupBuyOrderRequest request,
            UserContext user) {
        return ResponseDataDTO.of(
                service.apply(clubId, campaignId, userKey(user), request), "공동구매 신청 성공");
    }

    @DeleteMapping("/more/group-buy/{campaignId}/orders/mine")
    public ResponseDataDTO<GroupBuyOrderResponse> cancel(
            @PathVariable Long clubId, @PathVariable Long campaignId, UserContext user) {
        return ResponseDataDTO.of(
                service.cancelMine(clubId, campaignId, userKey(user)), "본인 공동구매 신청 취소 성공");
    }

    @PutMapping("/admin/more/group-buy/{campaignId}/orders/{orderId}/distribution")
    public ResponseDataDTO<GroupBuyOrderResponse> distribute(
            @PathVariable Long clubId,
            @PathVariable Long campaignId,
            @PathVariable Long orderId,
            UserContext user) {
        return ResponseDataDTO.of(
                service.distribute(clubId, campaignId, orderId, userKey(user)), "공동구매 수령 확인 성공");
    }

    @PutMapping("/admin/more/group-buy/{campaignId}/orders/{orderId}/close")
    public ResponseDataDTO<GroupBuyOrderResponse> closeUncollected(
            @PathVariable Long clubId,
            @PathVariable Long campaignId,
            @PathVariable Long orderId,
            @RequestBody GroupBuyOrderCloseRequest request,
            UserContext user) {
        return ResponseDataDTO.of(
                service.closeUncollected(clubId, campaignId, orderId, userKey(user), request),
                "공동구매 미수령 종료 성공");
    }

    private String userKey(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
