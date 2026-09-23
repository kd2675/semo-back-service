package semo.back.service.feature.benefit.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.benefit.biz.ClubBenefitService;
import semo.back.service.feature.benefit.vo.BenefitContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubBenefitController {
    private final ClubBenefitService service;

    @GetMapping("/more/benefits")
    public ResponseDataDTO<Home> home(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(defaultValue = "false") boolean myOnly,
            @RequestParam(required = false) Long benefitId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), false, page, query, status, myOnly, benefitId));
    }

    @GetMapping("/admin/more/benefits")
    public ResponseDataDTO<Home> adminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(defaultValue = "false") boolean myOnly,
            @RequestParam(required = false) Long benefitId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), true, page, query, status, myOnly, benefitId));
    }

    @GetMapping("/more/benefits/benefits/{benefitId}")
    public ResponseDataDTO<Detail> detail(
            @PathVariable Long clubId,
            @PathVariable Long benefitId,
            UserContext user,
            @RequestParam(defaultValue = "0") int issuancePage,
            @RequestParam(defaultValue = "0") int eventPage,
            @RequestParam(required = false) Long issuanceId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getDetail(
                        clubId, benefitId, key(user), false, issuancePage, eventPage, issuanceId));
    }

    @GetMapping("/admin/more/benefits/benefits/{benefitId}")
    public ResponseDataDTO<Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long benefitId,
            UserContext user,
            @RequestParam(defaultValue = "0") int issuancePage,
            @RequestParam(defaultValue = "0") int eventPage,
            @RequestParam(required = false) Long issuanceId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getDetail(
                        clubId, benefitId, key(user), true, issuancePage, eventPage, issuanceId));
    }

    @PostMapping("/admin/more/benefits/benefits")
    public ResponseDataDTO<Benefit> create(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody BenefitRequest body) {
        return ResponseDataDTO.of(service.saveBenefit(clubId, null, key(user), body));
    }

    @PutMapping("/admin/more/benefits/benefits/{benefitId}")
    public ResponseDataDTO<Benefit> update(
            @PathVariable Long clubId,
            @PathVariable Long benefitId,
            UserContext user,
            @Valid @RequestBody BenefitRequest body) {
        return ResponseDataDTO.of(service.saveBenefit(clubId, benefitId, key(user), body));
    }

    @PostMapping("/more/benefits/benefits/{benefitId}/events")
    public ResponseDataDTO<Event> command(
            @PathVariable Long clubId,
            @PathVariable Long benefitId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, benefitId, key(user), body, false));
    }

    @PostMapping("/admin/more/benefits/benefits/{benefitId}/events")
    public ResponseDataDTO<Event> adminCommand(
            @PathVariable Long clubId,
            @PathVariable Long benefitId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, benefitId, key(user), body, true));
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
