package semo.back.service.feature.sponsorship.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.sponsorship.biz.ClubSponsorshipService;
import semo.back.service.feature.sponsorship.vo.SponsorshipContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubSponsorshipController {
    private final ClubSponsorshipService service;

    @GetMapping("/more/sponsorships")
    public ResponseDataDTO<Home> home(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(defaultValue = "false") boolean myOnly,
            @RequestParam(required = false) Long agreementId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getHome(
                        clubId, key(user), false, page, query, status, myOnly, agreementId));
    }

    @GetMapping("/admin/more/sponsorships")
    public ResponseDataDTO<Home> adminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ACTIVE") String status,
            @RequestParam(defaultValue = "false") boolean myOnly,
            @RequestParam(required = false) Long agreementId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), true, page, query, status, myOnly, agreementId));
    }

    @GetMapping("/more/sponsorships/agreements/{agreementId}")
    public ResponseDataDTO<Detail> detail(
            @PathVariable Long clubId,
            @PathVariable Long agreementId,
            UserContext user,
            @RequestParam(defaultValue = "0") int obligationPage,
            @RequestParam(defaultValue = "0") int eventPage,
            @RequestParam(required = false) Long obligationId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getDetail(
                        clubId,
                        agreementId,
                        key(user),
                        false,
                        obligationPage,
                        eventPage,
                        obligationId));
    }

    @GetMapping("/admin/more/sponsorships/agreements/{agreementId}")
    public ResponseDataDTO<Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long agreementId,
            UserContext user,
            @RequestParam(defaultValue = "0") int obligationPage,
            @RequestParam(defaultValue = "0") int eventPage,
            @RequestParam(required = false) Long obligationId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getDetail(
                        clubId,
                        agreementId,
                        key(user),
                        true,
                        obligationPage,
                        eventPage,
                        obligationId));
    }

    @PostMapping("/admin/more/sponsorships/agreements")
    public ResponseDataDTO<Agreement> create(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody AgreementRequest body) {
        return ResponseDataDTO.of(service.saveAgreement(clubId, null, key(user), body));
    }

    @PutMapping("/admin/more/sponsorships/agreements/{agreementId}")
    public ResponseDataDTO<Agreement> update(
            @PathVariable Long clubId,
            @PathVariable Long agreementId,
            UserContext user,
            @Valid @RequestBody AgreementRequest body) {
        return ResponseDataDTO.of(service.saveAgreement(clubId, agreementId, key(user), body));
    }

    @PostMapping("/more/sponsorships/agreements/{agreementId}/events")
    public ResponseDataDTO<Event> command(
            @PathVariable Long clubId,
            @PathVariable Long agreementId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, agreementId, key(user), body, false));
    }

    @PostMapping("/admin/more/sponsorships/agreements/{agreementId}/events")
    public ResponseDataDTO<Event> adminCommand(
            @PathVariable Long clubId,
            @PathVariable Long agreementId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, agreementId, key(user), body, true));
    }

    @GetMapping("/admin/more/sponsorships/members")
    public ResponseDataDTO<AssigneePage> assignees(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(service.getAssignees(clubId, key(user), page, query));
    }

    @PostMapping("/admin/more/sponsorships/agreements/{agreementId}/obligations")
    public ResponseDataDTO<Obligation> createObligation(
            @PathVariable Long clubId,
            @PathVariable Long agreementId,
            UserContext user,
            @Valid @RequestBody ObligationRequest body) {
        return ResponseDataDTO.of(
                service.saveObligation(clubId, agreementId, null, key(user), body));
    }

    @PutMapping("/admin/more/sponsorships/agreements/{agreementId}/obligations/{obligationId}")
    public ResponseDataDTO<Obligation> updateObligation(
            @PathVariable Long clubId,
            @PathVariable Long agreementId,
            @PathVariable Long obligationId,
            UserContext user,
            @Valid @RequestBody ObligationRequest body) {
        return ResponseDataDTO.of(
                service.saveObligation(clubId, agreementId, obligationId, key(user), body));
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
