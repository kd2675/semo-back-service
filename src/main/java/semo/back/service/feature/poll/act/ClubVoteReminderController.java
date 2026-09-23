package semo.back.service.feature.poll.act;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import auth.common.core.context.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.poll.biz.ClubVoteReminderService;
import semo.back.service.feature.poll.vo.VoteReminderDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RestController
@RequirePrincipalRole
@RequiredArgsConstructor
@RequestMapping("/api/semo/v1/clubs/{clubId}/schedule/votes/{voteId}/reminder")
public class ClubVoteReminderController {
    private final ClubVoteReminderService service;

    @ModelAttribute
    public void noStore(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping
    public ResponseDataDTO<VoteReminderDtos.Setting> get(
            @PathVariable Long clubId, @PathVariable Long voteId, UserContext user) {
        return ResponseDataDTO.of(service.get(clubId, voteId, key(user)), "마감 알림 설정을 조회했습니다.");
    }

    @PutMapping
    public ResponseDataDTO<VoteReminderDtos.Setting> configure(
            @PathVariable Long clubId,
            @PathVariable Long voteId,
            UserContext user,
            @Valid @RequestBody VoteReminderDtos.Configure request) {
        return ResponseDataDTO.of(
                service.configure(clubId, voteId, key(user), request), "마감 알림 설정을 저장했습니다.");
    }

    private String key(UserContext u) {
        if (u == null || u.getUserKey() == null) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return u.getUserKey();
    }
}
