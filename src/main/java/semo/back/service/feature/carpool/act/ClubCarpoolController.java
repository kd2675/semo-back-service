package semo.back.service.feature.carpool.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.carpool.biz.ClubCarpoolService;
import semo.back.service.feature.carpool.vo.CarpoolContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubCarpoolController {
    private final ClubCarpoolService service;

    @GetMapping("/more/carpool")
    public ResponseDataDTO<Home> home(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "false") boolean myOnly,
            @RequestParam(required = false) Long rideId) {
        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), false, page, query, status, myOnly, rideId));
    }

    @GetMapping("/admin/more/carpool")
    public ResponseDataDTO<Home> adminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "false") boolean myOnly,
            @RequestParam(required = false) Long rideId) {
        return ResponseDataDTO.of(
                service.getHome(clubId, key(user), true, page, query, status, myOnly, rideId));
    }

    @GetMapping("/more/carpool/rides/{rideId}")
    public ResponseDataDTO<Detail> detail(
            @PathVariable Long clubId,
            @PathVariable Long rideId,
            UserContext user,
            @RequestParam(defaultValue = "0") int requestPage,
            @RequestParam(defaultValue = "0") int eventPage) {
        return ResponseDataDTO.of(
                service.getDetail(clubId, rideId, key(user), false, requestPage, eventPage));
    }

    @GetMapping("/admin/more/carpool/rides/{rideId}")
    public ResponseDataDTO<Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long rideId,
            UserContext user,
            @RequestParam(defaultValue = "0") int requestPage,
            @RequestParam(defaultValue = "0") int eventPage) {
        return ResponseDataDTO.of(
                service.getDetail(clubId, rideId, key(user), true, requestPage, eventPage));
    }

    @GetMapping("/more/carpool/rides/{rideId}/meeting")
    public ResponseDataDTO<Meeting> meeting(
            @PathVariable Long clubId,
            @PathVariable Long rideId,
            UserContext user,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(service.getMeeting(clubId, rideId, key(user), false));
    }

    @GetMapping("/admin/more/carpool/rides/{rideId}/meeting")
    public ResponseDataDTO<Meeting> adminMeeting(
            @PathVariable Long clubId,
            @PathVariable Long rideId,
            UserContext user,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(service.getMeeting(clubId, rideId, key(user), true));
    }

    @PostMapping("/more/carpool/rides")
    public ResponseDataDTO<Ride> create(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody RideRequest body) {
        return ResponseDataDTO.of(service.saveRide(clubId, null, key(user), body));
    }

    @PutMapping("/more/carpool/rides/{rideId}")
    public ResponseDataDTO<Ride> update(
            @PathVariable Long clubId,
            @PathVariable Long rideId,
            UserContext user,
            @Valid @RequestBody RideRequest body) {
        return ResponseDataDTO.of(service.saveRide(clubId, rideId, key(user), body));
    }

    @PostMapping("/more/carpool/rides/{rideId}/events")
    public ResponseDataDTO<Event> command(
            @PathVariable Long clubId,
            @PathVariable Long rideId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, rideId, key(user), body, false));
    }

    @PostMapping("/admin/more/carpool/rides/{rideId}/events")
    public ResponseDataDTO<Event> adminCommand(
            @PathVariable Long clubId,
            @PathVariable Long rideId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, rideId, key(user), body, true));
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
