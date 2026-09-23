package semo.back.service.feature.maintenance.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.maintenance.vo.MaintenanceContracts.*;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.profile.biz.ProfileUserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:semo_maintenance_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_maintenance_testdb;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false"
        })
@ActiveProfiles("test")
class ClubMaintenanceServiceIntegrationTest {
    @Autowired ClubMaintenanceService service;
    @Autowired MaintenanceFacilityRepository facilities;
    @Autowired MaintenanceTicketRepository tickets;
    @Autowired MaintenanceInspectionRepository inspections;
    @Autowired MaintenanceEventRepository events;
    @Autowired MaintenanceOperationRepository operations;
    @Autowired ClubService clubs;
    @Autowired ClubFeatureService features;
    @Autowired ProfileUserService users;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubPositionRepository positions;
    @Autowired ClubPositionPermissionRepository grants;
    @Autowired ClubMemberPositionRepository assignments;
    @Autowired ClubNotificationRepository notifications;
    private Long clubId;
    private Long otherClubId;
    private String owner;
    private String member;
    private String worker;
    private Long memberId;
    private Long workerId;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalog);
        owner = "repair-owner-" + key();
        member = "repair-member-" + key();
        worker = "repair-worker-" + key();
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "시설 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        otherClubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "다른 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        enable(clubId, true);
        enable(otherClubId, true);
        memberId = addMember(clubId, member);
        workerId = addMember(clubId, worker);
    }

    @AfterEach
    void clearRecords() {
        operations.deleteAll();
        events.deleteAll();
        inspections.deleteAll();
        tickets.deleteAll();
        facilities.deleteAll();
    }

    @Test
    void repairLifecycle_reworkThenVerification_keepsImmutableHistoryAndNotifications() {
        Long id = report(facility());

        command(id, owner, "ASSIGN", workerId);
        command(id, worker, "SUBMIT_REPAIR", null);
        command(id, owner, "REWORK", null);
        command(id, worker, "SUBMIT_REPAIR", null);
        command(id, owner, "VERIFY", null);

        TicketDetail result = service.getTicket(clubId, id, member, false, 0);

        assertThat(result.ticket().statusCode()).isEqualTo("RESOLVED");
        assertThat(result.ticket().version()).isEqualTo(5);
        assertThat(result.events())
                .extracting(TicketEvent::actionCode)
                .containsExactly(
                        "VERIFY", "SUBMIT_REPAIR", "REWORK", "SUBMIT_REPAIR", "ASSIGN", "REPORT");
        assertThat(result.events())
                .extracting(TicketEvent::version)
                .containsExactly(5, 4, 3, 2, 1, 0);
        assertThat(notifications.findAll())
                .anyMatch(
                        notification ->
                                ("/clubs/"
                                                + clubId
                                                + "/more/maintenance?view=tickets&status=ALL&ticketId="
                                                + id)
                                        .equals(notification.getTargetPath()));
    }

    @Test
    void memberFeed_reportedOrAssignedUnion_doesNotExposeOtherReporters() {
        Long facilityId = facility();
        Long own = report(facilityId);
        Long other =
                service.report(
                                clubId,
                                worker,
                                new TicketRequest(key(), facilityId, "다른 회원 제목", "비공개 상세"))
                        .id();

        command(own, owner, "ASSIGN", memberId);
        command(other, owner, "ASSIGN", memberId);

        assertThat(home(member, false).tickets())
                .extracting(Ticket::id)
                .containsExactly(other, own);
        assertThat(tickets.countOpenScoped(clubId, memberId)).isEqualTo(2);
        assertThat(home(worker, false).tickets()).extracting(Ticket::id).containsExactly(other);
        assertThat(home(worker, false).facilities())
                .singleElement()
                .extracting(Facility::openFaultCount)
                .isEqualTo(2L);
        assertThat(home(worker, false).assignees()).isEmpty();
        assertThatThrownBy(() -> service.getTicket(clubId, own, worker, false, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.getHome(
                                        clubId, worker, false, 0, 0, "", "", "ALL", false, false,
                                        own))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void report_sameKeyReplayKeepsOriginalSnapshot_andActorIsPartOfIdentity() {
        Long facilityId = facility();
        TicketRequest body = new TicketRequest(key(), facilityId, "고장", "문이 닫히지 않음");
        Ticket original = service.report(clubId, member, body);

        command(original.id(), owner, "ASSIGN", workerId);

        assertThat(service.report(clubId, member, body)).isEqualTo(original);
        assertThatThrownBy(() -> service.report(clubId, worker, body))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(
                        () ->
                                service.report(
                                        clubId,
                                        member,
                                        new TicketRequest(
                                                body.operationKey(),
                                                facilityId,
                                                "다른 제목",
                                                body.description())))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(tickets.findAll()).hasSize(1);
    }

    @Test
    void report_sameOperationConcurrently_createsOneTicketAndReportEvent() throws Exception {
        Long facilityId = facility();
        TicketRequest body = new TicketRequest(key(), facilityId, "고장", "동일 접수");

        assertThat(
                        concurrently(
                                () -> service.report(clubId, member, body),
                                () -> service.report(clubId, member, body)))
                .containsExactly("OK", "OK");
        assertThat(tickets.findAll()).hasSize(1);
        assertThat(events.findAll())
                .singleElement()
                .extracting(MaintenanceEvent::getActionCode)
                .isEqualTo("REPORT");
    }

    @Test
    void event_exactReplayReturnsOriginalEvenAfterLaterTransitions() {
        Long id = report(facility());
        EventRequest assign = new EventRequest(key(), "ASSIGN", 0, workerId, "담당 지정");
        TicketEvent original = service.command(clubId, id, owner, assign);

        command(id, worker, "SUBMIT_REPAIR", null);

        assertThat(service.command(clubId, id, owner, assign)).isEqualTo(original);
        assertThat(events.countByMaintenanceTicketId(id)).isEqualTo(3);
        assertThatThrownBy(
                        () ->
                                service.command(
                                        clubId,
                                        id,
                                        owner,
                                        new EventRequest(
                                                assign.operationKey(),
                                                "ASSIGN",
                                                0,
                                                workerId,
                                                "다른 메모")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void reassignment_revokesOldAssigneeHistoryAndReplayAccess() {
        Long id = report(facility());

        command(id, owner, "ASSIGN", workerId);

        EventRequest submit = new EventRequest(key(), "SUBMIT_REPAIR", 1, null, "수리함");

        service.command(clubId, id, worker, submit);
        command(id, owner, "REWORK", null);
        command(id, owner, "ASSIGN", memberId);

        assertThatThrownBy(() -> service.command(clubId, id, worker, submit))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.getTicket(clubId, id, worker, false, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(home(worker, false).tickets()).isEmpty();
        assertThatThrownBy(
                        () ->
                                service.command(
                                        clubId,
                                        id,
                                        worker,
                                        new EventRequest(
                                                key(), "SUBMIT_REPAIR", 4, null, "이전 담당자")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void reporterCanOnlyCancelReceived_assigneeCannotVerifyOrAssign() {
        Long facilityId = facility();
        Long cancelled = report(facilityId);
        EventRequest cancel = new EventRequest(key(), "CANCEL", 0, null, "중복 접수");
        TicketEvent original = service.command(clubId, cancelled, member, cancel);

        assertThat(service.command(clubId, cancelled, member, cancel)).isEqualTo(original);

        Long id = report(facilityId);

        command(id, owner, "ASSIGN", workerId);

        assertThatThrownBy(() -> command(id, member, "CANCEL", null))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> command(id, member, "SUBMIT_REPAIR", null))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> command(id, worker, "ASSIGN", workerId))
                .isInstanceOf(SemoException.ForbiddenException.class);

        command(id, worker, "SUBMIT_REPAIR", null);

        assertThatThrownBy(() -> command(id, worker, "VERIFY", null))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> command(id, owner, "ASSIGN", memberId))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void staleVersionAndInvalidTransitions_leaveTicketAndHistoryUnchanged() {
        Long id = report(facility());

        assertThatThrownBy(() -> command(id, owner, "VERIFY", null))
                .isInstanceOf(SemoException.ConflictException.class);

        command(id, owner, "ASSIGN", workerId);

        assertThatThrownBy(
                        () ->
                                service.command(
                                        clubId,
                                        id,
                                        owner,
                                        new EventRequest(key(), "CANCEL", 0, null, "오래된 화면")))
                .isInstanceOf(SemoException.ConflictException.class);

        command(id, owner, "CANCEL", null);

        assertThatThrownBy(() -> command(id, owner, "ASSIGN", memberId))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(events.countByMaintenanceTicketId(id)).isEqualTo(3);
        assertThat(ticket(id).getVersion()).isEqualTo(2);
    }

    @Test
    void concurrentAssignAndReporterCancel_onlyOneVersionCommits() throws Exception {
        Long id = report(facility());

        assertThat(
                        concurrently(
                                () ->
                                        service.command(
                                                clubId,
                                                id,
                                                owner,
                                                new EventRequest(
                                                        key(), "ASSIGN", 0, workerId, "배정")),
                                () ->
                                        service.command(
                                                clubId,
                                                id,
                                                member,
                                                new EventRequest(key(), "CANCEL", 0, null, "취소"))))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(ticket(id).getStatusCode()).isIn("IN_PROGRESS", "CANCELLED");
        assertThat(ticket(id).getVersion()).isEqualTo(1);
        assertThat(events.countByMaintenanceTicketId(id)).isEqualTo(2);
    }

    @Test
    void inspectionIssue_createsTicketAtomically_andPassNeverClosesIt() {
        Long facilityId = facility();
        Inspection issue = inspect(facilityId, "ISSUE");

        assertThat(issue.ticketId()).isNotNull();
        assertThat(ticket(issue.ticketId()).getDescription()).isEqualTo("점검 근거");
        assertThat(events.countByMaintenanceTicketId(issue.ticketId())).isEqualTo(1);

        inspect(facilityId, "PASS");

        assertThat(ticket(issue.ticketId()).getStatusCode()).isEqualTo("RECEIVED");
        assertThat(service.getInspections(clubId, facilityId, owner, 0).inspections())
                .extracting(Inspection::resultCode)
                .containsExactly("PASS", "ISSUE");
        assertThat(facilities.findById(facilityId).orElseThrow().getNextInspectionDueDate())
                .isEqualTo(today().plusDays(30));
    }

    @Test
    void inspection_exactRetryKeepsOriginalAndDoesNotDuplicateIssue() {
        Long facilityId = facility();
        InspectionRequest body = new InspectionRequest(key(), "ISSUE", "누수 확인", today(), 0);
        Inspection original = service.inspect(clubId, facilityId, owner, body);

        inspect(facilityId, "PASS");

        assertThat(service.inspect(clubId, facilityId, owner, body)).isEqualTo(original);
        assertThat(tickets.findAll()).hasSize(1);
        assertThat(facilities.findById(facilityId).orElseThrow().getVersion()).isEqualTo(2);
    }

    @Test
    void concurrentEarlyInspections_sameDueButDifferentKeys_onlyOneVersionCommits()
            throws Exception {
        Long facilityId =
                service.saveFacility(clubId, null, owner, body(true, today().plusDays(30), null))
                        .id();

        assertThat(
                        concurrently(
                                () ->
                                        service.inspect(
                                                clubId,
                                                facilityId,
                                                owner,
                                                new InspectionRequest(
                                                        key(),
                                                        "ISSUE",
                                                        "누수",
                                                        today().plusDays(30),
                                                        0)),
                                () ->
                                        service.inspect(
                                                clubId,
                                                facilityId,
                                                owner,
                                                new InspectionRequest(
                                                        key(),
                                                        "PASS",
                                                        "정상",
                                                        today().plusDays(30),
                                                        0))))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(inspections.findAll()).hasSize(1);
        assertThat(facilities.findById(facilityId).orElseThrow().getNextInspectionDueDate())
                .isEqualTo(today().plusDays(30));
        assertThat(facilities.findById(facilityId).orElseThrow().getVersion()).isEqualTo(1);
    }

    @Test
    void concurrentSameKeyAcrossFacilities_loserRollsBackInspectionTicketEventAndDue()
            throws Exception {
        Long first = facility();
        Long second = facility();
        InspectionRequest body = new InspectionRequest(key(), "ISSUE", "동시 이상 점검", today(), 0);

        assertThat(
                        concurrently(
                                () -> service.inspect(clubId, first, owner, body),
                                () -> service.inspect(clubId, second, owner, body)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(inspections.findAll()).hasSize(1);
        assertThat(tickets.findAll()).hasSize(1);
        assertThat(events.findAll()).hasSize(1);
        assertThat(operations.findAll()).hasSize(1);
        assertThat(facilities.findAll())
                .extracting(MaintenanceFacility::getVersion)
                .containsExactlyInAnyOrder(0, 1);
        assertThat(facilities.findAll())
                .extracting(MaintenanceFacility::getNextInspectionDueDate)
                .containsExactlyInAnyOrder(today(), today().plusDays(30));
    }

    @Test
    void operationKeys_areGlobalAcrossCommandKindsAndIndependentAcrossClubs() {
        Long facilityId = facility();
        String operation = key();

        service.report(clubId, owner, new TicketRequest(operation, facilityId, "고장", "설명"));

        assertThatThrownBy(
                        () ->
                                service.inspect(
                                        clubId,
                                        facilityId,
                                        owner,
                                        new InspectionRequest(operation, "PASS", "점검", today(), 0)))
                .isInstanceOf(SemoException.ConflictException.class);

        Long otherFacility =
                service.saveFacility(otherClubId, null, owner, body(true, today(), null)).id();

        assertThat(
                        service.report(
                                        otherClubId,
                                        owner,
                                        new TicketRequest(operation, otherFacility, "고장", "설명"))
                                .id())
                .isPositive();
        assertThat(inspections.findAll()).isEmpty();
    }

    @Test
    void crossTicketSameEventKey_rollsBackLoserStateAndEvent() throws Exception {
        Long first = report(facility());
        Long second = report(facility());
        EventRequest body = new EventRequest(key(), "ASSIGN", 0, workerId, "담당 배정");

        assertThat(
                        concurrently(
                                () -> service.command(clubId, first, owner, body),
                                () -> service.command(clubId, second, owner, body)))
                .containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(List.of(ticket(first).getVersion(), ticket(second).getVersion()))
                .containsExactlyInAnyOrder(0, 1);
        assertThat(events.findAll()).hasSize(3);
    }

    @Test
    void facilityUpdates_requireCurrentVersionAndKeepLastInspection() {
        Long id = facility();

        inspect(id, "PASS");

        LocalDateTime last = facilities.findById(id).orElseThrow().getLastInspectedAt();

        assertThatThrownBy(() -> service.saveFacility(clubId, id, owner, body(true, today(), 0)))
                .isInstanceOf(SemoException.ConflictException.class);

        Facility saved =
                service.saveFacility(clubId, id, owner, body(true, today().plusDays(10), 1));

        assertThat(saved.version()).isEqualTo(2);
        assertThat(saved.lastInspectedAt()).isEqualTo(last);
        assertThat(inspections.findAll())
                .singleElement()
                .extracting(MaintenanceInspection::getNextDueDate)
                .isEqualTo(today().plusDays(30));
    }

    @Test
    void archive_requiresNoOpenTicketsAndKeepsHistory() {
        Long facilityId = facility();
        Long id = report(facilityId);

        assertThatThrownBy(
                        () ->
                                service.saveFacility(
                                        clubId, facilityId, owner, body(false, today(), 0)))
                .isInstanceOf(SemoException.ConflictException.class);

        command(id, owner, "CANCEL", null);
        service.saveFacility(clubId, facilityId, owner, body(false, today(), 0));

        assertThat(home(member, false).facilities()).isEmpty();
        assertThat(home(owner, true).facilities())
                .singleElement()
                .extracting(Facility::active)
                .isEqualTo(false);
        assertThatThrownBy(() -> report(facilityId))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThatThrownBy(() -> inspect(facilityId, "PASS"))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(service.getTicket(clubId, id, member, false, 0).events()).hasSize(2);
    }

    @Test
    void delegateView_isReadOnlyAndDoesNotRevealAssigneeDirectory() {
        Long facilityId = facility();
        Long id = report(facilityId);

        grant(workerId, ClubCapability.MAINTENANCE_VIEW);

        assertThat(home(worker, true))
                .satisfies(
                        home -> {
                            assertThat(home.canManage()).isFalse();
                            assertThat(home.assignees()).isEmpty();
                            assertThat(home.tickets()).hasSize(1);
                        });
        assertThat(service.getInspections(clubId, facilityId, worker, 0).inspections()).isEmpty();
        assertThatThrownBy(
                        () -> service.saveFacility(clubId, null, worker, body(true, today(), null)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () ->
                                service.inspect(
                                        clubId,
                                        facilityId,
                                        worker,
                                        new InspectionRequest(key(), "PASS", "확인", today(), 0)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> command(id, worker, "ASSIGN", workerId))
                .isInstanceOf(SemoException.ForbiddenException.class);

        grant(workerId, ClubCapability.MAINTENANCE_MANAGE);

        assertThat(home(worker, true).assignees()).hasSize(3);
        assertThat(command(id, worker, "ASSIGN", memberId).toStatusCode()).isEqualTo("IN_PROGRESS");
    }

    @Test
    void foreignAndInactiveAssigneesCannotBeSelected() {
        Long id = report(facility());
        Long foreign = addMember(otherClubId, "foreign-" + key());

        assertThatThrownBy(() -> command(id, owner, "ASSIGN", foreign))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        deactivate(workerId);

        assertThatThrownBy(() -> command(id, owner, "ASSIGN", workerId))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(ticket(id).getVersion()).isZero();
        assertThat(home(owner, true).assignees()).extracting(Assignee::id).doesNotContain(workerId);
    }

    @Test
    void crossClubAndInactiveMembershipCannotReadOrChangeRecords() {
        Long facilityId = facility();
        Long id = report(facilityId);

        assertThatThrownBy(() -> service.getTicket(otherClubId, id, owner, true, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getInspections(otherClubId, facilityId, owner, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.saveFacility(
                                        otherClubId, facilityId, owner, body(true, today(), 0)))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.report(
                                        otherClubId,
                                        owner,
                                        new TicketRequest(key(), facilityId, "외부", "외부")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                service.command(
                                        otherClubId,
                                        id,
                                        owner,
                                        new EventRequest(key(), "CANCEL", 0, null, "외부")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        deactivate(memberId);

        assertThatThrownBy(() -> service.getTicket(clubId, id, member, false, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> command(id, member, "CANCEL", null))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void featureOff_blocksEveryEndpointAndKeepsRecordsForReactivation() {
        Long facilityId = facility();
        Long id = report(facilityId);

        inspect(facilityId, "PASS");
        enable(clubId, false);

        assertThatThrownBy(() -> home(member, false))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> home(owner, true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.getTicket(clubId, id, member, false, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> service.getInspections(clubId, facilityId, owner, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(
                        () -> service.saveFacility(clubId, null, owner, body(true, today(), null)))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> inspect(facilityId, "PASS"))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> report(facilityId))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> command(id, owner, "CANCEL", null))
                .isInstanceOf(SemoException.ForbiddenException.class);

        enable(clubId, true);

        assertThat(home(member, false).tickets()).hasSize(1);
        assertThat(service.getInspections(clubId, facilityId, owner, 0).inspections()).hasSize(1);
    }

    @Test
    void dueMetrics_areAdminOnlyAndIgnoreInactiveFacilities() {
        Long old =
                service.saveFacility(clubId, null, owner, body(true, today().minusDays(1), null))
                        .id();

        facility();
        service.saveFacility(clubId, null, owner, body(true, today().plusDays(1), null));
        service.saveFacility(clubId, null, owner, body(false, today().minusDays(2), null));
        report(old);

        assertThat(home(member, false))
                .satisfies(
                        home -> {
                            assertThat(home.pendingCount()).isEqualTo(1);
                            assertThat(home.overdueCount()).isZero();
                            assertThat(home.dueInspectionCount()).isZero();
                        });
        assertThat(home(owner, true))
                .satisfies(
                        home -> {
                            assertThat(home.pendingCount()).isEqualTo(3);
                            assertThat(home.overdueCount()).isEqualTo(1);
                            assertThat(home.dueInspectionCount()).isEqualTo(2);
                        });
    }

    @Test
    void terminalDeepLinkAndPagination_preserveScope() {
        Long facilityId = facility();
        Long id = report(facilityId);

        command(id, member, "CANCEL", null);

        assertThat(
                        service.getHome(
                                        clubId,
                                        member,
                                        false,
                                        0,
                                        0,
                                        "",
                                        "no match",
                                        "OPEN",
                                        false,
                                        false,
                                        id)
                                .tickets())
                .singleElement()
                .extracting(Ticket::id)
                .isEqualTo(id);

        for (int i = 0; i < 31; i++) {
            facilities.save(
                    MaintenanceFacility.builder()
                            .clubId(clubId)
                            .name("대량 " + i)
                            .location("복도")
                            .checklist("문 확인")
                            .inspectionIntervalDays(30)
                            .nextInspectionDueDate(today())
                            .active(true)
                            .build());
        }

        assertThat(home(member, false).facilities()).hasSize(30);
        assertThat(home(member, false).hasMoreFacilities()).isTrue();
        assertThat(
                        service.getHome(
                                        clubId, member, false, 1, 0, "", "", "ALL", false, false,
                                        null)
                                .facilities())
                .hasSize(2);
        assertThat(
                        service.getHome(
                                        clubId, member, false, 0, 0, "복도", "", "ALL", false, false,
                                        null)
                                .facilities())
                .hasSize(30);
        assertThatThrownBy(() -> service.getTicket(clubId, id, member, false, -1))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void invalidDatesIntervalAndCommandFields_areRejected() {
        assertThatThrownBy(
                        () ->
                                service.saveFacility(
                                        clubId,
                                        null,
                                        owner,
                                        body(true, LocalDate.of(1999, 1, 1), null)))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThatThrownBy(
                        () ->
                                service.saveFacility(
                                        clubId,
                                        null,
                                        owner,
                                        new FacilityRequest(
                                                "시설", "", "점검", 366, today(), true, null)))
                .isInstanceOf(SemoException.ValidationException.class);

        Long facilityId = facility();
        Long id = report(facilityId);

        assertThatThrownBy(
                        () ->
                                service.command(
                                        clubId,
                                        id,
                                        owner,
                                        new EventRequest(key(), "ASSIGN", null, workerId, "배정")))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThatThrownBy(
                        () ->
                                service.command(
                                        clubId,
                                        id,
                                        owner,
                                        new EventRequest(key(), "CANCEL", 0, null, " ")))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThatThrownBy(
                        () ->
                                service.command(
                                        clubId,
                                        id,
                                        owner,
                                        new EventRequest(
                                                key(), "CANCEL", 0, workerId, "잘못된 담당 변경")))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThatThrownBy(
                        () ->
                                service.inspect(
                                        clubId,
                                        facilityId,
                                        owner,
                                        new InspectionRequest(
                                                key(), "PASS", "확인", today().minusDays(1), 0)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    private LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Seoul"));
    }

    private String key() {
        return UUID.randomUUID().toString();
    }

    private FacilityRequest body(boolean active, LocalDate date, Integer version) {
        return new FacilityRequest("출입문", "1층 복도", "경첩·잠금·닫힘 확인", 30, date, active, version);
    }

    private Long facility() {
        return service.saveFacility(clubId, null, owner, body(true, today(), null)).id();
    }

    private Long report(Long id) {
        return service.report(clubId, member, new TicketRequest(key(), id, "문 고장", "닫힘 불량")).id();
    }

    private MaintenanceTicket ticket(Long id) {
        return tickets.findById(id).orElseThrow();
    }

    private TicketEvent command(Long id, String actor, String action, Long assignee) {
        return service.command(
                clubId,
                id,
                actor,
                new EventRequest(key(), action, ticket(id).getVersion(), assignee, "작업 근거"));
    }

    private Inspection inspect(Long id, String result) {
        MaintenanceFacility row = facilities.findById(id).orElseThrow();

        return service.inspect(
                clubId,
                id,
                owner,
                new InspectionRequest(
                        key(), result, "점검 근거", row.getNextInspectionDueDate(), row.getVersion()));
    }

    private Home home(String actor, boolean admin) {
        return service.getHome(clubId, actor, admin, 0, 0, "", "", "ALL", true, false, null);
    }

    private void enable(Long id, boolean enabled) {
        features.updateClubFeatures(
                id,
                owner,
                new UpdateClubFeaturesRequest(
                        enabled ? List.of("FACILITY_MAINTENANCE") : List.of()));
    }

    private Long addMember(Long id, String user) {
        Long userId = users.resolveProfileId(user, "회원");
        ClubMember membership =
                members.save(
                        ClubMember.builder()
                                .clubId(id)
                                .profileId(userId)
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        return profiles.save(
                        ClubProfile.builder()
                                .clubMemberId(membership.getClubMemberId())
                                .displayName("회원")
                                .build())
                .getClubProfileId();
    }

    private void deactivate(Long id) {
        ClubMember row =
                members.findById(profiles.findById(id).orElseThrow().getClubMemberId())
                        .orElseThrow();

        row.updateMembershipStatus("LEFT");
        members.save(row);
    }

    private void grant(Long id, ClubCapability capability) {
        Long positionId =
                positions
                        .save(
                                ClubPosition.builder()
                                        .clubId(clubId)
                                        .positionCode(key())
                                        .displayName("시설 담당자")
                                        .active(true)
                                        .build())
                        .getClubPositionId();

        grants.save(
                ClubPositionPermission.builder()
                        .clubPositionId(positionId)
                        .permissionKey(capability.permissionKey())
                        .build());
        assignments.save(
                ClubMemberPosition.builder()
                        .clubMemberId(profiles.findById(id).orElseThrow().getClubMemberId())
                        .clubPositionId(positionId)
                        .assignedAt(LocalDateTime.now())
                        .build());
    }

    private List<String> concurrently(Supplier<?> first, Supplier<?> second) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            java.util.function.Function<Supplier<?>, Callable<String>> task =
                    action ->
                            () -> {
                                ready.countDown();

                                if (!start.await(5, TimeUnit.SECONDS)) {
                                    throw new IllegalStateException("시작 대기 시간 초과");
                                }

                                try {
                                    action.get();

                                    return "OK";
                                } catch (SemoException.ConflictException expected) {
                                    return "CONFLICT";
                                }
                            };
            Future<String> one = executor.submit(task.apply(first));
            Future<String> two = executor.submit(task.apply(second));

            if (!ready.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("준비 대기 시간 초과");
            }

            start.countDown();

            return List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS));
        }
    }
}
