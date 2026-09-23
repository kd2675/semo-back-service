package semo.back.service.feature.qa.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.qa.biz.QaService;
import semo.back.service.feature.qa.vo.QaDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class QaController {
    private final QaService service;

    @ModelAttribute
    public void privateResponse(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/more/questions")
    public ResponseDataDTO<QaDtos.Page> userList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "OPEN") String status,
            @RequestParam(defaultValue = "false") boolean mine,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), false, status, mine, query, page), "질문을 조회했습니다.");
    }

    @GetMapping("/more/questions/{questionId}")
    public ResponseDataDTO<QaDtos.Detail> userDetail(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            UserContext user,
            @RequestParam(defaultValue = "0") int answerPage,
            @RequestParam(defaultValue = "0") int historyPage) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), questionId, false, answerPage, historyPage),
                "질문을 조회했습니다.");
    }

    @GetMapping("/admin/more/questions")
    public ResponseDataDTO<QaDtos.Page> adminList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "false") boolean mine,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), true, status, mine, query, page), "질문을 조회했습니다.");
    }

    @GetMapping("/admin/more/questions/{questionId}")
    public ResponseDataDTO<QaDtos.Detail> adminDetail(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            UserContext user,
            @RequestParam(defaultValue = "0") int answerPage,
            @RequestParam(defaultValue = "0") int historyPage) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), questionId, true, answerPage, historyPage),
                "질문을 조회했습니다.");
    }

    @PostMapping("/more/questions")
    public ResponseDataDTO<QaDtos.Detail> create(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody QaDtos.QuestionRequest input) {
        return ResponseDataDTO.of(service.create(clubId, key(user), input), "요청을 처리했습니다.");
    }

    @PutMapping("/more/questions/{questionId}")
    public ResponseDataDTO<QaDtos.Detail> editQuestion(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            UserContext user,
            @Valid @RequestBody QaDtos.QuestionRequest input) {
        return ResponseDataDTO.of(
                service.editQuestion(clubId, key(user), questionId, input), "요청을 처리했습니다.");
    }

    @PostMapping("/more/questions/{questionId}/answers")
    public ResponseDataDTO<QaDtos.Detail> addAnswer(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            UserContext user,
            @Valid @RequestBody QaDtos.AnswerRequest input) {
        return ResponseDataDTO.of(
                service.addAnswer(clubId, key(user), questionId, input), "요청을 처리했습니다.");
    }

    @PutMapping("/more/questions/{questionId}/answers/{answerId}")
    public ResponseDataDTO<QaDtos.Detail> editAnswer(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            @PathVariable Long answerId,
            UserContext user,
            @Valid @RequestBody QaDtos.AnswerRequest input) {
        return ResponseDataDTO.of(
                service.editAnswer(clubId, key(user), questionId, answerId, input), "요청을 처리했습니다.");
    }

    @PostMapping("/more/questions/{questionId}/answers/{answerId}/delete")
    public ResponseDataDTO<QaDtos.Detail> deleteAnswer(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            @PathVariable Long answerId,
            UserContext user,
            @Valid @RequestBody QaDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.deleteAnswer(clubId, key(user), questionId, answerId, input),
                "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/questions/{questionId}/moderation")
    public ResponseDataDTO<QaDtos.Detail> moderateQuestion(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            UserContext user,
            @Valid @RequestBody QaDtos.ModerationRequest input) {
        return ResponseDataDTO.of(
                service.moderateQuestion(clubId, key(user), questionId, input), "요청을 처리했습니다.");
    }

    @PostMapping("/admin/more/questions/{questionId}/answers/{answerId}/moderation")
    public ResponseDataDTO<QaDtos.Detail> moderateAnswer(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            @PathVariable Long answerId,
            UserContext user,
            @Valid @RequestBody QaDtos.ModerationRequest input) {
        return ResponseDataDTO.of(
                service.moderateAnswer(clubId, key(user), questionId, answerId, input),
                "요청을 처리했습니다.");
    }

    @PostMapping("/more/questions/{questionId}/accept")
    public ResponseDataDTO<QaDtos.Detail> accept(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            UserContext user,
            @Valid @RequestBody QaDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.action(clubId, key(user), questionId, "accept", input), "요청을 처리했습니다.");
    }

    @PostMapping("/more/questions/{questionId}/resolve")
    public ResponseDataDTO<QaDtos.Detail> resolve(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            UserContext user,
            @Valid @RequestBody QaDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.action(clubId, key(user), questionId, "resolve", input), "요청을 처리했습니다.");
    }

    @PostMapping("/more/questions/{questionId}/follow-up")
    public ResponseDataDTO<QaDtos.Detail> followup(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            UserContext user,
            @Valid @RequestBody QaDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.action(clubId, key(user), questionId, "follow-up", input), "요청을 처리했습니다.");
    }

    @PostMapping("/more/questions/{questionId}/delete")
    public ResponseDataDTO<Boolean> deleteQuestion(
            @PathVariable Long clubId,
            @PathVariable Long questionId,
            UserContext user,
            @Valid @RequestBody QaDtos.ActionRequest input) {
        service.deleteQuestion(clubId, key(user), questionId, input);

        return ResponseDataDTO.of(true, "질문을 삭제했습니다.");
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
