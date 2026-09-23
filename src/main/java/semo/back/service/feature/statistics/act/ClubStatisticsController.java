package semo.back.service.feature.statistics.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.statistics.biz.ClubStatisticsService;
import semo.back.service.feature.statistics.vo.ClubStatisticsResponse;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}/admin/statistics")
public class ClubStatisticsController {
    private final ClubStatisticsService service;

    @GetMapping
    public ResponseEntity<ResponseDataDTO<ClubStatisticsResponse>> getStatistics(
            @PathVariable Long clubId,
            @RequestParam(required = false) Integer days,
            @RequestParam(required = false) String endDate,
            UserContext user) {
        if (user == null || !StringUtils.hasText(user.getUserKey())) {
            throw new SemoException.UnauthorizedException("Login required");
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ResponseDataDTO.of(
                                service.getStatistics(clubId, user.getUserKey(), days, endDate),
                                "모임 통계 조회 성공"));
    }
}
