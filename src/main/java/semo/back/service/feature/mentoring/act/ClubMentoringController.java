package semo.back.service.feature.mentoring.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.mentoring.biz.ClubMentoringService;
import semo.back.service.feature.mentoring.vo.MentoringContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubMentoringController {
    private final ClubMentoringService service;

    @GetMapping("/more/mentoring")
    public ResponseDataDTO<Home> home(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "false") boolean myOnly,
            @RequestParam(required = false) Long programId) {
        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), false, page, query, status, myOnly, programId));
    }

    @GetMapping("/admin/more/mentoring")
    public ResponseDataDTO<Home> adminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "false") boolean myOnly,
            @RequestParam(required = false) Long programId) {
        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), true, page, query, status, myOnly, programId));
    }

    @GetMapping("/more/mentoring/programs/{programId}")
    public ResponseDataDTO<Detail> detail(
            @PathVariable Long clubId,
            @PathVariable Long programId,
            UserContext user,
            @RequestParam(defaultValue = "0") int enrollmentPage,
            @RequestParam(defaultValue = "0") int matchPage,
            @RequestParam(defaultValue = "0") int eventPage,
            @RequestParam(required = false) Long matchId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getDetail(
                        clubId,
                        programId,
                        key(user),
                        false,
                        enrollmentPage,
                        matchPage,
                        eventPage,
                        matchId));
    }

    @GetMapping("/admin/more/mentoring/programs/{programId}")
    public ResponseDataDTO<Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long programId,
            UserContext user,
            @RequestParam(defaultValue = "0") int enrollmentPage,
            @RequestParam(defaultValue = "0") int matchPage,
            @RequestParam(defaultValue = "0") int eventPage,
            @RequestParam(required = false) Long matchId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getDetail(
                        clubId,
                        programId,
                        key(user),
                        true,
                        enrollmentPage,
                        matchPage,
                        eventPage,
                        matchId));
    }

    @GetMapping("/admin/more/mentoring/programs/{programId}/candidates")
    public ResponseDataDTO<Selection> candidates(
            @PathVariable Long clubId,
            @PathVariable Long programId,
            UserContext user,
            @RequestParam(defaultValue = "0") int mentorPage,
            @RequestParam(defaultValue = "0") int menteePage,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getCandidates(clubId, programId, key(user), mentorPage, menteePage));
    }

    @PostMapping("/admin/more/mentoring/programs")
    public ResponseDataDTO<Program> create(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody ProgramRequest body) {
        return ResponseDataDTO.of(service.saveProgram(clubId, null, key(user), body));
    }

    @PutMapping("/admin/more/mentoring/programs/{programId}")
    public ResponseDataDTO<Program> update(
            @PathVariable Long clubId,
            @PathVariable Long programId,
            UserContext user,
            @Valid @RequestBody ProgramRequest body) {
        return ResponseDataDTO.of(service.saveProgram(clubId, programId, key(user), body));
    }

    @PostMapping("/more/mentoring/programs/{programId}/events")
    public ResponseDataDTO<Event> command(
            @PathVariable Long clubId,
            @PathVariable Long programId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, programId, key(user), body, false));
    }

    @PostMapping("/admin/more/mentoring/programs/{programId}/events")
    public ResponseDataDTO<Event> adminCommand(
            @PathVariable Long clubId,
            @PathVariable Long programId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, programId, key(user), body, true));
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
