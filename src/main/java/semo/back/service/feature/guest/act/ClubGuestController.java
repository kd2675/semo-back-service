package semo.back.service.feature.guest.act;

import auth.common.core.context.*;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.guest.biz.ClubGuestService;
import semo.back.service.feature.guest.vo.GuestDtos.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1")
public class ClubGuestController {
    private final ClubGuestService service;

    @GetMapping("/guest/clubs")
    public ResponseDataDTO<Page<ClubInfo>> discover(
            UserContext u,
            @RequestParam(required = false) Long clubId,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.discover(key(u), clubId, query, page));
    }

    @GetMapping("/guest/clubs/{clubId}")
    public ResponseDataDTO<ClubInfo> club(UserContext u, @PathVariable Long clubId) {
        return ok(service.clubInfo(clubId, key(u)));
    }

    @GetMapping("/guest/applications")
    public ResponseDataDTO<Page<Application>> mine(
            UserContext u, @RequestParam(defaultValue = "0") int page) {
        return ok(service.mine(key(u), page));
    }

    @PostMapping("/guest/clubs/{clubId}/applications")
    public ResponseDataDTO<Application> apply(
            UserContext u, @PathVariable Long clubId, @RequestBody Input in) {
        return ok(service.apply(clubId, key(u), in, false));
    }

    @GetMapping("/guest/clubs/{clubId}/applications/{id}")
    public ResponseDataDTO<Application> own(
            UserContext u, @PathVariable Long clubId, @PathVariable Long id) {
        return ok(service.detail(clubId, id, key(u), false, false));
    }

    @PostMapping("/guest/clubs/{clubId}/applications/{id}/cancel")
    public ResponseDataDTO<Application> cancel(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestBody Command in) {
        return ok(service.cancel(clubId, id, key(u), in, false));
    }

    @GetMapping("/clubs/{clubId}/more/guests")
    public ResponseDataDTO<Home> home(
            UserContext u,
            @PathVariable Long clubId,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.home(clubId, key(u), false, status, page));
    }

    @GetMapping("/clubs/{clubId}/admin/more/guests")
    public ResponseDataDTO<Home> adminHome(
            UserContext u,
            @PathVariable Long clubId,
            @RequestParam(defaultValue = "PENDING") String status,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.home(clubId, key(u), true, status, page));
    }

    @GetMapping("/clubs/{clubId}/more/guests/candidates")
    public ResponseDataDTO<Page<Candidate>> candidates(
            UserContext u,
            @PathVariable Long clubId,
            @RequestParam String query,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.candidates(clubId, key(u), query, page));
    }

    @PostMapping("/clubs/{clubId}/more/guests/applications")
    public ResponseDataDTO<Application> memberApply(
            UserContext u, @PathVariable Long clubId, @RequestBody Input in) {
        return ok(service.apply(clubId, key(u), in, true));
    }

    @GetMapping("/clubs/{clubId}/more/guests/{id}")
    public ResponseDataDTO<Application> memberDetail(
            UserContext u, @PathVariable Long clubId, @PathVariable Long id) {
        return ok(service.detail(clubId, id, key(u), false, true));
    }

    @GetMapping("/clubs/{clubId}/admin/more/guests/{id}")
    public ResponseDataDTO<Application> adminDetail(
            UserContext u, @PathVariable Long clubId, @PathVariable Long id) {
        return ok(service.detail(clubId, id, key(u), true, true));
    }

    @PostMapping("/clubs/{clubId}/more/guests/applications/{id}/withdraw")
    public ResponseDataDTO<Application> withdraw(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestBody Command in) {
        return ok(service.cancel(clubId, id, key(u), in, true));
    }

    @PostMapping("/clubs/{clubId}/admin/more/guests/applications/{id}/{action}")
    public ResponseDataDTO<Application> review(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @PathVariable String action,
            @RequestBody Command in) {
        return ok(service.review(clubId, id, key(u), action, in));
    }

    @PutMapping("/clubs/{clubId}/admin/more/guests/policy")
    public ResponseDataDTO<Policy> policy(
            UserContext u, @PathVariable Long clubId, @RequestBody Policy in) {
        return ok(service.policy(clubId, key(u), in));
    }

    @GetMapping("/clubs/{clubId}/admin/more/guests/{id}/history")
    public ResponseDataDTO<Page<Audit>> history(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.history(clubId, id, key(u), page));
    }

    @GetMapping("/guest/clubs/{clubId}/schedules")
    public ResponseDataDTO<Page<ScheduleOption>> schedules(
            UserContext u, @PathVariable Long clubId, @RequestParam(defaultValue = "0") int page) {
        return ok(service.schedules(clubId, key(u), page));
    }

    private <T> ResponseDataDTO<T> ok(T v) {
        return ResponseDataDTO.of(v, "게스트 신청 요청을 처리했습니다.");
    }

    private String key(UserContext u) {
        if (u == null || u.getUserKey() == null || u.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return u.getUserKey();
    }
}
