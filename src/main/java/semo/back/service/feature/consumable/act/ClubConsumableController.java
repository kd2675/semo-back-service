package semo.back.service.feature.consumable.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.consumable.biz.ClubConsumableService;
import semo.back.service.feature.consumable.vo.ConsumableContracts.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class ClubConsumableController {
    private final ClubConsumableService service;

    @GetMapping("/more/consumables")
    public ResponseDataDTO<Home> getHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int itemPage,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String itemQuery,
            @RequestParam(defaultValue = "") String requestQuery,
            @RequestParam(defaultValue = "REQUESTED") String status,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @RequestParam(defaultValue = "false") boolean lowStockOnly,
            @RequestParam(required = false) Long requestId) {
        return ResponseDataDTO.of(
                service.getHome(
                        clubId,
                        userKey(user),
                        false,
                        itemPage,
                        page,
                        itemQuery,
                        requestQuery,
                        status,
                        includeInactive,
                        lowStockOnly,
                        requestId));
    }

    @GetMapping("/admin/more/consumables")
    public ResponseDataDTO<Home> getAdminHome(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "0") int itemPage,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String itemQuery,
            @RequestParam(defaultValue = "") String requestQuery,
            @RequestParam(defaultValue = "REQUESTED") String status,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @RequestParam(defaultValue = "false") boolean lowStockOnly,
            @RequestParam(required = false) Long requestId) {
        return ResponseDataDTO.of(
                service.getHome(
                        clubId,
                        userKey(user),
                        true,
                        itemPage,
                        page,
                        itemQuery,
                        requestQuery,
                        status,
                        includeInactive,
                        lowStockOnly,
                        requestId));
    }

    @PostMapping("/admin/more/consumables/items")
    public ResponseDataDTO<Item> createItem(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody CatalogRequest request) {
        return ResponseDataDTO.of(service.saveItem(clubId, null, userKey(user), request));
    }

    @PutMapping("/admin/more/consumables/items/{itemId}")
    public ResponseDataDTO<Item> updateItem(
            @PathVariable Long clubId,
            @PathVariable Long itemId,
            UserContext user,
            @Valid @RequestBody CatalogRequest request) {
        return ResponseDataDTO.of(service.saveItem(clubId, itemId, userKey(user), request));
    }

    @PostMapping("/admin/more/consumables/items/{itemId}/movements")
    public ResponseDataDTO<Movement> movement(
            @PathVariable Long clubId,
            @PathVariable Long itemId,
            UserContext user,
            @Valid @RequestBody MovementRequest request) {
        return ResponseDataDTO.of(service.addMovement(clubId, itemId, userKey(user), request));
    }

    @GetMapping("/admin/more/consumables/items/{itemId}/movements")
    public ResponseDataDTO<MovementHistory> movements(
            @PathVariable Long clubId,
            @PathVariable Long itemId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(service.getMovements(clubId, itemId, userKey(user), page));
    }

    @PostMapping("/more/consumables/requests")
    public ResponseDataDTO<RequestRow> request(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody RequestCreate request) {
        return ResponseDataDTO.of(service.createRequest(clubId, userKey(user), request));
    }

    @PutMapping("/more/consumables/requests/{requestId}/cancel")
    public ResponseDataDTO<RequestRow> cancel(
            @PathVariable Long clubId, @PathVariable Long requestId, UserContext user) {
        return ResponseDataDTO.of(
                service.changeStatus(clubId, requestId, userKey(user), null, true));
    }

    @PutMapping("/admin/more/consumables/requests/{requestId}/status")
    public ResponseDataDTO<RequestRow> status(
            @PathVariable Long clubId,
            @PathVariable Long requestId,
            UserContext user,
            @Valid @RequestBody StatusRequest request) {
        return ResponseDataDTO.of(
                service.changeStatus(clubId, requestId, userKey(user), request, false));
    }

    private String userKey(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
