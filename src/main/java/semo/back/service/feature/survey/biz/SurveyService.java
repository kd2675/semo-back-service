package semo.back.service.feature.survey.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.json.JsonMapper;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.*;
import semo.back.service.feature.survey.vo.SurveyDtos;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class SurveyService {
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubRepository clubs;
    private final SurveyFormRepository forms;
    private final SurveyQuestionRepository questions;
    private final SurveyOptionRepository options;
    private final SurveyResponseRepository responses;
    private final SurveyAnswerRepository answers;
    private final SurveyAnswerChoiceRepository choices;
    private final ClubNotificationPublisher notifications;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public SurveyDtos.Page list(
            Long clubId, String userKey, boolean admin, String status, String query, int page) {
        var access = access(clubId, userKey, admin, false);

        if (!Set.of("ALL", "DRAFT", "OPEN", "CLOSED").contains(status)) {
            throw invalid("설문 상태가 올바르지 않습니다.");
        }
        if (query == null || query.length() > 100) {
            throw invalid("검색어는 100자 이내로 입력해주세요.");
        }

        String term = query.trim().toLowerCase(Locale.ROOT);

        term =
                term.isEmpty()
                        ? ""
                        : "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";

        var rows = forms.search(clubId, admin, status, term, page(page));
        var done =
                rows.isEmpty()
                        ? Set.<Long>of()
                        : responses
                                .findBySurveyIdInAndClubProfileId(
                                        rows.map(SurveyForm::getSurveyId).toList(), profile(access))
                                .stream()
                                .map(SurveyResponse::getSurveyId)
                                .collect(Collectors.toSet());

        return new SurveyDtos.Page(
                rows.map(
                                s ->
                                        new SurveyDtos.Summary(
                                                s.getSurveyId(),
                                                s.getTitle(),
                                                s.getStatusCode(),
                                                s.getPublishedAt(),
                                                done.contains(s.getSurveyId())))
                        .toList(),
                page,
                rows.hasNext(),
                admin && manage(access));
    }

    public SurveyDtos.Detail detail(Long clubId, String userKey, Long id, boolean admin) {
        var access = access(clubId, userKey, admin, false);
        var form = form(clubId, id);

        visible(form, admin);

        return detail(form, access, admin);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "설문조사", successDetail = "설문 초안을 작성했습니다.")
    public SurveyDtos.Detail create(Long clubId, String userKey, SurveyDtos.DraftRequest input) {
        var access = access(clubId, userKey, true, true);
        var draft = validate(input);
        String hash = hash(draft);

        clubs.findForUpdate(clubId).orElseThrow(() -> missing(clubId));

        var existing = forms.findByClubIdAndRequestKey(clubId, draft.requestKey());

        if (existing.isPresent()) {
            if (!existing.get().getRequestHash().equals(hash) || existing.get().isDeleted()) {
                throw conflict("같은 작성 요청 번호의 내용이 다릅니다. 새 요청으로 작성해주세요.");
            }

            return detail(existing.get(), access, true);
        }

        var form =
                forms.saveAndFlush(
                        SurveyForm.builder()
                                .clubId(clubId)
                                .requestKey(draft.requestKey())
                                .requestHash(hash)
                                .title(draft.title())
                                .description(draft.description())
                                .statusCode("DRAFT")
                                .revision(0L)
                                .createdByClubProfileId(profile(access))
                                .build());

        saveQuestions(form.getSurveyId(), draft.questions());
        source(form);

        return detail(form, access, true);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "설문조사", successDetail = "설문 초안을 수정했습니다.")
    public SurveyDtos.Detail edit(
            Long clubId, String userKey, Long id, SurveyDtos.DraftRequest input) {
        var access = access(clubId, userKey, true, true);
        var draft = validate(input);
        var form = locked(clubId, id);

        revision(form, draft.revision());
        state(form, "DRAFT");

        var ids =
                questions.findBySurveyIdOrderBySortOrder(id).stream()
                        .map(SurveyQuestion::getQuestionId)
                        .toList();

        if (!ids.isEmpty()) {
            options.deleteByQuestionIdIn(ids);
            options.flush();
        }

        questions.deleteBySurveyId(id);
        questions.flush();
        form.edit(draft.title(), draft.description());
        form.touch();
        forms.flush();
        saveQuestions(id, draft.questions());
        source(form);

        return detail(form, access, true);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "설문조사", successDetail = "설문 상태를 변경했습니다.")
    public SurveyDtos.Detail transition(
            Long clubId, String userKey, Long id, Long revision, String target) {
        var access = access(clubId, userKey, true, true);
        var form = locked(clubId, id);

        if (!Set.of("OPEN", "CLOSED").contains(target)) {
            throw invalid("설문 작업이 올바르지 않습니다.");
        }

        if (target.equals(form.getStatusCode())
                && Objects.equals(form.getRevision(), revision == null ? null : revision + 1)) {
            return detail(form, access, true);
        }

        revision(form, revision);
        state(form, target.equals("OPEN") ? "DRAFT" : "OPEN");

        form.transition(target, now());
        form.touch();
        forms.flush();
        source(form);

        if (target.equals("OPEN")) {
            for (var member : accessResolver.getActiveMemberSnapshots(clubId)) {
                notifications.notifyProfile(
                        member.profileUser().getProfileId(),
                        new NotificationCommand(
                                clubId,
                                "SURVEY_PUBLISHED",
                                "새 설문이 도착했습니다",
                                form.getTitle(),
                                "SURVEY",
                                id,
                                "/clubs/" + clubId + "/more/surveys/" + id,
                                "survey:" + id + ":published"));
            }
        }

        return detail(form, access, true);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "설문조사", successDetail = "설문 초안을 삭제했습니다.")
    public void delete(Long clubId, String userKey, Long id, Long revision) {
        access(clubId, userKey, true, true);

        var form = locked(clubId, id);

        revision(form, revision);
        state(form, "DRAFT");

        form.delete();
        form.touch();
        forms.flush();
        source(form);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public SurveyDtos.Detail submit(
            Long clubId, String userKey, Long id, SurveyDtos.SubmitRequest input) {
        var access = access(clubId, userKey, false, false);
        var form = locked(clubId, id);

        visible(form, false);

        if (input == null || input.revision() == null || input.revision() < 0) {
            throw invalid("응답 버전을 확인해주세요.");
        }
        uuid(input.requestKey());

        var questionRows = questions.findBySurveyIdOrderBySortOrder(id);
        var optionRows =
                options.findByQuestionIdInOrderBySortOrder(
                        questionRows.stream().map(SurveyQuestion::getQuestionId).toList());
        var values = validateAnswers(questionRows, optionRows, input.answers());
        String hash = hash(values);
        var current = responses.findBySurveyIdAndClubProfileId(id, profile(access)).orElse(null);

        if (current != null && current.getRequestKey().equals(input.requestKey())) {
            if (!current.getRequestHash().equals(hash)) {
                throw conflict("같은 제출 요청의 답변이 다릅니다. 다시 확인해주세요.");
            }

            return detail(form, access, false);
        }

        state(form, "OPEN");
        if (!Objects.equals(input.revision(), current == null ? 0L : current.getRevision())) {
            throw conflict("다른 화면에서 응답이 변경되었습니다. 최신 응답을 확인해주세요.");
        }

        if (current == null) {
            current =
                    SurveyResponse.builder()
                            .surveyId(id)
                            .clubProfileId(profile(access))
                            .revision(0L)
                            .build();
        }

        current.submit(access.clubProfile().getDisplayName(), input.requestKey(), hash, now());
        current = responses.saveAndFlush(current);
        choices.deleteByResponseId(current.getResponseId());
        choices.flush();
        answers.deleteByResponseId(current.getResponseId());
        answers.flush();

        for (var value : values) {
            answers.save(
                    SurveyAnswer.builder()
                            .responseId(current.getResponseId())
                            .questionId(value.questionId())
                            .textValue(value.text())
                            .ratingValue(value.rating())
                            .build());

            for (Long option : value.optionIds()) {
                choices.save(
                        SurveyAnswerChoice.builder()
                                .responseId(current.getResponseId())
                                .questionId(value.questionId())
                                .optionId(option)
                                .build());
            }
        }

        answers.flush();
        choices.flush();

        return detail(form, access, false);
    }

    public SurveyDtos.Results results(Long clubId, String userKey, Long id) {
        access(clubId, userKey, true, false);

        var form = form(clubId, id);
        var rows = questions.findBySurveyIdOrderBySortOrder(id);
        var ids = rows.stream().map(SurveyQuestion::getQuestionId).toList();
        var optionRows = options.findByQuestionIdInOrderBySortOrder(ids);
        var counts =
                answers.aggregate(ids).stream()
                        .collect(
                                Collectors.toMap(
                                        SurveyAnswerRepository.Count::getQuestionId, v -> v));
        var choiceCounts =
                choices.aggregate(ids).stream()
                        .collect(
                                Collectors.toMap(
                                        SurveyAnswerChoiceRepository.Count::getOptionId,
                                        SurveyAnswerChoiceRepository.Count::getCount));
        var ratings = answers.ratings(ids);

        return new SurveyDtos.Results(
                responses.countBySurveyId(form.getSurveyId()),
                rows.stream()
                        .map(
                                q -> {
                                    var count = counts.get(q.getQuestionId());

                                    return new SurveyDtos.QuestionResult(
                                            q.getQuestionId(),
                                            count == null ? 0 : count.getAnswered(),
                                            count == null ? null : count.getAverage(),
                                            optionRows.stream()
                                                    .filter(
                                                            o ->
                                                                    o.getQuestionId()
                                                                            .equals(
                                                                                    q
                                                                                            .getQuestionId()))
                                                    .map(
                                                            o ->
                                                                    new SurveyDtos.ChoiceCount(
                                                                            o.getOptionId(),
                                                                            o.getLabel(),
                                                                            choiceCounts
                                                                                    .getOrDefault(
                                                                                            o
                                                                                                    .getOptionId(),
                                                                                            0L)))
                                                    .toList(),
                                            !q.getTypeCode().equals("RATING")
                                                    ? List.of()
                                                    : java.util.stream.IntStream.rangeClosed(1, 5)
                                                            .mapToObj(
                                                                    n ->
                                                                            new SurveyDtos
                                                                                    .RatingCount(
                                                                                    n,
                                                                                    ratings.stream()
                                                                                            .filter(
                                                                                                    r ->
                                                                                                            r.getQuestionId()
                                                                                                                            .equals(
                                                                                                                                    q
                                                                                                                                            .getQuestionId())
                                                                                                                    && r
                                                                                                                                    .getRating()
                                                                                                                            == n)
                                                                                            .mapToLong(
                                                                                                    SurveyAnswerRepository
                                                                                                                    .Rating
                                                                                                            ::getCount)
                                                                                            .sum()))
                                                            .toList());
                                })
                        .toList());
    }

    public SurveyDtos.TextPage textAnswers(
            Long clubId, String userKey, Long id, Long questionId, int page) {
        access(clubId, userKey, true, false);
        form(clubId, id);

        var question =
                questions
                        .findById(questionId)
                        .filter(q -> q.getSurveyId().equals(id) && q.getTypeCode().equals("TEXT"))
                        .orElseThrow(() -> missing(questionId));
        var rows = answers.texts(question.getQuestionId(), page(page));

        return new SurveyDtos.TextPage(
                rows.map(
                                r ->
                                        new SurveyDtos.TextAnswer(
                                                r.getResponseId(),
                                                r.getMemberName(),
                                                r.getText(),
                                                r.getSubmittedAt()))
                        .toList(),
                page,
                rows.hasNext());
    }

    private SurveyDtos.Detail detail(SurveyForm s, ClubAccess access, boolean admin) {
        var rows = questions.findBySurveyIdOrderBySortOrder(s.getSurveyId());
        var optionRows =
                options.findByQuestionIdInOrderBySortOrder(
                        rows.stream().map(SurveyQuestion::getQuestionId).toList());
        var own =
                responses
                        .findBySurveyIdAndClubProfileId(s.getSurveyId(), profile(access))
                        .orElse(null);
        SurveyDtos.Response response = null;

        if (own != null) {
            var selected = choices.findByResponseId(own.getResponseId());

            response =
                    new SurveyDtos.Response(
                            own.getRevision(),
                            own.getSubmittedAt(),
                            answers.findByResponseId(own.getResponseId()).stream()
                                    .map(
                                            a ->
                                                    new SurveyDtos.AnswerInput(
                                                            a.getQuestionId(),
                                                            selected.stream()
                                                                    .filter(
                                                                            c ->
                                                                                    c.getQuestionId()
                                                                                            .equals(
                                                                                                    a
                                                                                                            .getQuestionId()))
                                                                    .map(
                                                                            SurveyAnswerChoice
                                                                                    ::getOptionId)
                                                                    .sorted()
                                                                    .toList(),
                                                            a.getTextValue(),
                                                            a.getRatingValue()))
                                    .toList());
        }

        return new SurveyDtos.Detail(
                s.getSurveyId(),
                s.getRevision(),
                s.getTitle(),
                s.getDescription(),
                s.getStatusCode(),
                s.getPublishedAt(),
                s.getClosedAt(),
                rows.stream()
                        .map(
                                q ->
                                        new SurveyDtos.Question(
                                                q.getQuestionId(),
                                                q.getTypeCode(),
                                                q.getPrompt(),
                                                q.isRequired(),
                                                optionRows.stream()
                                                        .filter(
                                                                o ->
                                                                        o.getQuestionId()
                                                                                .equals(
                                                                                        q
                                                                                                .getQuestionId()))
                                                        .map(
                                                                o ->
                                                                        new SurveyDtos.Option(
                                                                                o.getOptionId(),
                                                                                o.getLabel()))
                                                        .toList()))
                        .toList(),
                response,
                admin && manage(access));
    }

    private SurveyDtos.DraftRequest validate(SurveyDtos.DraftRequest d) {
        if (d == null
                || d.questions() == null
                || d.questions().isEmpty()
                || d.questions().size() > 30) {
            throw invalid("질문은 1~30개 작성해주세요.");
        }
        uuid(d.requestKey());

        var rows = new ArrayList<SurveyDtos.QuestionInput>();

        for (var q : d.questions()) {
            if (q == null
                    || q.type() == null
                    || !Set.of("SINGLE", "MULTIPLE", "TEXT", "RATING").contains(q.type())
                    || q.required() == null
                    || q.options() == null) {
                throw invalid("질문 유형과 필수 여부를 확인해주세요.");
            }

            boolean choice = Set.of("SINGLE", "MULTIPLE").contains(q.type());

            if (choice
                    ? q.options().size() < 2 || q.options().size() > 10
                    : !q.options().isEmpty()) {
                throw invalid("선택형 질문은 보기를 2~10개 작성하고 다른 유형에는 보기를 넣지 마세요.");
            }

            var labels = q.options().stream().map(s -> required(s, 200, "보기")).toList();

            if (labels.stream().map(s -> s.toLowerCase(Locale.ROOT)).distinct().count()
                    != labels.size()) {
                throw invalid("보기는 중복되지 않게 작성해주세요.");
            }

            rows.add(
                    new SurveyDtos.QuestionInput(
                            q.type(), required(q.prompt(), 500, "질문"), q.required(), labels));
        }

        return new SurveyDtos.DraftRequest(
                required(d.title(), 200, "제목"),
                text(d.description(), 3000),
                rows,
                d.revision(),
                d.requestKey());
    }

    private List<SurveyDtos.AnswerInput> validateAnswers(
            List<SurveyQuestion> rows,
            List<SurveyOption> optionRows,
            List<SurveyDtos.AnswerInput> inputs) {
        if (inputs == null || inputs.size() > 30) {
            throw invalid("응답 내용을 확인해주세요.");
        }

        var byId = rows.stream().collect(Collectors.toMap(SurveyQuestion::getQuestionId, q -> q));
        var seen = new HashSet<Long>();
        var result = new ArrayList<SurveyDtos.AnswerInput>();

        for (var a : inputs) {
            if (a == null
                    || a.questionId() == null
                    || !seen.add(a.questionId())
                    || !byId.containsKey(a.questionId())
                    || a.optionIds() == null
                    || a.optionIds().size() > 10) {
                throw invalid("질문 응답이 중복되거나 해당 설문의 질문이 아닙니다.");
            }

            var q = byId.get(a.questionId());
            String value = text(a.text(), 2000);
            boolean choice = Set.of("SINGLE", "MULTIPLE").contains(q.getTypeCode());

            if ((!q.getTypeCode().equals("TEXT") && !value.isEmpty())
                    || (!q.getTypeCode().equals("RATING") && a.rating() != null)
                    || (!choice && !a.optionIds().isEmpty())) {
                throw invalid("질문 유형에 맞는 답변을 입력해주세요.");
            }
            if (a.optionIds().stream().anyMatch(Objects::isNull)
                    || new HashSet<>(a.optionIds()).size() != a.optionIds().size()) {
                throw invalid("선택한 보기가 중복되거나 올바르지 않습니다.");
            }

            var allowed =
                    optionRows.stream()
                            .filter(o -> o.getQuestionId().equals(a.questionId()))
                            .map(SurveyOption::getOptionId)
                            .collect(Collectors.toSet());

            if (!allowed.containsAll(a.optionIds())
                    || q.getTypeCode().equals("SINGLE") && a.optionIds().size() > 1) {
                throw invalid("해당 질문의 보기만 선택해주세요.");
            }
            if (a.rating() != null && (a.rating() < 1 || a.rating() > 5)) {
                throw invalid("만족도는 1~5점입니다.");
            }

            boolean filled =
                    choice
                            ? !a.optionIds().isEmpty()
                            : q.getTypeCode().equals("TEXT")
                                    ? !value.isEmpty()
                                    : a.rating() != null;

            if (filled) {
                result.add(
                        new SurveyDtos.AnswerInput(
                                a.questionId(),
                                a.optionIds().stream().sorted().toList(),
                                value.isEmpty() ? null : value,
                                a.rating()));
            }
        }

        for (var q : rows) {
            if (q.isRequired()
                    && result.stream().noneMatch(a -> a.questionId().equals(q.getQuestionId()))) {
                throw invalid("필수 질문에 모두 응답해주세요: " + q.getPrompt());
            }
        }

        result.sort(Comparator.comparing(SurveyDtos.AnswerInput::questionId));

        return result;
    }

    private void saveQuestions(Long id, List<SurveyDtos.QuestionInput> rows) {
        for (int i = 0; i < rows.size(); i++) {
            var q = rows.get(i);
            var saved =
                    questions.saveAndFlush(
                            SurveyQuestion.builder()
                                    .surveyId(id)
                                    .typeCode(q.type())
                                    .prompt(q.prompt())
                                    .required(q.required())
                                    .sortOrder(i)
                                    .build());

            for (int j = 0; j < q.options().size(); j++) {
                options.save(
                        SurveyOption.builder()
                                .questionId(saved.getQuestionId())
                                .label(q.options().get(j))
                                .sortOrder(j)
                                .build());
            }
        }

        options.flush();
    }

    private ClubAccess access(Long clubId, String userKey, boolean admin, boolean write) {
        var a = accessResolver.requireActiveMember(clubId, userKey);

        if (!features.isFeatureEnabled(clubId, "SURVEY")) {
            throw new SemoException.ForbiddenException("설문조사 기능이 활성화되지 않았습니다.");
        }
        if (admin && !manage(a) && !permissions.hasPermission(a, ClubCapability.SURVEY_VIEW)
                || write && !manage(a)) {
            throw new SemoException.ForbiddenException("설문 운영 권한이 없습니다.");
        }

        return a;
    }

    private boolean manage(ClubAccess a) {
        return permissions.hasPermission(a, ClubCapability.SURVEY_MANAGE);
    }

    private Long profile(ClubAccess a) {
        return a.clubProfile().getClubProfileId();
    }

    private SurveyForm form(Long clubId, Long id) {
        return forms.findBySurveyIdAndClubIdAndDeletedFalse(id, clubId)
                .orElseThrow(() -> missing(id));
    }

    private SurveyForm locked(Long clubId, Long id) {
        return forms.lock(clubId, id).orElseThrow(() -> missing(id));
    }

    private void visible(SurveyForm f, boolean admin) {
        if (!admin && f.getStatusCode().equals("DRAFT")) {
            throw missing(f.getSurveyId());
        }
    }

    private void revision(SurveyForm f, Long rev) {
        if (!Objects.equals(f.getRevision(), rev)) {
            throw conflict("설문이 변경되었습니다. 최신 내용을 확인한 뒤 다시 시도해주세요.");
        }
    }

    private void state(SurveyForm f, String expected) {
        if (!f.getStatusCode().equals(expected)) {
            throw conflict("현재 설문 상태에서는 이 작업을 할 수 없습니다.");
        }
    }

    private PageRequest page(int n) {
        if (n < 0 || n > 10000) {
            throw invalid("페이지 번호가 올바르지 않습니다.");
        }

        return PageRequest.of(n, 20);
    }

    private String required(String s, int max, String field) {
        String value = text(s, max);

        if (value.isEmpty()) {
            throw invalid(field + "을 입력해주세요.");
        }

        return value;
    }

    private String text(String s, int max) {
        if (s != null && s.length() > max) {
            throw invalid("입력은 " + max + "자 이내여야 합니다.");
        }

        return s == null ? "" : s.trim();
    }

    private void uuid(String s) {
        try {
            if (s == null || !UUID.fromString(s).toString().equals(s)) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException e) {
            throw invalid("요청 번호가 올바르지 않습니다.");
        }
    }

    private String hash(Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            JSON.writeValueAsString(value)
                                                    .getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    private void source(SurveyForm f) {
        ClubActivityContextHolder.setSource("SURVEY", f.getSurveyId(), null);
    }

    private SemoException.ValidationException invalid(String s) {
        return new SemoException.ValidationException(s);
    }

    private SemoException.ConflictException conflict(String s) {
        return new SemoException.ConflictException(s);
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("설문", "surveyId", id);
    }
}
