package semo.back.service.feature.reservation.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.feature.reservation.biz.ClubReservationService;
import semo.back.service.feature.reservation.vo.ReservationContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubReservationController {
    private final ClubReservationService service;

    @GetMapping("/more/reservations")
    public ResponseDataDTO<Home> getHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int itemPage,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "true") boolean activeOnly,
            @RequestParam(required = false) java.time.LocalDate date,
            @RequestParam(defaultValue = "0") int slotPage) {
        return ResponseDataDTO.of(
                service.getHome(
                        clubId,
                        user.getUserKey(),
                        false,
                        itemPage,
                        page,
                        activeOnly,
                        date,
                        slotPage));
    }

    @GetMapping("/admin/more/reservations")
    public ResponseDataDTO<Home> getAdminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int itemPage,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "true") boolean activeOnly,
            @RequestParam(required = false) java.time.LocalDate date,
            @RequestParam(defaultValue = "0") int slotPage) {
        return ResponseDataDTO.of(
                service.getHome(
                        clubId,
                        user.getUserKey(),
                        true,
                        itemPage,
                        page,
                        activeOnly,
                        date,
                        slotPage));
    }

    @PostMapping("/admin/more/reservations/spaces")
    public ResponseDataDTO<?> createResource(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody CatalogRequest request) {
        return ResponseDataDTO.of(service.saveSpace(clubId, null, user.getUserKey(), request));
    }

    @PutMapping("/admin/more/reservations/spaces/{spaceId}")
    public ResponseDataDTO<?> updateResource(
            @PathVariable Long clubId,
            @PathVariable Long spaceId,
            UserContext user,
            @Valid @RequestBody CatalogRequest request) {
        return ResponseDataDTO.of(service.saveSpace(clubId, spaceId, user.getUserKey(), request));
    }

    @PostMapping("/more/reservations/requests")
    public ResponseDataDTO<?> request(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody BookingRequest request) {
        return ResponseDataDTO.of(service.requestBooking(clubId, user.getUserKey(), request));
    }

    @PutMapping("/more/reservations/requests/{requestId}/cancel")
    public ResponseDataDTO<?> cancel(
            @PathVariable Long clubId, @PathVariable Long requestId, UserContext user) {
        return ResponseDataDTO.of(
                service.changeStatus(
                        clubId,
                        requestId,
                        user.getUserKey(),
                        new StatusRequest("CANCELLED", "신청자 취소"),
                        true));
    }

    @PutMapping("/admin/more/reservations/requests/{requestId}/status")
    public ResponseDataDTO<?> changeStatus(
            @PathVariable Long clubId,
            @PathVariable Long requestId,
            UserContext user,
            @Valid @RequestBody StatusRequest request) {
        return ResponseDataDTO.of(
                service.changeStatus(clubId, requestId, user.getUserKey(), request, false));
    }
}
