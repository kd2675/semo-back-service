package semo.back.service.feature.equipment.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.feature.equipment.biz.ClubEquipmentService;
import semo.back.service.feature.equipment.vo.EquipmentContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubEquipmentController {
    private final ClubEquipmentService service;

    @GetMapping("/more/equipment")
    public ResponseDataDTO<Home> getHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int itemPage,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "true") boolean activeOnly) {
        return ResponseDataDTO.of(
                service.getHome(clubId, user.getUserKey(), false, itemPage, page, activeOnly));
    }

    @GetMapping("/admin/more/equipment")
    public ResponseDataDTO<Home> getAdminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int itemPage,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "true") boolean activeOnly) {
        return ResponseDataDTO.of(
                service.getHome(clubId, user.getUserKey(), true, itemPage, page, activeOnly));
    }

    @PostMapping("/admin/more/equipment/items")
    public ResponseDataDTO<?> createResource(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody CatalogRequest request) {
        return ResponseDataDTO.of(service.saveItem(clubId, null, user.getUserKey(), request));
    }

    @PutMapping("/admin/more/equipment/items/{itemId}")
    public ResponseDataDTO<?> updateResource(
            @PathVariable Long clubId,
            @PathVariable Long itemId,
            UserContext user,
            @Valid @RequestBody CatalogRequest request) {
        return ResponseDataDTO.of(service.saveItem(clubId, itemId, user.getUserKey(), request));
    }

    @PostMapping("/more/equipment/requests")
    public ResponseDataDTO<?> request(
            @PathVariable Long clubId, UserContext user, @Valid @RequestBody LoanRequest request) {
        return ResponseDataDTO.of(service.requestLoan(clubId, user.getUserKey(), request));
    }

    @PutMapping("/more/equipment/requests/{requestId}/cancel")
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

    @PutMapping("/admin/more/equipment/requests/{requestId}/status")
    public ResponseDataDTO<?> changeStatus(
            @PathVariable Long clubId,
            @PathVariable Long requestId,
            UserContext user,
            @Valid @RequestBody StatusRequest request) {
        return ResponseDataDTO.of(
                service.changeStatus(clubId, requestId, user.getUserKey(), request, false));
    }
}
