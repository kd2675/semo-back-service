package semo.back.service.feature.exchange.act;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import auth.common.core.context.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.exchange.biz.ClubExchangeService;
import semo.back.service.feature.exchange.vo.ExchangeDtos.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}")
public class ClubExchangeController {
    private final ClubExchangeService service;

    @GetMapping("/more/exchanges")
    public ResponseDataDTO<Home> memberList(
            UserContext u,
            @PathVariable Long clubId,
            @RequestParam(defaultValue = "DISCOVER") String view,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.list(clubId, key(u), false, view, query, page));
    }

    @GetMapping("/more/exchanges/{id}")
    public ResponseDataDTO<Item> memberDetail(
            UserContext u, @PathVariable Long clubId, @PathVariable Long id) {
        return ok(service.detail(clubId, id, key(u), false));
    }

    @GetMapping("/admin/more/exchanges")
    public ResponseDataDTO<Home> adminList(
            UserContext u,
            @PathVariable Long clubId,
            @RequestParam(defaultValue = "DISCOVER") String view,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.list(clubId, key(u), true, view, query, page));
    }

    @GetMapping("/admin/more/exchanges/{id}")
    public ResponseDataDTO<Item> adminDetail(
            UserContext u, @PathVariable Long clubId, @PathVariable Long id) {
        return ok(service.detail(clubId, id, key(u), true));
    }

    @GetMapping("/admin/more/exchanges/clubs")
    public ResponseDataDTO<Page<ClubOption>> clubs(
            UserContext u,
            @PathVariable Long clubId,
            @RequestParam Long exchangeId,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.clubs(clubId, exchangeId, key(u), query, page));
    }

    @GetMapping("/admin/more/exchanges/{id}/participants")
    public ResponseDataDTO<Page<Participation>> participants(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.participants(clubId, id, key(u), page));
    }

    @GetMapping("/admin/more/exchanges/{id}/history")
    public ResponseDataDTO<Page<Audit>> history(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.history(clubId, id, key(u), page));
    }

    @GetMapping("/more/exchanges/{id}/confirmed-clubs")
    public ResponseDataDTO<Page<ClubOption>> confirmed(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.confirmedClubs(clubId, id, key(u), false, page));
    }

    @GetMapping("/admin/more/exchanges/{id}/confirmed-clubs")
    public ResponseDataDTO<Page<ClubOption>> adminConfirmed(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.confirmedClubs(clubId, id, key(u), true, page));
    }

    @PostMapping("/admin/more/exchanges")
    public ResponseDataDTO<Item> create(
            UserContext u, @PathVariable Long clubId, @RequestBody Input in) {
        return ok(service.create(clubId, key(u), in));
    }

    @PutMapping("/admin/more/exchanges/{id}")
    public ResponseDataDTO<Item> update(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestBody Input in) {
        return ok(service.update(clubId, id, key(u), in));
    }

    @PostMapping("/admin/more/exchanges/{id}/applications")
    public ResponseDataDTO<Item> apply(
            UserContext u, @PathVariable Long clubId, @PathVariable Long id, @RequestBody Join in) {
        return ok(service.join(clubId, id, key(u), in, false));
    }

    @PostMapping("/admin/more/exchanges/{id}/invitations")
    public ResponseDataDTO<Item> invite(
            UserContext u, @PathVariable Long clubId, @PathVariable Long id, @RequestBody Join in) {
        return ok(service.join(clubId, id, key(u), in, true));
    }

    @PostMapping("/admin/more/exchanges/{id}/participants/{participationId}/{action}")
    public ResponseDataDTO<Item> respond(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @PathVariable Long participationId,
            @PathVariable String action,
            @RequestBody Command in) {
        return ok(service.respond(clubId, id, participationId, key(u), action, in));
    }

    @PostMapping("/admin/more/exchanges/{id}/cancel")
    public ResponseDataDTO<Item> cancel(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestBody Command in) {
        return ok(service.cancel(clubId, id, key(u), in));
    }

    private <T> ResponseDataDTO<T> ok(T value) {
        return ResponseDataDTO.of(value, "모임 교류 요청을 처리했습니다.");
    }

    private String key(UserContext u) {
        if (u == null || u.getUserKey() == null || u.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return u.getUserKey();
    }
}
