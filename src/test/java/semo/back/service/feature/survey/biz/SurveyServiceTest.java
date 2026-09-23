package semo.back.service.feature.survey.biz;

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
import semo.back.service.feature.survey.vo.SurveyDtos;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class SurveyServiceTest {
    @Autowired SurveyService service;
    @Autowired SurveyFormRepository forms;
    @Autowired SurveyResponseRepository responses;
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
                                        .name("설문 테스트")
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
                        .featureKey("SURVEY")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
    }

    @Test
    void draft_member_cannotRead() {
        var d = create();

        assertThatThrownBy(() -> service.detail(clubId, alice, d.surveyId(), false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void draft_memberSearch_hidesPrivateTitle() {
        create();

        assertThat(service.list(clubId, alice, false, "ALL", "설문", 0).items()).isEmpty();
    }

    @Test
    void lifecycle_onlySurveyEnabled_supportsAllTypesAndResults() {
        var d = open();

        service.submit(clubId, alice, d.surveyId(), submit(d, 0L, "의견 A"));

        var result = service.results(clubId, owner, d.surveyId());

        assertThat(result.questions())
                .extracting(SurveyDtos.QuestionResult::answered)
                .containsExactly(1L, 1L, 1L, 1L);
        assertThat(result.questions().get(3).average()).isEqualTo(5.0);
        assertThat(result.questions().get(1).choices())
                .extracting(SurveyDtos.ChoiceCount::count)
                .containsExactly(1L, 1L);
    }

    @Test
    void member_results_forbidden() {
        var d = open();

        assertThatThrownBy(() -> service.results(clubId, alice, d.surveyId()))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void response_otherMember_cannotRead() {
        var d = open();

        service.submit(clubId, alice, d.surveyId(), submit(d, 0L, "비공개"));

        assertThat(service.detail(clubId, bob, d.surveyId(), false).response()).isNull();
    }

    @Test
    void response_update_replacesRatherThanAppends() {
        var d = open();

        service.submit(clubId, alice, d.surveyId(), submit(d, 0L, "첫 응답"));
        service.submit(clubId, alice, d.surveyId(), submit(d, 1L, "새 응답"));

        assertThat(
                        service.textAnswers(
                                        clubId,
                                        owner,
                                        d.surveyId(),
                                        d.questions().get(2).questionId(),
                                        0)
                                .items())
                .extracting(SurveyDtos.TextAnswer::text)
                .containsExactly("새 응답");
        assertThat(service.results(clubId, owner, d.surveyId()).responses()).isEqualTo(1);
    }

    @Test
    void response_sameRequest_idempotent() {
        var d = open();
        var req = submit(d, 0L, "응답");

        service.submit(clubId, alice, d.surveyId(), req);

        assertThat(service.submit(clubId, alice, d.surveyId(), req).response().revision())
                .isEqualTo(1);
    }

    @Test
    void response_sameKeyChangedPayload_conflict() {
        var d = open();
        var req = submit(d, 0L, "응답");

        service.submit(clubId, alice, d.surveyId(), req);

        var other =
                new SurveyDtos.SubmitRequest(
                        submit(d, 0L, "다른 응답").answers(), 0L, req.requestKey());

        assertThatThrownBy(() -> service.submit(clubId, alice, d.surveyId(), other))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void response_staleRevision_conflict() {
        var d = open();

        service.submit(clubId, alice, d.surveyId(), submit(d, 0L, "응답"));

        assertThatThrownBy(() -> service.submit(clubId, alice, d.surveyId(), submit(d, 0L, "덮어쓰기")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void close_blocksNewResponses() {
        var d = open();

        service.transition(clubId, owner, d.surveyId(), d.revision(), "CLOSED");

        assertThatThrownBy(() -> service.submit(clubId, alice, d.surveyId(), submit(d, 0L, "응답")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void published_cannotEditQuestions() {
        var d = open();

        assertThatThrownBy(() -> service.edit(clubId, owner, d.surveyId(), draft(d.revision())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void draft_edit_replacesQuestionsAndChecksRevision() {
        var d = create();
        var updated = service.edit(clubId, owner, d.surveyId(), draft(d.revision()));

        assertThat(updated.questions()).hasSize(4);
        assertThatThrownBy(() -> service.edit(clubId, owner, d.surveyId(), draft(d.revision())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void draft_delete_hidesAndPreservesRecord() {
        var d = create();

        service.delete(clubId, owner, d.surveyId(), d.revision());

        assertThat(forms.findById(d.surveyId()).orElseThrow().isDeleted()).isTrue();
    }

    @Test
    void create_retry_doesNotDuplicate() {
        var req = draft(null);
        var first = service.create(clubId, owner, req);

        assertThat(service.create(clubId, owner, req).surveyId()).isEqualTo(first.surveyId());
    }

    @Test
    void off_blocksExistingSurvey() {
        var d = open();
        var activation = activations.findByClubIdAndFeatureKey(clubId, "SURVEY").orElseThrow();

        activations.delete(activation);
        activations.flush();

        assertThatThrownBy(() -> service.detail(clubId, owner, d.surveyId(), true))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void crossClub_id_hidden() {
        var d = open();
        Long original = clubId;

        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("다른 모임")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .active(true)
                                        .build())
                        .getClubId();
        member(owner, "OWNER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("SURVEY")
                        .enabled(true)
                        .sortOrder(0)
                        .build());

        assertThatThrownBy(() -> service.detail(clubId, owner, d.surveyId(), true))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        clubId = original;
    }

    @Test
    void required_omitted_rejected() {
        var d = open();

        assertThatThrownBy(
                        () ->
                                service.submit(
                                        clubId,
                                        alice,
                                        d.surveyId(),
                                        new SurveyDtos.SubmitRequest(
                                                List.of(), 0L, UUID.randomUUID().toString())))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void answer_otherSurveyOption_rejected() {
        var d = open();
        var other = open();
        var values = new ArrayList<>(submit(d, 0L, "응답").answers());

        values.set(
                0,
                new SurveyDtos.AnswerInput(
                        d.questions().getFirst().questionId(),
                        List.of(other.questions().getFirst().options().getFirst().optionId()),
                        null,
                        null));

        assertInvalid(d, values);
    }

    @Test
    void answer_duplicateQuestion_rejected() {
        var d = open();
        var values = new ArrayList<>(submit(d, 0L, "응답").answers());

        values.add(values.getFirst());

        assertInvalid(d, values);
    }

    @Test
    void answer_ratingOutOfRange_rejected() {
        var d = open();
        var values = new ArrayList<>(submit(d, 0L, "응답").answers());

        values.set(
                3,
                new SurveyDtos.AnswerInput(d.questions().get(3).questionId(), List.of(), null, 6));

        assertInvalid(d, values);
    }

    @Test
    void answer_wrongType_rejected() {
        var d = open();
        var values = new ArrayList<>(submit(d, 0L, "응답").answers());

        values.set(
                2,
                new SurveyDtos.AnswerInput(d.questions().get(2).questionId(), List.of(), "응답", 3));

        assertInvalid(d, values);
    }

    @Test
    void delegatedViewer_canReadButCannotPublish() {
        var d = create();

        grant(alice, "SURVEY_VIEW");

        assertThat(service.detail(clubId, alice, d.surveyId(), true).canManage()).isFalse();
        assertThatThrownBy(
                        () -> service.transition(clubId, alice, d.surveyId(), d.revision(), "OPEN"))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void results_noResponses_hasZeroCounts() {
        var d = open();

        assertThat(service.results(clubId, owner, d.surveyId()).questions())
                .allMatch(q -> q.answered() == 0);
    }

    @Test
    void textAnswers_pagination_bounded() {
        var d = open();

        for (int i = 0; i < 21; i++) {
            String who = "respondent-" + UUID.randomUUID();

            member(who, "MEMBER");
            service.submit(clubId, who, d.surveyId(), submit(d, 0L, "응답 " + i));
        }

        var page =
                service.textAnswers(
                        clubId, owner, d.surveyId(), d.questions().get(2).questionId(), 0);

        assertThat(page.items()).hasSize(20);
        assertThat(page.hasNext()).isTrue();
    }

    @Test
    void pending_submitted_removedFromQueue() {
        var d = open();

        service.submit(clubId, alice, d.surveyId(), submit(d, 0L, "응답"));

        assertThat(
                        forms.countPending(
                                clubId,
                                access.requireActiveMember(clubId, alice)
                                        .clubProfile()
                                        .getClubProfileId()))
                .isZero();
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentResponse_onlyOneRevisionWins() throws Exception {
        var d = open();
        var start = new java.util.concurrent.CountDownLatch(1);

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<String> submit =
                    () -> {
                        start.await();

                        try {
                            service.submit(clubId, alice, d.surveyId(), submit(d, 0L, "동시 응답"));

                            return "OK";
                        } catch (SemoException.ConflictException e) {
                            return "CONFLICT";
                        }
                    };
            var first = pool.submit(submit);
            var second = pool.submit(submit);

            start.countDown();

            assertThat(
                            List.of(
                                    first.get(20, java.util.concurrent.TimeUnit.SECONDS),
                                    second.get(20, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", "CONFLICT");
            assertThat(service.results(clubId, owner, d.surveyId()).responses()).isEqualTo(1);
        }
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentCloseAndResponse_serializesFinalResult() throws Exception {
        var d = open();
        var start = new java.util.concurrent.CountDownLatch(1);

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var submitting =
                    pool.submit(
                            () -> {
                                start.await();

                                try {
                                    service.submit(
                                            clubId, alice, d.surveyId(), submit(d, 0L, "동시 마감"));

                                    return true;
                                } catch (SemoException.ConflictException e) {
                                    return false;
                                }
                            });
            var closing =
                    pool.submit(
                            () -> {
                                start.await();

                                return service.transition(
                                        clubId, owner, d.surveyId(), d.revision(), "CLOSED");
                            });

            start.countDown();

            boolean accepted = submitting.get(20, java.util.concurrent.TimeUnit.SECONDS);

            assertThat(closing.get(20, java.util.concurrent.TimeUnit.SECONDS).status())
                    .isEqualTo("CLOSED");
            assertThat(service.results(clubId, owner, d.surveyId()).responses())
                    .isEqualTo(accepted ? 1 : 0);
        }
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentCreate_sameRequest_createsOneForm() throws Exception {
        var input = draft(null);
        var start = new java.util.concurrent.CountDownLatch(1);

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Long> create =
                    () -> {
                        start.await();

                        return service.create(clubId, owner, input).surveyId();
                    };
            var first = pool.submit(create);
            var second = pool.submit(create);

            start.countDown();

            assertThat(first.get(20, java.util.concurrent.TimeUnit.SECONDS))
                    .isEqualTo(second.get(20, java.util.concurrent.TimeUnit.SECONDS));
        }
    }

    private void assertInvalid(SurveyDtos.Detail d, List<SurveyDtos.AnswerInput> values) {
        assertThatThrownBy(
                        () ->
                                service.submit(
                                        clubId,
                                        alice,
                                        d.surveyId(),
                                        new SurveyDtos.SubmitRequest(
                                                values, 0L, UUID.randomUUID().toString())))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    private SurveyDtos.Detail create() {
        return service.create(clubId, owner, draft(null));
    }

    private SurveyDtos.Detail open() {
        var d = create();

        return service.transition(clubId, owner, d.surveyId(), d.revision(), "OPEN");
    }

    private SurveyDtos.DraftRequest draft(Long revision) {
        return new SurveyDtos.DraftRequest(
                "모임 설문",
                "의견을 알려주세요",
                List.of(
                        new SurveyDtos.QuestionInput("SINGLE", "장소", true, List.of("실내", "야외")),
                                new SurveyDtos.QuestionInput(
                                        "MULTIPLE", "활동", true, List.of("운동", "식사")),
                        new SurveyDtos.QuestionInput("TEXT", "의견", false, List.of()),
                                new SurveyDtos.QuestionInput("RATING", "만족도", true, List.of())),
                revision,
                UUID.randomUUID().toString());
    }

    private SurveyDtos.SubmitRequest submit(SurveyDtos.Detail d, Long revision, String text) {
        var q = d.questions();

        return new SurveyDtos.SubmitRequest(
                List.of(
                        new SurveyDtos.AnswerInput(
                                q.get(0).questionId(),
                                List.of(q.get(0).options().get(0).optionId()),
                                null,
                                null),
                        new SurveyDtos.AnswerInput(
                                q.get(1).questionId(),
                                q.get(1).options().stream()
                                        .map(SurveyDtos.Option::optionId)
                                        .toList(),
                                null,
                                null),
                        new SurveyDtos.AnswerInput(q.get(2).questionId(), List.of(), text, null),
                        new SurveyDtos.AnswerInput(q.get(3).questionId(), List.of(), null, 5)),
                revision,
                UUID.randomUUID().toString());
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
                                .displayName("설문 담당")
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
