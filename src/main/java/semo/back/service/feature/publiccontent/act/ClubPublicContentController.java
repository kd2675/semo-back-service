package semo.back.service.feature.publiccontent.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.publiccontent.biz.ClubPublicContentService;
import semo.back.service.feature.publiccontent.vo.PublicContentFeed;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}/board/public-content")
@RequiredArgsConstructor
public class ClubPublicContentController {
    private final ClubPublicContentService service;

    @GetMapping
    public ResponseDataDTO<PublicContentFeed> get(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String kind,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page) {
        if (user == null || user.getUserKey() == null) {
            throw new SemoException.UnauthorizedException("Login required");
        }

        return ResponseDataDTO.of(
                service.board(clubId, user.getUserKey(), kind, search, page), "모임 공개 콘텐츠 조회 성공");
    }
}
