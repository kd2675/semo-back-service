package semo.back.service.feature.club.act;

import auth.common.core.context.RequirePrincipalRole;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.feature.club.biz.PublicClubDiscoveryService;
import semo.back.service.feature.club.vo.PublicClubPageResponse;
import semo.back.service.feature.club.vo.PublicClubSummaryResponse;
import web.common.core.response.base.dto.ResponseDataDTO;

/** Authenticated discovery of clubs whose visibility is PUBLIC. */
@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/discovery/clubs")
@RequiredArgsConstructor
public class PublicClubDiscoveryController {
    private final PublicClubDiscoveryService discovery;

    @GetMapping
    public ResponseDataDTO<PublicClubPageResponse> search(@RequestParam(defaultValue = "") String query,
                                                        @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(discovery.search(query, page), "공개 모임 검색 성공");
    }

    @GetMapping("/{clubId}")
    public ResponseDataDTO<PublicClubSummaryResponse> get(@PathVariable Long clubId) {
        return ResponseDataDTO.of(discovery.get(clubId), "공개 모임 소개 조회 성공");
    }
}
