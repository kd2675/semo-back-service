package semo.back.service.feature.marketplace.act;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import auth.common.core.context.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.marketplace.biz.ClubMarketService;
import semo.back.service.feature.marketplace.vo.MarketDtos.*;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}")
public class ClubMarketController {
    private final ClubMarketService service;

    @GetMapping("/more/marketplace")
    public ResponseDataDTO<Home> memberList(
            UserContext u,
            @PathVariable Long clubId,
            @RequestParam(defaultValue = "ALL") String view,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "ALL") String type,
            @RequestParam(defaultValue = "ALL") String category,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.list(clubId, key(u), false, view, status, type, category, query, page));
    }

    @GetMapping("/more/marketplace/{id}")
    public ResponseDataDTO<Detail> memberDetail(
            UserContext u, @PathVariable Long clubId, @PathVariable Long id) {
        return ok(service.detail(clubId, id, key(u), false));
    }

    @GetMapping("/more/marketplace/reports")
    public ResponseDataDTO<Page<Report>> memberReports(
            UserContext u,
            @PathVariable Long clubId,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.reports(clubId, key(u), false, status, page));
    }

    @GetMapping("/more/marketplace/{id}/applications")
    public ResponseDataDTO<Page<Application>> memberApplications(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.applications(clubId, id, key(u), false, page));
    }

    @GetMapping("/more/marketplace/{id}/versions")
    public ResponseDataDTO<Page<Version>> memberVersions(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.versions(clubId, id, key(u), false, page));
    }

    @GetMapping("/more/marketplace/{id}/history")
    public ResponseDataDTO<Page<Audit>> memberHistory(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.history(clubId, id, key(u), false, page));
    }

    @GetMapping("/admin/more/marketplace")
    public ResponseDataDTO<Home> adminList(
            UserContext u,
            @PathVariable Long clubId,
            @RequestParam(defaultValue = "ALL") String view,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "ALL") String type,
            @RequestParam(defaultValue = "ALL") String category,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.list(clubId, key(u), true, view, status, type, category, query, page));
    }

    @GetMapping("/admin/more/marketplace/{id}")
    public ResponseDataDTO<Detail> adminDetail(
            UserContext u, @PathVariable Long clubId, @PathVariable Long id) {
        return ok(service.detail(clubId, id, key(u), true));
    }

    @GetMapping("/admin/more/marketplace/reports")
    public ResponseDataDTO<Page<Report>> adminReports(
            UserContext u,
            @PathVariable Long clubId,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.reports(clubId, key(u), true, status, page));
    }

    @GetMapping("/admin/more/marketplace/{id}/applications")
    public ResponseDataDTO<Page<Application>> adminApplications(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.applications(clubId, id, key(u), true, page));
    }

    @GetMapping("/admin/more/marketplace/{id}/versions")
    public ResponseDataDTO<Page<Version>> adminVersions(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.versions(clubId, id, key(u), true, page));
    }

    @GetMapping("/admin/more/marketplace/{id}/history")
    public ResponseDataDTO<Page<Audit>> adminHistory(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page) {
        return ok(service.history(clubId, id, key(u), true, page));
    }

    @PostMapping("/more/marketplace")
    public ResponseDataDTO<Detail> create(
            UserContext u, @PathVariable Long clubId, @RequestBody Input in) {
        return ok(service.create(clubId, key(u), in));
    }

    @PutMapping("/more/marketplace/{id}")
    public ResponseDataDTO<Detail> update(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestBody Input in) {
        return ok(service.update(clubId, id, key(u), in));
    }

    @PostMapping("/more/marketplace/{id}/applications")
    public ResponseDataDTO<Detail> apply(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestBody Apply in) {
        return ok(service.apply(clubId, id, key(u), in));
    }

    @PostMapping("/more/marketplace/{id}/applications/{applicationId}/{action}")
    public ResponseDataDTO<Detail> action(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @PathVariable Long applicationId,
            @PathVariable String action,
            @RequestBody Command in) {
        return ok(service.applicationAction(clubId, id, applicationId, key(u), action, in));
    }

    @PostMapping("/more/marketplace/{id}/status/{action}")
    public ResponseDataDTO<Detail> status(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @PathVariable String action,
            @RequestBody Command in) {
        return ok(service.itemAction(clubId, id, key(u), action, in));
    }

    @PostMapping("/more/marketplace/{id}/reports")
    public ResponseDataDTO<Report> report(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestBody ReportInput in) {
        return ok(service.report(clubId, id, key(u), in));
    }

    @PostMapping("/admin/more/marketplace/reports/{id}/review")
    public ResponseDataDTO<Report> review(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestBody Review in) {
        return ok(service.review(clubId, id, key(u), in));
    }

    @PostMapping("/admin/more/marketplace/{id}/hide")
    public ResponseDataDTO<Detail> hide(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestBody Command in) {
        return ok(service.moderate(clubId, id, key(u), true, in));
    }

    @PostMapping("/admin/more/marketplace/{id}/restore")
    public ResponseDataDTO<Detail> restore(
            UserContext u,
            @PathVariable Long clubId,
            @PathVariable Long id,
            @RequestBody Command in) {
        return ok(service.moderate(clubId, id, key(u), false, in));
    }

    @PutMapping("/admin/more/marketplace/policy")
    public ResponseDataDTO<Policy> policy(
            UserContext u, @PathVariable Long clubId, @RequestBody Policy in) {
        return ok(service.updatePolicy(clubId, key(u), in));
    }

    private <T> ResponseDataDTO<T> ok(T data) {
        return ResponseDataDTO.of(data, "장터 요청을 처리했습니다.");
    }

    private String key(UserContext u) {
        if (u == null || u.getUserKey() == null || u.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return u.getUserKey();
    }
}
