package semo.back.service.feature.notice.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.notice.biz.ClubBoardFeedService;
import semo.back.service.feature.notice.vo.ClubNoticeFeedResponse;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequiredArgsConstructor
public class ClubBoardFeedController {
    private final ClubBoardFeedService service;

    @GetMapping("/api/semo/v1/clubs/{clubId}/board/feed")
    public ResponseDataDTO<ClubNoticeFeedResponse> get(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "ALL") String kind,
            @RequestParam(defaultValue = "false") boolean pinnedOnly,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size) {
        if (user == null || user.getUserKey() == null) {
            throw new SemoException.UnauthorizedException("Login required");
        }

        return ResponseDataDTO.of(
                service.getTimeline(
                        clubId, user.getUserKey(), query, kind, pinnedOnly, cursor, size),
                "게시판 조회 성공");
    }
}
