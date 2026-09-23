package semo.back.service.feature.volunteerhours.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.volunteerhours.biz.ClubVolunteerHoursService;
import semo.back.service.feature.volunteerhours.vo.VolunteerHoursContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubVolunteerHoursController {
    private final ClubVolunteerHoursService service;

    @GetMapping("/more/volunteer-hours")
    public ResponseDataDTO<Home> home(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(required = false) Long claimId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), false, page, query, status, claimId));
    }

    @GetMapping("/more/volunteer-hours/claims/{claimId}")
    public ResponseDataDTO<Detail> detail(
            @PathVariable Long clubId,
            @PathVariable Long claimId,
            UserContext user,
            @RequestParam(defaultValue = "0") int eventPage,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(service.getDetail(clubId, claimId, key(user), false, eventPage));
    }

    @PostMapping("/more/volunteer-hours/claims")
    public ResponseDataDTO<Claim> create(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody ClaimRequest body) {
        return ResponseDataDTO.of(service.saveClaim(clubId, null, key(user), body, false));
    }

    @PutMapping("/more/volunteer-hours/claims/{claimId}")
    public ResponseDataDTO<Claim> update(
            @PathVariable Long clubId,
            @PathVariable Long claimId,
            UserContext user,
            @Valid @RequestBody ClaimRequest body) {
        return ResponseDataDTO.of(service.saveClaim(clubId, claimId, key(user), body, false));
    }

    @PostMapping("/more/volunteer-hours/claims/{claimId}/events")
    public ResponseDataDTO<Event> command(
            @PathVariable Long clubId,
            @PathVariable Long claimId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, claimId, key(user), body, false));
    }

    @GetMapping("/admin/more/volunteer-hours")
    public ResponseDataDTO<Home> adminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "SUBMITTED") String status,
            @RequestParam(required = false) Long claimId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), true, page, query, status, claimId));
    }

    @GetMapping("/admin/more/volunteer-hours/claims/{claimId}")
    public ResponseDataDTO<Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long claimId,
            UserContext user,
            @RequestParam(defaultValue = "0") int eventPage,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(service.getDetail(clubId, claimId, key(user), true, eventPage));
    }

    @PostMapping("/admin/more/volunteer-hours/claims")
    public ResponseDataDTO<Claim> adminCreate(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody ClaimRequest body) {
        return ResponseDataDTO.of(service.saveClaim(clubId, null, key(user), body, true));
    }

    @PutMapping("/admin/more/volunteer-hours/claims/{claimId}")
    public ResponseDataDTO<Claim> adminUpdate(
            @PathVariable Long clubId,
            @PathVariable Long claimId,
            UserContext user,
            @Valid @RequestBody ClaimRequest body) {
        return ResponseDataDTO.of(service.saveClaim(clubId, claimId, key(user), body, true));
    }

    @PostMapping("/admin/more/volunteer-hours/claims/{claimId}/events")
    public ResponseDataDTO<Event> adminCommand(
            @PathVariable Long clubId,
            @PathVariable Long claimId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, claimId, key(user), body, true));
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
