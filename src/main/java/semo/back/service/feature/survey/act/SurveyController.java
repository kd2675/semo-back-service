package semo.back.service.feature.survey.act;

import auth.common.core.context.RequirePrincipalRole;
import auth.common.core.context.UserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.survey.biz.SurveyService;
import semo.back.service.feature.survey.vo.SurveyDtos;

import web.common.core.response.base.dto.ResponseDataDTO;

@RequirePrincipalRole
@RestController
@RequestMapping("/api/semo/v1/clubs/{clubId}")
@RequiredArgsConstructor
public class SurveyController {
    private final SurveyService service;

    @ModelAttribute
    public void privateResponse(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @GetMapping("/more/surveys")
    public ResponseDataDTO<SurveyDtos.Page> userList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), false, status, query, page), "설문을 조회했습니다.");
    }

    @GetMapping("/more/surveys/{surveyId}")
    public ResponseDataDTO<SurveyDtos.Detail> userDetail(
            @PathVariable Long clubId, @PathVariable Long surveyId, UserContext user) {
        return ResponseDataDTO.of(
                service.detail(clubId, key(user), surveyId, false), "설문을 조회했습니다.");
    }

    @GetMapping("/admin/more/surveys")
    public ResponseDataDTO<SurveyDtos.Page> adminList(
            @PathVariable Long clubId,
            UserContext user,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.list(clubId, key(user), true, status, query, page), "설문을 조회했습니다.");
    }

    @GetMapping("/admin/more/surveys/{surveyId}")
    public ResponseDataDTO<SurveyDtos.Detail> adminDetail(
            @PathVariable Long clubId, @PathVariable Long surveyId, UserContext user) {
        return ResponseDataDTO.of(service.detail(clubId, key(user), surveyId, true), "설문을 조회했습니다.");
    }

    @PostMapping("/admin/more/surveys")
    public ResponseDataDTO<SurveyDtos.Detail> create(
            @PathVariable Long clubId,
            UserContext user,
            @Valid @RequestBody SurveyDtos.DraftRequest input) {
        return ResponseDataDTO.of(service.create(clubId, key(user), input), "설문 초안을 저장했습니다.");
    }

    @PutMapping("/admin/more/surveys/{surveyId}")
    public ResponseDataDTO<SurveyDtos.Detail> edit(
            @PathVariable Long clubId,
            @PathVariable Long surveyId,
            UserContext user,
            @Valid @RequestBody SurveyDtos.DraftRequest input) {
        return ResponseDataDTO.of(
                service.edit(clubId, key(user), surveyId, input), "설문 초안을 저장했습니다.");
    }

    @PostMapping("/admin/more/surveys/{surveyId}/publish")
    public ResponseDataDTO<SurveyDtos.Detail> publish(
            @PathVariable Long clubId,
            @PathVariable Long surveyId,
            UserContext user,
            @Valid @RequestBody SurveyDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.transition(clubId, key(user), surveyId, input.revision(), "OPEN"),
                "설문을 배포했습니다.");
    }

    @PostMapping("/admin/more/surveys/{surveyId}/close")
    public ResponseDataDTO<SurveyDtos.Detail> close(
            @PathVariable Long clubId,
            @PathVariable Long surveyId,
            UserContext user,
            @Valid @RequestBody SurveyDtos.ActionRequest input) {
        return ResponseDataDTO.of(
                service.transition(clubId, key(user), surveyId, input.revision(), "CLOSED"),
                "설문을 마감했습니다.");
    }

    @DeleteMapping("/admin/more/surveys/{surveyId}")
    public ResponseDataDTO<Boolean> delete(
            @PathVariable Long clubId,
            @PathVariable Long surveyId,
            UserContext user,
            @RequestParam Long revision) {
        service.delete(clubId, key(user), surveyId, revision);

        return ResponseDataDTO.of(true, "초안을 삭제했습니다.");
    }

    @PutMapping("/more/surveys/{surveyId}/response")
    public ResponseDataDTO<SurveyDtos.Detail> submit(
            @PathVariable Long clubId,
            @PathVariable Long surveyId,
            UserContext user,
            @Valid @RequestBody SurveyDtos.SubmitRequest input) {
        return ResponseDataDTO.of(
                service.submit(clubId, key(user), surveyId, input), "응답을 저장했습니다.");
    }

    @GetMapping("/admin/more/surveys/{surveyId}/results")
    public ResponseDataDTO<SurveyDtos.Results> results(
            @PathVariable Long clubId, @PathVariable Long surveyId, UserContext user) {
        return ResponseDataDTO.of(service.results(clubId, key(user), surveyId), "결과를 조회했습니다.");
    }

    @GetMapping("/admin/more/surveys/{surveyId}/questions/{questionId}/answers")
    public ResponseDataDTO<SurveyDtos.TextPage> texts(
            @PathVariable Long clubId,
            @PathVariable Long surveyId,
            @PathVariable Long questionId,
            UserContext user,
            @RequestParam(defaultValue = "0") int page) {
        return ResponseDataDTO.of(
                service.textAnswers(clubId, key(user), surveyId, questionId, page),
                "서술 응답을 조회했습니다.");
    }

    private String key(UserContext user) {
        if (user == null || user.getUserKey() == null || user.getUserKey().isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        return user.getUserKey();
    }
}
