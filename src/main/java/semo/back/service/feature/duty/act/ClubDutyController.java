package semo.back.service.feature.duty.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.duty.biz.ClubDutyService;
import semo.back.service.feature.duty.vo.DutyContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubDutyController {
    private final ClubDutyService service;

    @GetMapping("/more/duties")
    public ResponseDataDTO<Home> home(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "false") boolean myOnly,
            @RequestParam(required = false) Long shiftId) {
        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), false, page, query, status, myOnly, shiftId));
    }

    @GetMapping("/admin/more/duties")
    public ResponseDataDTO<Home> adminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "false") boolean myOnly,
            @RequestParam(required = false) Long shiftId) {
        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), true, page, query, status, myOnly, shiftId));
    }

    @GetMapping("/more/duties/shifts/{shiftId}")
    public ResponseDataDTO<Detail> detail(
            @PathVariable Long clubId,
            @PathVariable Long shiftId,
            UserContext user,
            @RequestParam(defaultValue = "0") int requestPage,
            @RequestParam(defaultValue = "0") int eventPage) {
        return ResponseDataDTO.of(
                service.getDetail(clubId, shiftId, key(user), false, requestPage, eventPage));
    }

    @GetMapping("/admin/more/duties/shifts/{shiftId}")
    public ResponseDataDTO<Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long shiftId,
            UserContext user,
            @RequestParam(defaultValue = "0") int requestPage,
            @RequestParam(defaultValue = "0") int eventPage) {
        return ResponseDataDTO.of(
                service.getDetail(clubId, shiftId, key(user), true, requestPage, eventPage));
    }

    @PostMapping("/admin/more/duties/shifts")
    public ResponseDataDTO<Shift> create(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody ShiftRequest body) {
        return ResponseDataDTO.of(service.saveShift(clubId, null, key(user), body));
    }

    @PutMapping("/admin/more/duties/shifts/{shiftId}")
    public ResponseDataDTO<Shift> update(
            @PathVariable Long clubId,
            @PathVariable Long shiftId,
            UserContext user,
            @Valid @RequestBody ShiftRequest body) {
        return ResponseDataDTO.of(service.saveShift(clubId, shiftId, key(user), body));
    }

    @PostMapping({
        "/more/duties/shifts/{shiftId}/events",
        "/admin/more/duties/shifts/{shiftId}/events"
    })
    public ResponseDataDTO<Event> command(
            @PathVariable Long clubId,
            @PathVariable Long shiftId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, shiftId, key(user), body));
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
