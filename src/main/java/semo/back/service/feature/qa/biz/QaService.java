package semo.back.service.feature.qa.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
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
import semo.back.service.feature.qa.vo.QaDtos;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class QaService {
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubRepository clubs;
    private final QaQuestionRepository questions;
    private final QaAnswerRepository answers;
    private final QaEventRepository events;
    private final ClubProfileRepository profiles;
    private final ClubMemberRepository members;
    private final ClubNotificationPublisher notifications;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public QaDtos.Page list(
            Long clubId,
            String userKey,
            boolean admin,
            String status,
            boolean mine,
            String query,
            int page) {
        var access = access(clubId, userKey, admin, false);

        if (status == null
                || !(admin
                                ? Set.of("ALL", "OPEN", "RESOLVED", "HIDDEN")
                                : Set.of("ALL", "OPEN", "RESOLVED"))
                        .contains(status)) {
            throw invalid("질문 상태를 확인해주세요.");
        }
        if (query == null || query.length() > 100) {
            throw invalid("검색어는 100자 이내로 입력해주세요.");
        }

        String term = query.trim().toLowerCase(Locale.ROOT);

        term =
                term.isEmpty()
                        ? ""
                        : "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";

        var rows = questions.search(clubId, profile(access), admin, mine, status, term, page(page));
        var counts =
                rows.isEmpty()
                        ? Map.<Long, Long>of()
                        : answers
                                .counts(rows.map(QaQuestion::getQuestionId).toList(), admin)
                                .stream()
                                .collect(
                                        Collectors.toMap(
                                                QaAnswerRepository.Count::getQuestionId,
                                                QaAnswerRepository.Count::getTotal));

        return new QaDtos.Page(
                rows.map(
                                q ->
                                        new QaDtos.Summary(
                                                q.getQuestionId(),
                                                q.getTitle(),
                                                q.getAuthorName(),
                                                q.getStatusCode(),
                                                q.isHidden(),
                                                own(access, q.getAuthorProfileId()),
                                                counts.getOrDefault(q.getQuestionId(), 0L),
                                                q.getCreatedAt()))
                        .toList(),
                page,
                rows.hasNext(),
                admin && manage(access));
    }

    public QaDtos.Detail detail(
            Long clubId, String userKey, Long id, boolean admin, int answerPage, int historyPage) {
        var access = access(clubId, userKey, admin, false);
        var q = question(clubId, id);

        visible(q, admin);

        return detail(q, access, admin, answerPage, historyPage);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public QaDtos.Detail create(Long clubId, String userKey, QaDtos.QuestionRequest input) {
        var access = access(clubId, userKey, false, false);
        var request = questionInput(input);

        clubs.findForUpdate(clubId).orElseThrow(() -> missing(clubId));

        var existing =
                questions.findByClubIdAndAuthorProfileIdAndRequestKey(
                        clubId, profile(access), request.requestKey());
        String digest = hash(request);

        if (existing.isPresent()) {
            var q = existing.get();

            visible(q, false);

            if (q.isDeleted() || !q.getRequestHash().equals(digest)) {
                throw conflict("같은 작성 요청 번호의 내용이 다릅니다.");
            }

            return detail(q, access, false, 0, 0);
        }

        var q =
                questions.saveAndFlush(
                        QaQuestion.builder()
                                .clubId(clubId)
                                .authorProfileId(profile(access))
                                .authorName(name(access))
                                .title(request.title())
                                .body(request.body())
                                .statusCode("OPEN")
                                .moderationReason("")
                                .revision(0L)
                                .requestKey(request.requestKey())
                                .requestHash(digest)
                                .build());

        event(
                q,
                access,
                "CREATED",
                null,
                "",
                request.requestKey(),
                hash(List.of("CREATE", request)));

        return detail(q, access, false, 0, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public QaDtos.Detail editQuestion(
            Long clubId, String userKey, Long id, QaDtos.QuestionRequest input) {
        var access = access(clubId, userKey, false, false);
        var q = locked(clubId, id);

        visible(q, false);
        owner(access, q.getAuthorProfileId());

        var request = questionInput(input);
        String digest = hash(List.of("EDIT_QUESTION", request));

        if (replayed(q, access, request.requestKey(), digest)) {
            return detail(q, access, false, 0, 0);
        }

        revision(q.getRevision(), request.revision());

        editableQuestion(q);
        q.edit(request.title(), request.body());
        q.touch();
        questions.flush();

        event(q, access, "QUESTION_EDITED", null, "", request.requestKey(), digest);

        return detail(q, access, false, 0, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public void deleteQuestion(Long clubId, String userKey, Long id, QaDtos.ActionRequest request) {
        var access = access(clubId, userKey, false, false);
        var q = questions.lockIncludingDeleted(clubId, id).orElseThrow(() -> missing(id));

        owner(access, q.getAuthorProfileId());
        checkAction(request);

        String digest = hash(List.of("DELETE_QUESTION", request));

        if (replayed(q, access, request.requestKey(), digest)) {
            return;
        }

        visible(q, false);

        revision(q.getRevision(), request.revision());

        editableQuestion(q);
        q.delete();
        q.touch();
        questions.flush();

        event(q, access, "QUESTION_DELETED", null, "", request.requestKey(), digest);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public QaDtos.Detail addAnswer(
            Long clubId, String userKey, Long id, QaDtos.AnswerRequest input) {
        var access = access(clubId, userKey, false, false);
        var q = locked(clubId, id);

        visible(q, false);

        var request = answerInput(input);
        String digest = hash(List.of("ADD_ANSWER", request));

        if (replayed(q, access, request.requestKey(), digest)) {
            return detail(q, access, false, 0, 0);
        }

        open(q);

        var answer =
                answers.saveAndFlush(
                        QaAnswer.builder()
                                .questionId(id)
                                .authorProfileId(profile(access))
                                .authorName(name(access))
                                .body(request.body())
                                .revision(0L)
                                .moderationReason("")
                                .build());

        q.startDiscussion();
        q.touch();
        questions.flush();

        event(q, access, "ANSWERED", answer.getAnswerId(), "", request.requestKey(), digest);
        notify(
                q,
                q.getAuthorProfileId(),
                profile(access),
                "ANSWERED",
                "질문에 새 답변이 등록되었습니다.",
                answer.getAnswerId(),
                request.requestKey());

        return detail(q, access, false, 0, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public QaDtos.Detail editAnswer(
            Long clubId, String userKey, Long id, Long answerId, QaDtos.AnswerRequest input) {
        var access = access(clubId, userKey, false, false);
        var q = locked(clubId, id);

        visible(q, false);

        var a = answer(id, answerId);

        visible(a, false);
        owner(access, a.getAuthorProfileId());

        var request = answerInput(input);
        String digest = hash(List.of("EDIT_ANSWER", answerId, request));

        if (replayed(q, access, request.requestKey(), digest)) {
            return detail(q, access, false, 0, 0);
        }

        open(q);
        editableAnswer(a);

        revision(a.getRevision(), request.revision());

        a.edit(request.body());
        answers.flush();
        q.touch();
        questions.flush();

        event(q, access, "ANSWER_EDITED", answerId, "", request.requestKey(), digest);

        return detail(q, access, false, 0, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public QaDtos.Detail deleteAnswer(
            Long clubId, String userKey, Long id, Long answerId, QaDtos.ActionRequest request) {
        var access = access(clubId, userKey, false, false);
        var q = locked(clubId, id);

        visible(q, false);
        checkAction(request);

        String digest = hash(List.of("DELETE_ANSWER", answerId, request));

        if (replayed(q, access, request.requestKey(), digest)) {
            return detail(q, access, false, 0, 0);
        }

        var a = answer(id, answerId);

        visible(a, false);
        owner(access, a.getAuthorProfileId());
        open(q);
        editableAnswer(a);

        revision(a.getRevision(), request.revision());

        a.delete();
        answers.flush();
        q.touch();
        questions.flush();

        event(q, access, "ANSWER_DELETED", answerId, "", request.requestKey(), digest);

        return detail(q, access, false, 0, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public QaDtos.Detail action(
            Long clubId, String userKey, Long id, String action, QaDtos.ActionRequest request) {
        var access = access(clubId, userKey, false, false);
        var q = locked(clubId, id);

        visible(q, false);
        owner(access, q.getAuthorProfileId());
        checkAction(request);

        if (!Set.of("accept", "resolve", "follow-up").contains(action)) {
            throw invalid("질문 작업을 확인해주세요.");
        }

        String digest = hash(List.of(action, request));

        if (replayed(q, access, request.requestKey(), digest)) {
            return detail(q, access, false, 0, 0);
        }

        revision(q.getRevision(), request.revision());

        String type;
        Long answerId = null;
        String note = "";

        switch (action) {
            case "accept" -> {
                open(q);

                if (request.answerId() == null) {
                    throw invalid("채택할 답변을 선택해주세요.");
                }

                var a = answer(id, request.answerId());

                visible(a, false);

                revision(a.getRevision(), request.answerRevision());

                a.accept();
                answers.flush();
                q.resolve(a.getAnswerId());
                answerId = a.getAnswerId();
                type = "ACCEPTED";

                notify(
                        q,
                        a.getAuthorProfileId(),
                        profile(access),
                        type,
                        "작성한 답변이 채택되었습니다.",
                        answerId,
                        request.requestKey());
            }
            case "resolve" -> {
                open(q);
                note = required(request.note(), 3000, "해결 내용");
                q.resolve(null);
                type = "RESOLVED";
            }
            default -> {
                note = required(request.note(), 3000, "추가 질문");
                answerId = q.getAcceptedAnswerId();
                type = q.getStatusCode().equals("RESOLVED") ? "REOPENED" : "FOLLOW_UP";

                if (answerId != null) {
                    var a = answer(id, answerId);

                    notify(
                            q,
                            a.getAuthorProfileId(),
                            profile(access),
                            type,
                            "채택했던 질문에 추가 질문이 등록되었습니다.",
                            answerId,
                            request.requestKey());
                }

                q.reopen();
            }
        }

        q.touch();
        questions.flush();

        event(q, access, type, answerId, note, request.requestKey(), digest);

        return detail(q, access, false, 0, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 Q&A", successDetail = "질문 공개 상태를 변경했습니다.")
    public QaDtos.Detail moderateQuestion(
            Long clubId, String userKey, Long id, QaDtos.ModerationRequest input) {
        var access = access(clubId, userKey, true, true);
        var q = locked(clubId, id);
        var request = moderation(input);
        String digest = hash(List.of("MODERATE_QUESTION", request));

        if (replayed(q, access, request.requestKey(), digest)) {
            return detail(q, access, true, 0, 0);
        }

        revision(q.getRevision(), request.revision());
        if (q.isHidden() == request.hidden()) {
            throw conflict("공개 상태가 이미 변경되었습니다.");
        }

        q.moderate(request.hidden(), request.reason());
        q.touch();
        questions.flush();

        event(
                q,
                access,
                request.hidden() ? "QUESTION_HIDDEN" : "QUESTION_RESTORED",
                null,
                request.reason(),
                request.requestKey(),
                digest);

        source(q);

        return detail(q, access, true, 0, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 Q&A", successDetail = "답변 공개 상태를 변경했습니다.")
    public QaDtos.Detail moderateAnswer(
            Long clubId, String userKey, Long id, Long answerId, QaDtos.ModerationRequest input) {
        var access = access(clubId, userKey, true, true);
        var q = locked(clubId, id);
        var a = answer(id, answerId);
        var request = moderation(input);
        String digest = hash(List.of("MODERATE_ANSWER", answerId, request));

        if (replayed(q, access, request.requestKey(), digest)) {
            return detail(q, access, true, 0, 0);
        }

        revision(a.getRevision(), request.revision());
        if (a.isHidden() == request.hidden()) {
            throw conflict("공개 상태가 이미 변경되었습니다.");
        }

        a.moderate(request.hidden(), request.reason());
        answers.flush();

        boolean reopened = request.hidden() && Objects.equals(q.getAcceptedAnswerId(), answerId);

        if (reopened) {
            q.reopen();
        }

        q.touch();
        questions.flush();

        event(
                q,
                access,
                reopened
                        ? "ACCEPTED_ANSWER_HIDDEN"
                        : request.hidden() ? "ANSWER_HIDDEN" : "ANSWER_RESTORED",
                answerId,
                request.reason(),
                request.requestKey(),
                digest);

        source(q);

        return detail(q, access, true, 0, 0);
    }

    private QaDtos.Detail detail(
            QaQuestion q, ClubAccess access, boolean admin, int answerPage, int historyPage) {
        var accepted =
                q.getAcceptedAnswerId() == null
                        ? null
                        : answers.findByAnswerIdAndQuestionIdAndDeletedFalse(
                                        q.getAcceptedAnswerId(), q.getQuestionId())
                                .filter(a -> admin || !a.isHidden())
                                .orElse(null);
        var rows =
                answers.list(
                        q.getQuestionId(),
                        admin,
                        accepted == null ? null : accepted.getAnswerId(),
                        page(answerPage));
        var history =
                events.findByQuestionIdOrderByEventIdDesc(q.getQuestionId(), page(historyPage));
        boolean own = own(access, q.getAuthorProfileId());
        boolean open = q.getStatusCode().equals("OPEN") && !q.isHidden();

        return new QaDtos.Detail(
                q.getQuestionId(),
                q.getRevision(),
                q.getTitle(),
                q.getBody(),
                q.getAuthorName(),
                q.getStatusCode(),
                q.isHidden(),
                admin ? q.getModerationReason() : "",
                q.getCreatedAt(),
                own,
                !admin && own && open && !q.isDiscussionStarted(),
                !admin && open,
                !admin && own && open,
                !admin && own && !q.isHidden(),
                admin && manage(access),
                accepted == null ? null : answerDto(q, accepted, access, admin),
                rows.map(a -> answerDto(q, a, access, admin)).toList(),
                answerPage,
                rows.hasNext(),
                history.map(
                                e ->
                                        new QaDtos.Event(
                                                e.getEventId(),
                                                e.getEventType(),
                                                e.getActorName(),
                                                e.getAnswerId(),
                                                admin
                                                                || Set.of(
                                                                                "RESOLVED",
                                                                                "REOPENED",
                                                                                "FOLLOW_UP")
                                                                        .contains(e.getEventType())
                                                        ? e.getNote()
                                                        : "",
                                                e.getCreatedAt()))
                        .toList(),
                historyPage,
                history.hasNext());
    }

    private QaDtos.Answer answerDto(QaQuestion q, QaAnswer a, ClubAccess access, boolean admin) {
        boolean own = own(access, a.getAuthorProfileId());
        boolean open = q.getStatusCode().equals("OPEN") && !q.isHidden() && !a.isHidden();

        return new QaDtos.Answer(
                a.getAnswerId(),
                a.getRevision(),
                a.getAuthorName(),
                a.getBody(),
                a.isAcceptedOnce(),
                a.isHidden(),
                admin ? a.getModerationReason() : "",
                a.getCreatedAt(),
                own,
                !admin && own && open && !a.isAcceptedOnce(),
                !admin && own(access, q.getAuthorProfileId()) && open);
    }

    private boolean replayed(QaQuestion q, ClubAccess access, String key, String hash) {
        uuid(key);

        var previous = events.findByQuestionIdAndRequestKey(q.getQuestionId(), key);

        if (previous.isEmpty()) {
            return false;
        }

        if (!Objects.equals(previous.get().getActorProfileId(), profile(access))
                || !previous.get().getRequestHash().equals(hash)) {
            throw conflict("동일한 요청 번호로 다른 작업을 처리할 수 없습니다.");
        }

        return true;
    }

    private void event(
            QaQuestion q,
            ClubAccess access,
            String type,
            Long answerId,
            String note,
            String key,
            String hash) {
        events.saveAndFlush(
                QaEvent.builder()
                        .questionId(q.getQuestionId())
                        .actorProfileId(profile(access))
                        .actorName(name(access))
                        .eventType(type)
                        .answerId(answerId)
                        .note(note)
                        .requestKey(key)
                        .requestHash(hash)
                        .build());
    }

    private void notify(
            QaQuestion q,
            Long recipient,
            Long sender,
            String type,
            String title,
            Long answerId,
            String requestKey) {
        if (Objects.equals(recipient, sender)) {
            return;
        }

        profiles.findById(recipient)
                .flatMap(p -> members.findById(p.getClubMemberId()))
                .filter(
                        m ->
                                m.getClubId().equals(q.getClubId())
                                        && m.getMembershipStatus().equals("ACTIVE"))
                .ifPresent(
                        m ->
                                notifications.notifyProfile(
                                        m.getProfileId(),
                                        new NotificationCommand(
                                                q.getClubId(),
                                                "QA_" + type,
                                                title,
                                                q.getTitle(),
                                                "QA",
                                                q.getQuestionId(),
                                                "/clubs/"
                                                        + q.getClubId()
                                                        + "/more/questions/"
                                                        + q.getQuestionId(),
                                                "qa:" + q.getQuestionId() + ":" + requestKey)));
    }

    private QaDtos.QuestionRequest questionInput(QaDtos.QuestionRequest r) {
        if (r == null) {
            throw invalid("질문 내용을 입력해주세요.");
        }
        uuid(r.requestKey());

        return new QaDtos.QuestionRequest(
                required(r.title(), 200, "제목"),
                required(r.body(), 5000, "질문"),
                r.revision(),
                r.requestKey());
    }

    private QaDtos.AnswerRequest answerInput(QaDtos.AnswerRequest r) {
        if (r == null) {
            throw invalid("답변 내용을 입력해주세요.");
        }
        uuid(r.requestKey());

        return new QaDtos.AnswerRequest(
                required(r.body(), 5000, "답변"), r.revision(), r.requestKey());
    }

    private QaDtos.ModerationRequest moderation(QaDtos.ModerationRequest r) {
        if (r == null || r.hidden() == null || r.revision() == null || r.revision() < 0) {
            throw invalid("공개 상태와 버전을 확인해주세요.");
        }
        uuid(r.requestKey());

        return new QaDtos.ModerationRequest(
                r.revision(), r.hidden(), required(r.reason(), 1000, "운영 사유"), r.requestKey());
    }

    private void checkAction(QaDtos.ActionRequest r) {
        if (r == null || r.revision() == null || r.revision() < 0) {
            throw invalid("질문 버전을 확인해주세요.");
        }
        uuid(r.requestKey());
    }

    private ClubAccess access(Long clubId, String userKey, boolean admin, boolean write) {
        var a = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "MEMBER_QA", "회원 Q&A");

        if (admin
                        && !permissions.hasAnyPermission(
                                a, ClubCapability.QA_VIEW, ClubCapability.QA_MANAGE)
                || write && !manage(a)) {
            throw new SemoException.ForbiddenException("Q&A 운영 권한이 없습니다.");
        }

        return a;
    }

    private boolean manage(ClubAccess a) {
        return permissions.hasPermission(a, ClubCapability.QA_MANAGE);
    }

    private Long profile(ClubAccess a) {
        return a.clubProfile().getClubProfileId();
    }

    private String name(ClubAccess a) {
        return a.clubProfile().getDisplayName();
    }

    private boolean own(ClubAccess a, Long id) {
        return Objects.equals(profile(a), id);
    }

    private void owner(ClubAccess a, Long id) {
        if (!own(a, id)) {
            throw new SemoException.ForbiddenException("작성자만 이 작업을 할 수 있습니다.");
        }
    }

    private QaQuestion question(Long clubId, Long id) {
        return questions
                .findByQuestionIdAndClubIdAndDeletedFalse(id, clubId)
                .orElseThrow(() -> missing(id));
    }

    private QaQuestion locked(Long clubId, Long id) {
        return questions.lock(clubId, id).orElseThrow(() -> missing(id));
    }

    private QaAnswer answer(Long id, Long answerId) {
        return answers.findByAnswerIdAndQuestionIdAndDeletedFalse(answerId, id)
                .orElseThrow(() -> missing(answerId));
    }

    private void visible(QaQuestion q, boolean admin) {
        if (q.isDeleted() || q.isHidden() && !admin) {
            throw missing(q.getQuestionId());
        }
    }

    private void visible(QaAnswer a, boolean admin) {
        if (a.isDeleted() || a.isHidden() && !admin) {
            throw missing(a.getAnswerId());
        }
    }

    private void open(QaQuestion q) {
        if (!q.getStatusCode().equals("OPEN")) {
            throw conflict("해결한 질문입니다. 질문자가 재질문한 뒤 답변할 수 있습니다.");
        }
    }

    private void editableQuestion(QaQuestion q) {
        open(q);

        if (q.isDiscussionStarted()) {
            throw conflict("답변 또는 해결 이력이 있는 질문은 추가 질문으로 보충해주세요.");
        }
    }

    private void editableAnswer(QaAnswer a) {
        if (a.isAcceptedOnce()) {
            throw conflict("채택된 적이 있는 답변은 새 답변으로 보충해주세요.");
        }
    }

    private void revision(Long actual, Long expected) {
        if (!Objects.equals(actual, expected)) {
            throw conflict("내용이 변경되었습니다. 최신 내용을 확인한 뒤 다시 시도해주세요.");
        }
    }

    private PageRequest page(int n) {
        if (n < 0 || n > 10000) {
            throw invalid("페이지 번호가 올바르지 않습니다.");
        }

        return PageRequest.of(n, 20);
    }

    private String required(String s, int max, String label) {
        if (s == null || s.isBlank() || s.length() > max) {
            throw invalid(label + "은 1~" + max + "자로 입력해주세요.");
        }

        return s.trim();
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

    private void source(QaQuestion q) {
        ClubActivityContextHolder.setSource("QA", q.getQuestionId(), null);
    }

    private SemoException.ValidationException invalid(String s) {
        return new SemoException.ValidationException(s);
    }

    private SemoException.ConflictException conflict(String s) {
        return new SemoException.ConflictException(s);
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("질문/답변", "id", id);
    }
}
