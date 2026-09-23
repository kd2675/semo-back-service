package semo.back.service.feature.qualification.act;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.qualification.biz.ClubQualificationService;
import semo.back.service.feature.qualification.vo.QualificationContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubQualificationController {
    private final ClubQualificationService service;

    @GetMapping("/more/qualifications")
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

    @GetMapping("/more/qualifications/recognitions")
    public ResponseDataDTO<RecognitionPage> recognitions(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ALL") String effect,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getRecognitions(clubId, key(user), false, page, query, effect));
    }

    @GetMapping("/more/qualifications/types")
    public ResponseDataDTO<TypePage> types(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ACTIVE") String status,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(service.getTypes(clubId, key(user), false, page, query, status));
    }

    @GetMapping("/more/qualifications/types/{typeId}")
    public ResponseDataDTO<TypeDetail> typeDetail(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long typeId,
            @RequestParam(defaultValue = "0") int revisionPage,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getTypeDetail(clubId, typeId, key(user), false, revisionPage));
    }

    @GetMapping("/more/qualifications/claims/{claimId}")
    public ResponseDataDTO<Detail> detail(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long claimId,
            @RequestParam(defaultValue = "0") int eventPage,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(service.getDetail(clubId, claimId, key(user), false, eventPage));
    }

    @PostMapping("/more/qualifications/claims")
    public ResponseDataDTO<Claim> createClaim(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody ClaimRequest body) {
        return ResponseDataDTO.of(service.saveClaim(clubId, null, key(user), body, false));
    }

    @PutMapping("/more/qualifications/claims/{claimId}")
    public ResponseDataDTO<Claim> updateClaim(
            @PathVariable Long clubId,
            @PathVariable Long claimId,
            UserContext user,
            @Valid @RequestBody ClaimRequest body) {
        return ResponseDataDTO.of(service.saveClaim(clubId, claimId, key(user), body, false));
    }

    @PostMapping("/more/qualifications/claims/{claimId}/events")
    public ResponseDataDTO<Event> command(
            @PathVariable Long clubId,
            @PathVariable Long claimId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, claimId, key(user), body, false));
    }

    @GetMapping("/admin/more/qualifications")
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

    @GetMapping("/admin/more/qualifications/recognitions")
    public ResponseDataDTO<RecognitionPage> adminRecognitions(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ALL") String effect,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getRecognitions(clubId, key(user), true, page, query, effect));
    }

    @GetMapping("/admin/more/qualifications/types")
    public ResponseDataDTO<TypePage> adminTypes(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ACTIVE") String status,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(service.getTypes(clubId, key(user), true, page, query, status));
    }

    @GetMapping("/admin/more/qualifications/types/{typeId}")
    public ResponseDataDTO<TypeDetail> adminTypeDetail(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long typeId,
            @RequestParam(defaultValue = "0") int revisionPage,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getTypeDetail(clubId, typeId, key(user), true, revisionPage));
    }

    @GetMapping("/admin/more/qualifications/claims/{claimId}")
    public ResponseDataDTO<Detail> adminDetail(
            @PathVariable Long clubId,
            UserContext user,
            @PathVariable Long claimId,
            @RequestParam(defaultValue = "0") int eventPage,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(service.getDetail(clubId, claimId, key(user), true, eventPage));
    }

    @PostMapping("/admin/more/qualifications/claims")
    public ResponseDataDTO<Claim> adminCreateClaim(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody ClaimRequest body) {
        return ResponseDataDTO.of(service.saveClaim(clubId, null, key(user), body, true));
    }

    @PutMapping("/admin/more/qualifications/claims/{claimId}")
    public ResponseDataDTO<Claim> adminUpdateClaim(
            @PathVariable Long clubId,
            @PathVariable Long claimId,
            UserContext user,
            @Valid @RequestBody ClaimRequest body) {
        return ResponseDataDTO.of(service.saveClaim(clubId, claimId, key(user), body, true));
    }

    @PostMapping("/admin/more/qualifications/claims/{claimId}/events")
    public ResponseDataDTO<Event> adminCommand(
            @PathVariable Long clubId,
            @PathVariable Long claimId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, claimId, key(user), body, true));
    }

    @PostMapping("/admin/more/qualifications/types")
    public ResponseDataDTO<Type> createType(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody TypeRequest body) {
        return ResponseDataDTO.of(service.saveType(clubId, null, key(user), body));
    }

    @PutMapping("/admin/more/qualifications/types/{typeId}")
    public ResponseDataDTO<Type> updateType(
            @PathVariable Long clubId,
            @PathVariable Long typeId,
            UserContext user,
            @Valid @RequestBody TypeRequest body) {
        return ResponseDataDTO.of(service.saveType(clubId, typeId, key(user), body));
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
