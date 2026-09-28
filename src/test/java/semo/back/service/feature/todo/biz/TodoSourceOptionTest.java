package semo.back.service.feature.todo.biz;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubScheduleEvent;
import semo.back.service.database.pub.entity.DecisionRecord;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.database.pub.repository.DecisionRecordRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.biz.ClubSetupService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.todo.vo.ClubAdminTodoResponse;
import semo.back.service.feature.todo.vo.TodoDecisionOptionResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class TodoSourceOptionTest {
    private static final String OWNER = "todo-source-owner";

    @Autowired private ClubTodoService todos;
    @Autowired private ClubService clubs;
    @Autowired private ClubSetupService setup;
    @Autowired private ClubFeatureService features;
    @Autowired private FeatureCatalogRepository catalogs;
    @Autowired private ClubScheduleEventRepository schedules;
    @Autowired private DecisionRecordRepository decisions;
    @Autowired private ClubMemberRepository members;
    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    private Long clubId;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalogs);
        clubId =
                clubs.createClub(
                                OWNER,
                                "연결 운영자",
                                new CreateClubRequest(
                                        "원본 연결 검증", null, "OTHER", "PUBLIC", "OPEN", null))
                        .clubId();
        setup.applyStarter(clubId, OWNER, "OPERATIONS");
    }

    @Test
    void getOptions_manySchedules_loadsOnlyFortyRowsFromDatabase() {
        var start = LocalDateTime.now().plusDays(1);
        var expected = new ArrayList<Long>();

        for (int i = 0; i < 45; i++) {
            Long id = schedule(clubId, "ACTIVE", start.plusHours(i));

            if (i < 40) {
                expected.add(id);
            }
        }

        schedule(clubId, "ACTIVE", start.minusDays(60));
        schedule(clubId, "CANCELLED", start.minusHours(1));
        schedule(clubId + 100000, "ACTIVE", start.minusHours(1));
        em.clear();

        var rows =
                schedules.findTodoLinkOptions(clubId, start.minusDays(30), PageRequest.of(0, 40));

        assertThat(
                        List.of(
                                rows.stream().map(ClubScheduleEvent::getEventId).toList(),
                                em.unwrap(Session.class).getStatistics().getEntityCount()))
                .containsExactly(expected, 40);
    }

    @Test
    void getOptions_scheduleOutsideFortyRecords_preservesExplicitSelection() {
        var start = LocalDateTime.now().plusDays(1);
        var expected = new ArrayList<Long>();

        for (int i = 0; i < 40; i++) {
            expected.add(schedule(clubId, "ACTIVE", start.plusHours(i)));
        }

        Long selected = schedule(clubId, "ACTIVE", start.plusDays(10));

        expected.add(selected);

        assertThat(options(selected, null).scheduleOptions())
                .extracting(option -> option.eventId())
                .containsExactlyElementsOf(expected);
    }

    @Test
    void findTodoLinkOptions_periodBoundary_includesOngoingAndExactStart() {
        var boundary = LocalDateTime.of(2026, 9, 1, 0, 0);
        Long exact = schedule(clubId, "ACTIVE", boundary);
        Long ongoing =
                schedules.saveAndFlush(
                                ClubScheduleEvent.builder()
                                        .clubId(clubId)
                                        .title("진행 중인 일정")
                                        .authorClubProfileId(1L)
                                        .categoryKey("OTHER")
                                        .startAt(boundary.minusDays(60))
                                        .endAt(boundary)
                                        .visibilityStatus("MEMBERS")
                                        .eventStatus("ACTIVE")
                                        .build())
                        .getEventId();

        schedule(clubId, "ACTIVE", boundary.minusSeconds(1));

        assertThat(schedules.findTodoLinkOptions(clubId, boundary, PageRequest.of(0, 40)))
                .extracting(ClubScheduleEvent::getEventId)
                .containsExactly(ongoing, exact);
    }

    @Test
    void getOptions_oldSchedule_includesExplicitSourceOnly() {
        Long id = schedule(clubId, "ACTIVE", LocalDateTime.now().minusDays(60));

        assertThat(
                        List.of(
                                options(null, null).scheduleOptions().size(),
                                options(id, null).scheduleOptions().size()))
                .containsExactly(0, 1);
    }

    @Test
    void getOptions_sourceAlreadyListed_doesNotDuplicateIt() {
        Long id = schedule(clubId, "ACTIVE", LocalDateTime.now().plusDays(1));

        assertThat(options(id, null).scheduleOptions()).hasSize(1);
    }

    @Test
    void getOptions_decisionOutsideFortyRecords_includesSelectedSource() {
        Long oldId = decision(clubId, "CONFIRMED", "MEMBERS", false);

        for (int i = 0; i < 40; i++) {
            decision(clubId, "CONFIRMED", "MEMBERS", false);
        }

        var defaults =
                options(null, null).decisionOptions().stream()
                        .map(TodoDecisionOptionResponse::decisionRecordId)
                        .toList();
        var included =
                options(null, oldId).decisionOptions().stream()
                        .map(TodoDecisionOptionResponse::decisionRecordId)
                        .toList();

        assertThat(
                        List.of(
                                defaults.size(),
                                included.size(),
                                defaults.contains(oldId),
                                included.contains(oldId)))
                .containsExactly(40, 41, false, true);
    }

    @Test
    void getOptions_otherClubSources_doesNotExposeEither() {
        Long eventId = schedule(clubId + 100000, "ACTIVE", LocalDateTime.now());
        Long recordId = decision(clubId + 100000, "CONFIRMED", "MEMBERS", false);
        var response = options(eventId, recordId);

        assertThat(List.of(response.scheduleOptions(), response.decisionOptions()))
                .allMatch(List::isEmpty);
    }

    @Test
    void getOptions_canceledSchedule_doesNotIncludeIt() {
        Long id = schedule(clubId, "CANCELLED", LocalDateTime.now());

        assertThat(options(id, null).scheduleOptions()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "DRAFT,MEMBERS,false",
        "CONFIRMED,OPERATORS,false",
        "ARCHIVED,MEMBERS,false",
        "CONFIRMED,MEMBERS,true"
    })
    void getOptions_unlinkableDecision_doesNotIncludeIt(
            String status, String visibility, boolean deleted) {
        Long id = decision(clubId, status, visibility, deleted);

        assertThat(options(null, id).decisionOptions()).isEmpty();
    }

    @Test
    void getOptions_sourceFeaturesDisabled_doesNotExposeOptions() {
        Long eventId = schedule(clubId, "ACTIVE", LocalDateTime.now());
        Long recordId = decision(clubId, "CONFIRMED", "MEMBERS", false);

        features.updateClubFeatures(clubId, OWNER, new UpdateClubFeaturesRequest(List.of("TODO")));

        var response = options(eventId, recordId);

        assertThat(List.of(response.scheduleOptions(), response.decisionOptions()))
                .allMatch(List::isEmpty);
    }

    @Test
    void getOptions_memberWithoutTodoPermission_deniesAccess() {
        Long id = schedule(clubId, "ACTIVE", LocalDateTime.now());

        members.findByClubIdAndMembershipStatusOrderByJoinedAtAscClubMemberIdAsc(clubId, "ACTIVE")
                .getFirst()
                .updateRoleCode("MEMBER");

        assertThatThrownBy(() -> options(id, null))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    private ClubAdminTodoResponse options(Long eventId, Long recordId) {
        return todos.getAdminTodos(clubId, OWNER, null, null, null, null, null, eventId, recordId);
    }

    private Long schedule(Long targetClubId, String status, LocalDateTime start) {
        return schedules
                .saveAndFlush(
                        ClubScheduleEvent.builder()
                                .clubId(targetClubId)
                                .title("연결할 일정")
                                .authorClubProfileId(1L)
                                .categoryKey("OTHER")
                                .startAt(start)
                                .visibilityStatus("MEMBERS")
                                .eventStatus(status)
                                .build())
                .getEventId();
    }

    private Long decision(Long targetClubId, String status, String visibility, boolean deleted) {
        return decisions
                .saveAndFlush(
                        DecisionRecord.builder()
                                .clubId(targetClubId)
                                .recordType("DECISION")
                                .statusCode(status)
                                .visibilityScope(visibility)
                                .deleted(deleted)
                                .title("연결할 결정")
                                .decisionContent("확정한 내용")
                                .createdByClubProfileId(1L)
                                .confirmedAt(LocalDateTime.now())
                                .build())
                .getDecisionRecordId();
    }
}
