package semo.back.service.feature.qa.biz;

import java.time.LocalDateTime;
import java.util.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.qa.vo.QaDtos;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class QaServiceTest {
    @Autowired QaService service;
    @Autowired QaQuestionRepository questions;
    @Autowired ClubRepository clubs;
    @Autowired ProfileUserRepository users;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubFeatureRepository activations;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ClubAccessResolver access;
    @Autowired ClubPositionRepository positions;
    @Autowired ClubMemberPositionRepository assignments;
    @Autowired ClubPositionPermissionRepository grants;
    Long clubId;
    String owner, alice, bob;

    @BeforeEach
    void setup() {
        seedFeatureCatalogs(catalog);

        String suffix = UUID.randomUUID().toString();

        owner = "owner-" + suffix;
        alice = "alice-" + suffix;
        bob = "bob-" + suffix;
        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("Q&A 테스트")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .active(true)
                                        .build())
                        .getClubId();
        member(owner, "OWNER");
        member(alice, "MEMBER");
        member(bob, "MEMBER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("MEMBER_QA")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
    }

    private QaDtos.Detail create() {
        return service.create(
                clubId, alice, new QaDtos.QuestionRequest("체육관 이용 질문", "어떻게 예약하나요?", null, key()));
    }

    private QaDtos.AnswerRequest answer(String text) {
        return new QaDtos.AnswerRequest(text, null, key());
    }

    private QaDtos.Detail answered() {
        var d = create();

        return service.addAnswer(clubId, bob, d.questionId(), answer("전화로 예약하세요"));
    }

    private QaDtos.ActionRequest action(QaDtos.Detail d, String note) {
        return new QaDtos.ActionRequest(d.revision(), null, null, note, key());
    }

    private QaDtos.ActionRequest accept(QaDtos.Detail d) {
        var a = d.answers().getFirst();

        return new QaDtos.ActionRequest(d.revision(), a.answerId(), a.revision(), null, key());
    }

    private QaDtos.ModerationRequest moderate(Long revision, boolean hidden) {
        return new QaDtos.ModerationRequest(revision, hidden, "비공개 운영 사유", key());
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    @Test
    void independent_onlyQaActive_supportsLifecycle() {
        var d = answered();
        var accepted = service.action(clubId, alice, d.questionId(), "accept", accept(d));
        var reopened =
                service.action(
                        clubId, alice, d.questionId(), "follow-up", action(accepted, "주말도 가능한가요?"));

        assertThat(reopened.history())
                .extracting(QaDtos.Event::type)
                .contains("ACCEPTED", "REOPENED", "ANSWERED", "CREATED");
    }

    @Test
    void accept_pinsAnswerAndResolves() {
        var d = answered();

        assertThat(
                        service.action(clubId, alice, d.questionId(), "accept", accept(d))
                                .acceptedAnswer()
                                .body())
                .isEqualTo("전화로 예약하세요");
    }

    @Test
    void owner_adminCannotAcceptOtherMembersQuestion() {
        var d = answered();

        assertThatThrownBy(() -> service.action(clubId, owner, d.questionId(), "accept", accept(d)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void unrelatedMember_cannotEditQuestion() {
        var d = create();

        assertThatThrownBy(
                        () ->
                                service.editQuestion(
                                        clubId,
                                        bob,
                                        d.questionId(),
                                        new QaDtos.QuestionRequest(
                                                "탈취", "본문", d.revision(), key())))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void ownQuestion_beforeDiscussion_canEdit() {
        var d = create();

        assertThat(
                        service.editQuestion(
                                        clubId,
                                        alice,
                                        d.questionId(),
                                        new QaDtos.QuestionRequest(
                                                "수정 제목", "수정 본문", d.revision(), key()))
                                .title())
                .isEqualTo("수정 제목");
    }

    @Test
    void question_afterAnswer_cannotRewrite() {
        var d = answered();

        assertThatThrownBy(
                        () ->
                                service.editQuestion(
                                        clubId,
                                        alice,
                                        d.questionId(),
                                        new QaDtos.QuestionRequest(
                                                "수정", "수정", d.revision(), key())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void question_afterAnswer_cannotDelete() {
        var d = answered();

        assertThatThrownBy(
                        () ->
                                service.deleteQuestion(
                                        clubId, alice, d.questionId(), action(d, null)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void question_deleteRetry_idempotent() {
        var d = create();
        var req = action(d, null);

        service.deleteQuestion(clubId, alice, d.questionId(), req);
        service.deleteQuestion(clubId, alice, d.questionId(), req);

        assertThat(questions.findById(d.questionId()).orElseThrow().isDeleted()).isTrue();
    }

    @Test
    void question_createRetry_idempotent() {
        var req = new QaDtos.QuestionRequest("제목", "내용", null, key());
        var d = service.create(clubId, alice, req);

        assertThat(service.create(clubId, alice, req).questionId()).isEqualTo(d.questionId());
    }

    @Test
    void answer_retry_idempotent() {
        var d = create();
        var req = answer("답변");

        service.addAnswer(clubId, bob, d.questionId(), req);

        assertThat(service.addAnswer(clubId, bob, d.questionId(), req).answers()).hasSize(1);
    }

    @Test
    void answer_sameKeyDifferentPayload_conflict() {
        var d = create();
        var req = answer("답변");

        service.addAnswer(clubId, bob, d.questionId(), req);

        assertThatThrownBy(
                        () ->
                                service.addAnswer(
                                        clubId,
                                        bob,
                                        d.questionId(),
                                        new QaDtos.AnswerRequest("다른 답변", null, req.requestKey())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void answer_deleteRetry_idempotent() {
        var d = answered();
        var a = d.answers().getFirst();
        var req = new QaDtos.ActionRequest(a.revision(), null, null, null, key());

        service.deleteAnswer(clubId, bob, d.questionId(), a.answerId(), req);

        assertThat(service.deleteAnswer(clubId, bob, d.questionId(), a.answerId(), req).answers())
                .isEmpty();
    }

    @Test
    void answer_otherMemberCannotEdit() {
        var d = answered();
        var a = d.answers().getFirst();

        assertThatThrownBy(
                        () ->
                                service.editAnswer(
                                        clubId,
                                        alice,
                                        d.questionId(),
                                        a.answerId(),
                                        new QaDtos.AnswerRequest("변경", a.revision(), key())))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void answer_ownCanEdit() {
        var d = answered();
        var a = d.answers().getFirst();

        assertThat(
                        service.editAnswer(
                                        clubId,
                                        bob,
                                        d.questionId(),
                                        a.answerId(),
                                        new QaDtos.AnswerRequest("전화 대신 온라인", a.revision(), key()))
                                .answers()
                                .getFirst()
                                .body())
                .isEqualTo("전화 대신 온라인");
    }

    @Test
    void accept_staleAnswer_conflict() {
        var d = answered();
        var a = d.answers().getFirst();

        service.editAnswer(
                clubId,
                bob,
                d.questionId(),
                a.answerId(),
                new QaDtos.AnswerRequest("수정", a.revision(), key()));

        var fresh = service.detail(clubId, alice, d.questionId(), false, 0, 0);

        assertThatThrownBy(
                        () ->
                                service.action(
                                        clubId,
                                        alice,
                                        d.questionId(),
                                        "accept",
                                        new QaDtos.ActionRequest(
                                                fresh.revision(),
                                                a.answerId(),
                                                a.revision(),
                                                null,
                                                key())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void accept_staleQuestion_conflict() {
        var d = answered();

        service.addAnswer(clubId, bob, d.questionId(), answer("추가 답변"));

        assertThatThrownBy(() -> service.action(clubId, alice, d.questionId(), "accept", accept(d)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void accept_foreignQuestionAnswer_notFound() {
        var d = answered();
        var other = answered();
        var a = other.answers().getFirst();

        assertThatThrownBy(
                        () ->
                                service.action(
                                        clubId,
                                        alice,
                                        d.questionId(),
                                        "accept",
                                        new QaDtos.ActionRequest(
                                                d.revision(),
                                                a.answerId(),
                                                a.revision(),
                                                null,
                                                key())))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void resolved_blocksNewAnswer() {
        var d = answered();

        service.action(clubId, alice, d.questionId(), "accept", accept(d));

        assertThatThrownBy(() -> service.addAnswer(clubId, bob, d.questionId(), answer("추가")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void reopened_keepsAcceptedAnswerImmutable() {
        var d = answered();
        var accepted = service.action(clubId, alice, d.questionId(), "accept", accept(d));
        var reopened =
                service.action(
                        clubId, alice, d.questionId(), "follow-up", action(accepted, "새 질문"));

        assertThat(reopened.answers().getFirst().canEdit()).isFalse();
    }

    @Test
    void reopened_acceptancePointerCleared() {
        var d = answered();
        var accepted = service.action(clubId, alice, d.questionId(), "accept", accept(d));

        assertThat(
                        service.action(
                                        clubId,
                                        alice,
                                        d.questionId(),
                                        "follow-up",
                                        action(accepted, "새 질문"))
                                .acceptedAnswer())
                .isNull();
    }

    @Test
    void resolve_requiresExplanation() {
        var d = create();

        assertThatThrownBy(
                        () ->
                                service.action(
                                        clubId, alice, d.questionId(), "resolve", action(d, " ")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void resolve_withoutAnswers_supported() {
        var d = create();

        assertThat(
                        service.action(
                                        clubId,
                                        alice,
                                        d.questionId(),
                                        "resolve",
                                        action(d, "직접 전화해 해결했습니다."))
                                .status())
                .isEqualTo("RESOLVED");
    }

    @Test
    void followUp_freezesOriginalEvenWithoutAnswers() {
        var d = create();

        assertThat(
                        service.action(
                                        clubId,
                                        alice,
                                        d.questionId(),
                                        "follow-up",
                                        action(d, "추가 정보"))
                                .canEdit())
                .isFalse();
    }

    @Test
    void hiddenQuestion_evenAuthorCannotRead() {
        var d = create();

        service.moderateQuestion(clubId, owner, d.questionId(), moderate(d.revision(), true));

        assertThatThrownBy(() -> service.detail(clubId, alice, d.questionId(), false, 0, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void hiddenQuestion_notInMemberSearch() {
        var d = create();

        service.moderateQuestion(clubId, owner, d.questionId(), moderate(d.revision(), true));

        assertThat(service.list(clubId, alice, false, "ALL", false, "", 0).items()).isEmpty();
    }

    @Test
    void hiddenQuestion_availableToAdmin() {
        var d = create();

        service.moderateQuestion(clubId, owner, d.questionId(), moderate(d.revision(), true));

        assertThat(service.detail(clubId, owner, d.questionId(), true, 0, 0).hidden()).isTrue();
    }

    @Test
    void hiddenAcceptedAnswer_reopensQuestion() {
        var d = answered();
        var accepted = service.action(clubId, alice, d.questionId(), "accept", accept(d));
        var a = accepted.acceptedAnswer();

        assertThat(
                        service.moderateAnswer(
                                        clubId,
                                        owner,
                                        d.questionId(),
                                        a.answerId(),
                                        moderate(a.revision(), true))
                                .status())
                .isEqualTo("OPEN");
    }

    @Test
    void hiddenAnswer_notExposedToMembers() {
        var d = answered();
        var a = d.answers().getFirst();

        service.moderateAnswer(
                clubId, owner, d.questionId(), a.answerId(), moderate(a.revision(), true));

        assertThat(service.detail(clubId, alice, d.questionId(), false, 0, 0).answers()).isEmpty();
    }

    @Test
    void restoredAnswer_doesNotAutomaticallyAccept() {
        var d = answered();
        var accepted = service.action(clubId, alice, d.questionId(), "accept", accept(d));
        var a = accepted.acceptedAnswer();
        var hidden =
                service.moderateAnswer(
                        clubId, owner, d.questionId(), a.answerId(), moderate(a.revision(), true));

        assertThat(
                        service.moderateAnswer(
                                        clubId,
                                        owner,
                                        d.questionId(),
                                        a.answerId(),
                                        moderate(hidden.answers().getFirst().revision(), false))
                                .acceptedAnswer())
                .isNull();
    }

    @Test
    void moderationReason_memberHistoryRedacts() {
        var d = answered();
        var a = d.answers().getFirst();

        service.moderateAnswer(
                clubId, owner, d.questionId(), a.answerId(), moderate(a.revision(), true));

        assertThat(service.detail(clubId, alice, d.questionId(), false, 0, 0).history())
                .extracting(QaDtos.Event::note)
                .doesNotContain("비공개 운영 사유");
    }

    @Test
    void member_cannotModerate() {
        var d = create();

        assertThatThrownBy(
                        () ->
                                service.moderateQuestion(
                                        clubId, bob, d.questionId(), moderate(d.revision(), true)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void viewer_cannotModerate() {
        var d = create();

        grant(bob, "QA_VIEW");

        assertThat(service.detail(clubId, bob, d.questionId(), true, 0, 0).canModerate()).isFalse();
    }

    @Test
    void disabledFeature_blocksExistingQuestion() {
        var d = create();

        activations.delete(
                activations.findByClubIdAndFeatureKey(clubId, "MEMBER_QA").orElseThrow());
        activations.flush();

        assertThatThrownBy(() -> service.detail(clubId, alice, d.questionId(), false, 0, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void nonMember_cannotList() {
        assertThatThrownBy(() -> service.list(clubId, "unknown", false, "OPEN", false, "", 0))
                .isInstanceOf(SemoException.class);
    }

    @Test
    void list_searchEscapesWildcards() {
        create();

        assertThat(service.list(clubId, alice, false, "ALL", false, "%", 0).items()).isEmpty();
    }

    @Test
    void list_mine_filtersByAuthor() {
        create();

        assertThat(service.list(clubId, bob, false, "ALL", true, "", 0).items()).isEmpty();
    }

    @Test
    void list_answerCounts_excludeHidden() {
        var d = answered();
        var a = d.answers().getFirst();

        service.moderateAnswer(
                clubId, owner, d.questionId(), a.answerId(), moderate(a.revision(), true));

        assertThat(
                        service.list(clubId, alice, false, "ALL", false, "", 0)
                                .items()
                                .getFirst()
                                .answerCount())
                .isZero();
    }

    @Test
    void list_openOnly_excludesResolved() {
        var d = create();

        service.action(clubId, alice, d.questionId(), "resolve", action(d, "해결"));

        assertThat(service.list(clubId, alice, false, "OPEN", false, "", 0).items()).isEmpty();
    }

    @Test
    void answers_beyondTwenty_paginate() {
        var d = create();

        for (int i = 0; i < 21; i++) {
            service.addAnswer(clubId, bob, d.questionId(), answer("답변" + i));
        }

        assertThat(service.detail(clubId, alice, d.questionId(), false, 1, 0).answers()).hasSize(1);
    }

    @Test
    void history_beyondTwenty_paginate() {
        var d = create();

        for (int i = 0; i < 21; i++) {
            service.addAnswer(clubId, bob, d.questionId(), answer("답변" + i));
        }

        assertThat(service.detail(clubId, alice, d.questionId(), false, 0, 1).history()).hasSize(2);
    }

    @Test
    void questions_beyondTwenty_paginate() {
        for (int i = 0; i < 21; i++) {
            create();
        }

        assertThat(service.list(clubId, alice, false, "OPEN", false, "", 1).items()).hasSize(1);
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentAccept_oneRevisionWins() throws Exception {
        var d = answered();
        var start = new java.util.concurrent.CountDownLatch(1);

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<String> work =
                    () -> {
                        start.await();

                        try {
                            service.action(clubId, alice, d.questionId(), "accept", accept(d));

                            return "OK";
                        } catch (SemoException.ConflictException e) {
                            return "CONFLICT";
                        }
                    };
            var first = pool.submit(work);
            var second = pool.submit(work);

            start.countDown();

            assertThat(
                            List.of(
                                    first.get(20, java.util.concurrent.TimeUnit.SECONDS),
                                    second.get(20, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", "CONFLICT");
        }
    }

    private void member(String key, String role) {
        var u =
                users.findByUserKey(key)
                        .orElseGet(
                                () ->
                                        users.saveAndFlush(
                                                ProfileUser.builder()
                                                        .userKey(key)
                                                        .displayName(key)
                                                        .build()));
        var m =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(u.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        profiles.saveAndFlush(
                ClubProfile.builder().clubMemberId(m.getClubMemberId()).displayName(key).build());
    }

    private void grant(String key, String capability) {
        var m = access.requireActiveMember(clubId, key).membership();
        var p =
                positions.saveAndFlush(
                        ClubPosition.builder()
                                .clubId(clubId)
                                .positionCode(UUID.randomUUID().toString())
                                .displayName("Q&A 담당")
                                .active(true)
                                .build());

        grants.saveAndFlush(
                ClubPositionPermission.builder()
                        .clubPositionId(p.getClubPositionId())
                        .permissionKey(capability)
                        .build());
        assignments.saveAndFlush(
                ClubMemberPosition.builder()
                        .clubMemberId(m.getClubMemberId())
                        .clubPositionId(p.getClubPositionId())
                        .build());
    }
}
