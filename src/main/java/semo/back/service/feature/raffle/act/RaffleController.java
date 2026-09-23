package semo.back.service.feature.raffle.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.raffle.biz.RaffleService;
import semo.back.service.feature.raffle.vo.RaffleDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class RaffleController {
    private final RaffleService service;

    @ModelAttribute
    public void privateResponse(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/more/raffles")
    public ResponseDataDTO<RaffleDtos.Page> userList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), false, status, query, page), "무료 추첨을 조회했습니다.");
    }

    @GetMapping("/more/raffles/{raffleId}")
    public ResponseDataDTO<RaffleDtos.Detail> userDetail(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @RequestParam(defaultValue = "0") int roundPage) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), raffleId, false, roundPage), "무료 추첨을 조회했습니다.");
    }

    @GetMapping("/admin/more/raffles")
    public ResponseDataDTO<RaffleDtos.Page> adminList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), true, status, query, page), "무료 추첨을 조회했습니다.");
    }

    @GetMapping("/admin/more/raffles/{raffleId}")
    public ResponseDataDTO<RaffleDtos.Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @RequestParam(defaultValue = "0") int roundPage) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), raffleId, true, roundPage), "무료 추첨을 조회했습니다.");
    }

    @GetMapping("/admin/more/raffles/{raffleId}/entries")
    public ResponseDataDTO<RaffleDtos.EntryPage> entries(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.entrants(clubId, key(user), raffleId, page), "응모 내역을 조회했습니다.");
    }

    @PostMapping("/admin/more/raffles")
    public ResponseDataDTO<RaffleDtos.Detail> create(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.DraftRequest input) {
        return ResponseDataDTO.of(service.create(clubId, key(user), input), "초안을 저장했습니다.");
    }

    @PutMapping("/admin/more/raffles/{raffleId}")
    public ResponseDataDTO<RaffleDtos.Detail> edit(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.DraftRequest input) {
        return ResponseDataDTO.of(service.edit(clubId, key(user), raffleId, input), "초안을 저장했습니다.");
    }

    @PostMapping("/admin/more/raffles/{raffleId}/publish")
    public ResponseDataDTO<RaffleDtos.Detail> publish(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.operate(clubId, key(user), raffleId, "publish", input), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/raffles/{raffleId}/close")
    public ResponseDataDTO<RaffleDtos.Detail> close(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.operate(clubId, key(user), raffleId, "close", input), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/raffles/{raffleId}/draw")
    public ResponseDataDTO<RaffleDtos.Detail> draw(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.operate(clubId, key(user), raffleId, "draw", input), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/raffles/{raffleId}/redraw")
    public ResponseDataDTO<RaffleDtos.Detail> redraw(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.operate(clubId, key(user), raffleId, "redraw", input), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/raffles/{raffleId}/cancel")
    public ResponseDataDTO<RaffleDtos.Detail> cancel(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.operate(clubId, key(user), raffleId, "cancel", input), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/raffles/{raffleId}/delete")
    public ResponseDataDTO<Boolean> delete(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.ActionRequest input) {
        service.operate(clubId, key(user), raffleId, "delete", input);

        return ResponseDataDTO.of(true, "초안을 삭제했습니다.");
    }

    @PostMapping("/more/raffles/{raffleId}/enter")
    public ResponseDataDTO<RaffleDtos.Detail> enter(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.participate(clubId, key(user), raffleId, "enter", input), "요청을 처리했습니다.");
    }

    @PostMapping("/more/raffles/{raffleId}/withdraw")
    public ResponseDataDTO<RaffleDtos.Detail> withdraw(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.participate(clubId, key(user), raffleId, "withdraw", input), "요청을 처리했습니다.");
    }

    @PostMapping("/more/raffles/{raffleId}/confirm")
    public ResponseDataDTO<RaffleDtos.Detail> confirm(
            @PathVariable Long clubId,
            @PathVariable Long raffleId,
            UserContext user,
            @Valid @RequestBody RaffleDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.participate(clubId, key(user), raffleId, "confirm", input), "요청을 처리했습니다.");
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
