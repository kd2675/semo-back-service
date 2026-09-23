package semo.back.service.feature.profile.biz;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.database.pub.repository.PersonalAchievementRepository;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.schedule.biz.ClubScheduleAttendanceService;
import semo.back.service.feature.schedule.biz.ClubScheduleService;
import semo.back.service.feature.schedule.vo.UpdateScheduleEventAttendanceRequest;
import semo.back.service.feature.todo.biz.ClubTodoService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

/** Real service proxies, committed activities, and separate transactions; no collection read can hide a missing capture hook. */
@SpringBootTest
@ActiveProfiles("test")
class PersonalAchievementActivityTest {
    @Autowired private ClubScheduleAttendanceService attendance;
    @Autowired private ClubScheduleService schedules;
    @Autowired private ClubTodoService todos;
    @Autowired private ClubService clubs;
    @Autowired private PersonalAchievementAwardService issuance;
    @Autowired private PersonalAchievementRepository awards;
    @Autowired private FeatureCatalogRepository catalogs;

    @Autowired
    @Qualifier("pubTransactionManager")
    private PlatformTransactionManager manager;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    private ProfileUser me;
    private Club club;
    private ClubProfile member;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalogs);
        tx(
                () -> {
                    me =
                            save(
                                    ProfileUser.builder()
                                            .userKey(UUID.randomUUID().toString())
                                            .displayName("자동 획득")
                                            .build());
                    club = club();
                    member = member(club);

                    return null;
                });
    }

    @Test
    void capture_attendanceCompleted_storesAwardBeforeCollectionIsOpened() {
        var event = tx(() -> event(club, member, false));

        attendance.updateEventAttendance(
                club.getClubId(),
                event.getEventId(),
                member.getClubProfileId(),
                me.getUserKey(),
                new UpdateScheduleEventAttendanceRequest("PRESENT", "확인"));

        assertThat(storedIds()).contains("first-meeting");
    }

    @Test
    void capture_attendanceImmediatelyCleared_keepsSameStoredAward() {
        var event = tx(() -> event(club, member, false));

        attendance.updateEventAttendance(
                club.getClubId(),
                event.getEventId(),
                member.getClubProfileId(),
                me.getUserKey(),
                new UpdateScheduleEventAttendanceRequest("PRESENT", "확인"));

        var original = stored().getFirst().getPersonalAchievementId();

        attendance.updateEventAttendance(
                club.getClubId(),
                event.getEventId(),
                member.getClubProfileId(),
                me.getUserKey(),
                new UpdateScheduleEventAttendanceRequest("UNMARKED", "정정"));

        assertThat(stored())
                .extracting(PersonalAchievement::getPersonalAchievementId)
                .containsExactly(original);
    }

    @Test
    void capture_rejectedActivity_rollsBackPreChangeAwards() {
        var event = tx(() -> event(club, member, true));

        try {
            attendance.updateEventAttendance(
                    club.getClubId(),
                    event.getEventId(),
                    member.getClubProfileId(),
                    me.getUserKey(),
                    new UpdateScheduleEventAttendanceRequest("INVALID", "거부"));
        } catch (SemoException.ValidationException expected) {
            /* verify no before-image award escaped the rollback */
        }

        assertThat(storedIds()).isEmpty();
    }

    @Test
    void capture_completedTask_storesAwardWithoutOverview() {
        var task =
                tx(
                        () ->
                                save(
                                        TodoItem.builder()
                                                .clubId(club.getClubId())
                                                .title("담당 일")
                                                .description("완료할 일")
                                                .assignedClubProfileId(member.getClubProfileId())
                                                .createdByClubProfileId(member.getClubProfileId())
                                                .todoType("GENERAL")
                                                .assignmentMode("ASSIGNED")
                                                .statusCode("IN_PROGRESS")
                                                .priorityCode("NORMAL")
                                                .build()));

        todos.completeTodo(club.getClubId(), task.getTodoItemId(), me.getUserKey());

        assertThat(storedIds()).contains("first-contribution");
    }

    @Test
    void capture_newClubCreator_receivesFirstMembershipAwardAutomatically() {
        clubs.createClub(
                me.getUserKey(),
                "자동 획득",
                new CreateClubRequest("새 모임", "소개", "OTHER", "PUBLIC", "APPROVAL", null));

        assertThat(storedIds()).contains("first-club");
    }

    @Test
    void capture_expiredVoteDeletedBeforeReconcile_preservesMilestone() {
        var vote =
                tx(
                        () -> {
                            var row =
                                    save(
                                            ClubScheduleVote.builder()
                                                    .clubId(club.getClubId())
                                                    .authorClubProfileId(member.getClubProfileId())
                                                    .title("지난 투표")
                                                    .voteStartDate(now().toLocalDate().minusDays(2))
                                                    .voteEndDate(now().toLocalDate().minusDays(1))
                                                    .build());
                            var option =
                                    save(
                                            ClubScheduleVoteOption.builder()
                                                    .voteId(row.getVoteId())
                                                    .optionLabel("선택")
                                                    .sortOrder(0)
                                                    .build());

                            save(
                                    ClubScheduleVoteSelection.builder()
                                            .voteId(row.getVoteId())
                                            .voteOptionId(option.getVoteOptionId())
                                            .clubProfileId(member.getClubProfileId())
                                            .build());

                            return row;
                        });

        schedules.deleteScheduleVote(club.getClubId(), vote.getVoteId(), me.getUserKey());

        assertThat(storedIds()).contains("first-vote");
    }

    @Test
    void capture_twoClubsCompleteConcurrently_combinesProgressAndIssuesEachAwardOnce()
            throws Exception {
        var events =
                tx(
                        () -> {
                            for (int i = 0; i < 3; i++) {
                                event(club, member, true);
                            }

                            var secondClub = club();
                            var secondMember = member(secondClub);

                            return List.of(
                                    event(club, member, false),
                                    event(secondClub, secondMember, false));
                        });
        var start = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(2)) {
            var tasks =
                    events.stream()
                            .map(
                                    event ->
                                            pool.submit(
                                                    () -> {
                                                        if (!start.await(5, TimeUnit.SECONDS)) {
                                                            throw new IllegalStateException(
                                                                    "Start barrier timed out");
                                                        }

                                                        attendance.updateEventAttendance(
                                                                event.getClubId(),
                                                                event.getEventId(),
                                                                event.getAuthorClubProfileId(),
                                                                me.getUserKey(),
                                                                new UpdateScheduleEventAttendanceRequest(
                                                                        "PRESENT", "동시 확인"));

                                                        return true;
                                                    }))
                            .toList();

            start.countDown();

            for (var task : tasks) {
                task.get(15, TimeUnit.SECONDS);
            }
        }

        assertThat(storedIds()).containsExactlyInAnyOrder("first-meeting", "five-meetings");
    }

    @Test
    void capture_simultaneousImports_doNotDuplicateOrOverwriteAwards() throws Exception {
        var start = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(4)) {
            var tasks =
                    java.util.stream.IntStream.range(0, 4)
                            .mapToObj(
                                    i ->
                                            pool.submit(
                                                    () -> {
                                                        if (!start.await(5, TimeUnit.SECONDS)) {
                                                            throw new IllegalStateException(
                                                                    "Start barrier timed out");
                                                        }

                                                        issuance.synchronize(
                                                                List.of(me.getProfileId()));

                                                        return true;
                                                    }))
                            .toList();

            start.countDown();

            for (var task : tasks) {
                task.get(15, TimeUnit.SECONDS);
            }
        }

        assertThat(storedIds()).containsExactly("first-club");
    }

    @Test
    void capture_explicitTransactionRollback_doesNotCommitAward() {
        var template = new TransactionTemplate(manager);

        template.executeWithoutResult(
                status -> {
                    issuance.synchronize(List.of(me.getProfileId()));
                    status.setRollbackOnly();
                });

        assertThat(storedIds()).isEmpty();
    }

    @Test
    void capture_readOnlyCaller_isRejectedInsteadOfPretendingToPersist() {
        var template = new TransactionTemplate(manager);

        template.setReadOnly(true);

        assertThatThrownBy(
                        () ->
                                template.execute(
                                        status -> issuance.synchronize(List.of(me.getProfileId()))))
                .isInstanceOf(IllegalStateException.class);
    }

    private List<PersonalAchievement> stored() {
        return tx(
                () ->
                        awards.findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(
                                me.getProfileId()));
    }

    private List<String> storedIds() {
        return stored().stream().map(PersonalAchievement::getChallengeId).toList();
    }

    private Club club() {
        var row =
                save(
                        Club.builder()
                                .name("자동 확인 모임")
                                .visibilityStatus("PRIVATE")
                                .membershipPolicy("APPROVAL")
                                .regionScope("NATIONWIDE")
                                .regionLabel("전국")
                                .active(true)
                                .build());

        for (String key : List.of("SCHEDULE_MANAGE", "ATTENDANCE", "POLL", "TODO")) {
            save(
                    ClubFeature.builder()
                            .clubId(row.getClubId())
                            .featureKey(key)
                            .enabled(true)
                            .sortOrder(0)
                            .build());
        }

        return row;
    }

    private ClubProfile member(Club source) {
        var membership =
                save(
                        ClubMember.builder()
                                .clubId(source.getClubId())
                                .profileId(me.getProfileId())
                                .roleCode("OWNER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(now().minusYears(1))
                                .build());

        return save(
                ClubProfile.builder()
                        .clubMemberId(membership.getClubMemberId())
                        .displayName("자동 획득")
                        .build());
    }

    private ClubScheduleEvent event(Club source, ClubProfile person, boolean verified) {
        var event =
                save(
                        ClubScheduleEvent.builder()
                                .clubId(source.getClubId())
                                .authorClubProfileId(person.getClubProfileId())
                                .title("참여한 일정")
                                .participationEnabled(true)
                                .categoryKey("OTHER")
                                .startAt(now().minusDays(1))
                                .eventStatus("ACTIVE")
                                .visibilityStatus("PUBLIC")
                                .build());

        if (verified) {
            save(
                    ClubEventParticipant.builder()
                            .eventId(event.getEventId())
                            .clubProfileId(person.getClubProfileId())
                            .participationStatus("GOING")
                            .attendanceStatus("PRESENT")
                            .verifiedByClubProfileId(person.getClubProfileId())
                            .build());
        }

        return event;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    private <T> T save(T row) {
        em.persist(row);
        em.flush();

        return row;
    }

    private <T> T tx(Supplier<T> work) {
        var template = new TransactionTemplate(manager);

        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        return template.execute(status -> work.get());
    }
}
