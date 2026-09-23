package semo.back.service.feature.maintenance.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.maintenance.biz.ClubMaintenanceService;
import semo.back.service.feature.maintenance.vo.MaintenanceContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubMaintenanceController {
    private final ClubMaintenanceService service;

    @GetMapping("/more/maintenance")
    public ResponseDataDTO<Home> home(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int resourcePage,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String resourceQuery,
            @RequestParam(defaultValue = "") String ticketQuery,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @RequestParam(defaultValue = "false") boolean dueOnly,
            @RequestParam(required = false) Long ticketId) {
        return ResponseDataDTO.of(
                service.getHome(
                        clubId,
                        key(user),
                        false,
                        resourcePage,
                        page,
                        resourceQuery,
                        ticketQuery,
                        status,
                        includeInactive,
                        dueOnly,
                        ticketId));
    }

    @GetMapping("/admin/more/maintenance")
    public ResponseDataDTO<Home> adminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int resourcePage,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String resourceQuery,
            @RequestParam(defaultValue = "") String ticketQuery,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @RequestParam(defaultValue = "false") boolean dueOnly,
            @RequestParam(required = false) Long ticketId) {
        return ResponseDataDTO.of(
                service.getHome(
                        clubId,
                        key(user),
                        true,
                        resourcePage,
                        page,
                        resourceQuery,
                        ticketQuery,
                        status,
                        includeInactive,
                        dueOnly,
                        ticketId));
    }

    @PostMapping("/admin/more/maintenance/facilities")
    public ResponseDataDTO<Facility> createFacility(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody FacilityRequest request) {
        return ResponseDataDTO.of(service.saveFacility(clubId, null, key(user), request));
    }

    @PutMapping("/admin/more/maintenance/facilities/{facilityId}")
    public ResponseDataDTO<Facility> updateFacility(
            @PathVariable Long clubId,
            @PathVariable Long facilityId,
            UserContext user,
            @Valid @RequestBody FacilityRequest request) {
        return ResponseDataDTO.of(service.saveFacility(clubId, facilityId, key(user), request));
    }

    @GetMapping("/admin/more/maintenance/facilities/{facilityId}/inspections")
    public ResponseDataDTO<InspectionHistory> inspections(
            @PathVariable Long clubId,
            @PathVariable Long facilityId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(service.getInspections(clubId, facilityId, key(user), page));
    }

    @PostMapping("/admin/more/maintenance/facilities/{facilityId}/inspections")
    public ResponseDataDTO<Inspection> inspect(
            @PathVariable Long clubId,
            @PathVariable Long facilityId,
            UserContext user,
            @Valid @RequestBody InspectionRequest request) {
        return ResponseDataDTO.of(service.inspect(clubId, facilityId, key(user), request));
    }

    @PostMapping("/more/maintenance/tickets")
    public ResponseDataDTO<Ticket> report(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody TicketRequest request) {
        return ResponseDataDTO.of(service.report(clubId, key(user), request));
    }

    @GetMapping("/more/maintenance/tickets/{ticketId}")
    public ResponseDataDTO<TicketDetail> ticket(
            @PathVariable Long clubId,
            @PathVariable Long ticketId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(service.getTicket(clubId, ticketId, key(user), false, page));
    }

    @GetMapping("/admin/more/maintenance/tickets/{ticketId}")
    public ResponseDataDTO<TicketDetail> adminTicket(
            @PathVariable Long clubId,
            @PathVariable Long ticketId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(service.getTicket(clubId, ticketId, key(user), true, page));
    }

    @PostMapping({
        "/more/maintenance/tickets/{ticketId}/events",
        "/admin/more/maintenance/tickets/{ticketId}/events"
    })
    public ResponseDataDTO<TicketEvent> command(
            @PathVariable Long clubId,
            @PathVariable Long ticketId,
            UserContext user,
            @Valid @RequestBody EventRequest request) {
        return ResponseDataDTO.of(service.command(clubId, ticketId, key(user), request));
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
