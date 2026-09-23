package semo.back.service.feature.recordsearch.act;

import java.time.LocalDate;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.feature.recordsearch.biz.RecordSearchService;
import semo.back.service.feature.recordsearch.vo.RecordSearchContracts.Result;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/profile/record-search")
public class RecordSearchController {
    private final RecordSearchService service;

    @GetMapping
    public ResponseEntity<ResponseDataDTO<Result>> search(
            UserContext context,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) Long clubId,
            @RequestParam(defaultValue = "ALL") String kind,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate to,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ResponseDataDTO.of(
                                service.search(
                                        context == null ? null : context.getUserKey(),
                                        q,
                                        clubId,
                                        kind,
                                        from,
                                        to,
                                        page),
                                "기록 검색 성공"));
    }
}
