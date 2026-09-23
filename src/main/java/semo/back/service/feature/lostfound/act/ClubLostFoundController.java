package semo.back.service.feature.lostfound.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.lostfound.biz.ClubLostFoundService;
import semo.back.service.feature.lostfound.vo.LostFoundDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubLostFoundController {
    private final ClubLostFoundService service;

    @GetMapping("/more/lost-found")
    public ResponseDataDTO<LostFoundDtos.ItemPage> userList(
            @PathVariable Long clubId,
            UserContext userContext,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, userKey(userContext), false, page), "요청을 처리했습니다.");
    }

    @GetMapping("/more/lost-found/{itemId}")
    public ResponseDataDTO<LostFoundDtos.Item> userDetail(
            @PathVariable Long clubId, UserContext userContext, @PathVariable Long itemId) {
        return ResponseDataDTO.of(
                service.detail(clubId, userKey(userContext), itemId, false), "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/lost-found")
    public ResponseDataDTO<LostFoundDtos.ItemPage> adminList(
            @PathVariable Long clubId,
            UserContext userContext,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, userKey(userContext), true, page), "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/lost-found/{itemId}")
    public ResponseDataDTO<LostFoundDtos.Item> adminDetail(
            @PathVariable Long clubId, UserContext userContext, @PathVariable Long itemId) {
        return ResponseDataDTO.of(
                service.detail(clubId, userKey(userContext), itemId, true), "요청을 처리했습니다.");
    }

    @PostMapping("/more/lost-found")
    public ResponseDataDTO<LostFoundDtos.Item> create(
            @PathVariable Long clubId,
            UserContext userContext,
            @Valid @RequestBody LostFoundDtos.CreateItem request) {
        return ResponseDataDTO.of(
                service.create(clubId, userKey(userContext), request), "요청을 처리했습니다.");
    }

    @GetMapping("/more/lost-found/my-claims")
    public ResponseDataDTO<LostFoundDtos.ClaimPage> myClaims(
            @PathVariable Long clubId,
            UserContext userContext,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.myClaims(clubId, userKey(userContext), page), "요청을 처리했습니다.");
    }

    @PostMapping("/more/lost-found/{itemId}/claims")
    public ResponseDataDTO<LostFoundDtos.Claim> claim(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long itemId,
            @Valid @RequestBody LostFoundDtos.CreateClaim request) {
        return ResponseDataDTO.of(
                service.claim(clubId, userKey(userContext), itemId, request), "요청을 처리했습니다.");
    }

    @PostMapping("/more/lost-found/{itemId}/claims/{claimId}/cancel")
    public ResponseDataDTO<LostFoundDtos.Claim> cancel(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long itemId,
            @PathVariable Long claimId) {
        return ResponseDataDTO.of(
                service.cancel(clubId, userKey(userContext), itemId, claimId), "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/lost-found/{itemId}/claims")
    public ResponseDataDTO<LostFoundDtos.ClaimPage> claims(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long itemId,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.claims(clubId, userKey(userContext), itemId, page), "요청을 처리했습니다.");
    }

    @PutMapping("/admin/more/lost-found/{itemId}/claims/{claimId}/review")
    public ResponseDataDTO<LostFoundDtos.Claim> review(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long itemId,
            @PathVariable Long claimId,
            @Valid @RequestBody LostFoundDtos.ReviewClaim request) {
        return ResponseDataDTO.of(
                service.review(clubId, userKey(userContext), itemId, claimId, request),
                "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/lost-found/{itemId}/hand-over")
    public ResponseDataDTO<LostFoundDtos.Item> handOver(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long itemId,
            @Valid @RequestBody LostFoundDtos.ItemAction request) {
        return ResponseDataDTO.of(
                service.handOver(clubId, userKey(userContext), itemId, request), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/lost-found/{itemId}/archive")
    public ResponseDataDTO<LostFoundDtos.Item> archive(
            @PathVariable Long clubId,
            UserContext userContext,
            @PathVariable Long itemId,
            @Valid @RequestBody LostFoundDtos.ItemAction request) {
        return ResponseDataDTO.of(
                service.archive(clubId, userKey(userContext), itemId, request), "요청을 처리했습니다.");
    }

    @GetMapping("/admin/more/lost-found/claims")
    public ResponseDataDTO<LostFoundDtos.ClaimPage> pendingClaims(
            @PathVariable Long clubId,
            UserContext userContext,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.pendingClaims(clubId, userKey(userContext), page), "찾기 신청 검토 큐를 조회했습니다.");
    }

    private String userKey(UserContext context) {
        if (context == null || context.getUserKey() == null || context.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return context.getUserKey();
    }
}
