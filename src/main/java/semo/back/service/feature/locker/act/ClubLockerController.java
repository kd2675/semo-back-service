package semo.back.service.feature.locker.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.locker.biz.ClubLockerService;
import semo.back.service.feature.locker.vo.LockerContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubLockerController {
    private final ClubLockerService service;

    @GetMapping("/more/lockers")
    public ResponseDataDTO<Home> home(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int resourcePage,
            @RequestParam(defaultValue = "0") int allocationPage,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(required = false) Long allocationId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getHome(
                        clubId,
                        key(user),
                        false,
                        resourcePage,
                        allocationPage,
                        query,
                        status,
                        allocationId));
    }

    @GetMapping("/admin/more/lockers")
    public ResponseDataDTO<Home> adminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int resourcePage,
            @RequestParam(defaultValue = "0") int allocationPage,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "WAITING") String status,
            @RequestParam(required = false) Long allocationId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getHome(
                        clubId,
                        key(user),
                        true,
                        resourcePage,
                        allocationPage,
                        query,
                        status,
                        allocationId));
    }

    @GetMapping("/more/lockers/allocations/{allocationId}")
    public ResponseDataDTO<Detail> detail(
            @PathVariable Long clubId,
            @PathVariable Long allocationId,
            UserContext user,
            @RequestParam(defaultValue = "0") int eventPage,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getDetail(clubId, allocationId, key(user), false, eventPage));
    }

    @GetMapping("/admin/more/lockers/allocations/{allocationId}")
    public ResponseDataDTO<Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long allocationId,
            UserContext user,
            @RequestParam(defaultValue = "0") int eventPage,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getDetail(clubId, allocationId, key(user), true, eventPage));
    }

    @PostMapping("/more/lockers/allocations")
    public ResponseDataDTO<Event> request(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody RequestRequest body) {
        return ResponseDataDTO.of(service.requestAllocation(clubId, key(user), body, false));
    }

    @PostMapping("/admin/more/lockers/allocations")
    public ResponseDataDTO<Event> adminRequest(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody RequestRequest body) {
        return ResponseDataDTO.of(service.requestAllocation(clubId, key(user), body, true));
    }

    @PostMapping("/more/lockers/allocations/{allocationId}/events")
    public ResponseDataDTO<Event> command(
            @PathVariable Long clubId,
            @PathVariable Long allocationId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, allocationId, key(user), body, false));
    }

    @PostMapping("/admin/more/lockers/allocations/{allocationId}/events")
    public ResponseDataDTO<Event> adminCommand(
            @PathVariable Long clubId,
            @PathVariable Long allocationId,
            UserContext user,
            @Valid @RequestBody EventRequest body) {
        return ResponseDataDTO.of(service.command(clubId, allocationId, key(user), body, true));
    }

    @PostMapping("/admin/more/lockers/resources")
    public ResponseDataDTO<Resource> createResource(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody ResourceRequest body) {
        return ResponseDataDTO.of(service.saveResource(clubId, null, key(user), body));
    }

    @PutMapping("/admin/more/lockers/resources/{resourceId}")
    public ResponseDataDTO<Resource> updateResource(
            @PathVariable Long clubId,
            @PathVariable Long resourceId,
            UserContext user,
            @Valid @RequestBody ResourceRequest body) {
        return ResponseDataDTO.of(service.saveResource(clubId, resourceId, key(user), body));
    }

    @GetMapping("/admin/more/lockers/resources/{resourceId}")
    public ResponseDataDTO<ResourceDetail> resourceDetail(
            @PathVariable Long clubId,
            @PathVariable Long resourceId,
            UserContext user,
            @RequestParam(defaultValue = "0") int eventPage,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        return ResponseDataDTO.of(
                service.getResourceDetail(clubId, resourceId, key(user), eventPage));
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
