package semo.back.service.feature.schedule.biz;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.profile.biz.ProfileUserService;
import semo.back.service.feature.schedule.vo.*;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
class ClubScheduleWaitlistTest {
    @Autowired ClubService clubs;
    @Autowired ClubFeatureService features;
    @Autowired ClubScheduleService schedules;
    @Autowired ClubScheduleWaitlistService waitlist;
    @Autowired ProfileUserService profiles;
    @Autowired FeatureCatalogRepository catalogs;
    @Autowired ClubEventParticipantRepository participants;
    @Autowired ClubScheduleEventRepository events;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository clubProfiles;
    @Autowired ClubNotificationRepository notifications;
    @Autowired ClubScheduleAttendanceService attendance;
    String owner, first, second;
    Long clubId, eventId;

    @BeforeEach
    void setup() {
        if (catalogs.count() == 0) {
            seedFeatureCatalogs(catalogs);
        }

        String key = UUID.randomUUID().toString();

        owner = "wait-o-" + key;
        first = "wait-a-" + key;
        second = "wait-b-" + key;
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "대기 검증", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        features.updateClubFeatures(
                clubId,
                owner,
                new UpdateClubFeaturesRequest(List.of("SCHEDULE_MANAGE", "ATTENDANCE")));
        member(first);
        member(second);
        eventId = schedules.createScheduleEvent(clubId, owner, request(1, true)).eventId();
    }

    private UpsertScheduleEventRequest request(Integer limit, boolean enabled) {
        return new UpsertScheduleEventRequest(
                "선착순 일정",
                "2099-09-15",
                null,
                "10:00",
                "12:00",
                limit,
                "체육관",
                "",
                enabled,
                false,
                null,
                false,
                false,
                true,
                true,
                false);
    }

    private void member(String key) {
        Long profile = profiles.resolveProfileId(key, "회원");
        var membership =
                members.save(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(profile)
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        clubProfiles.save(
                ClubProfile.builder()
                        .clubMemberId(membership.getClubMemberId())
                        .displayName("회원")
                        .build());
    }

    private ScheduleEventDetailResponse respond(String user, String status) {
        return schedules.updateScheduleEventParticipation(
                clubId, eventId, user, new UpdateScheduleEventParticipationRequest(status));
    }

    private ScheduleEventDetailResponse detail(String user) {
        return schedules.getScheduleEventDetail(clubId, eventId, user);
    }

    private void fullQueue() {
        respond(owner, "GOING");
        respond(first, "GOING");
        respond(second, "GOING");
    }

    @Test
    void unlimited_allRequestsBecomeGoing() {
        schedules.updateScheduleEvent(clubId, eventId, owner, request(null, true));
        fullQueue();

        assertThat(detail(first).goingCount()).isEqualTo(3);
    }

    @Test
    void fullEvent_nextRequestGetsWaitingPosition() {
        respond(owner, "GOING");

        var result = respond(first, "GOING");

        assertThat(
                        List.of(
                                result.myParticipationStatus(),
                                result.myWaitlistPosition().toString(),
                                Integer.toString(result.goingCount())))
                .containsExactly("WAITLISTED", "1", "1");
    }

    @Test
    void duplicateWaitRequest_keepsOriginalOrder() {
        fullQueue();
        respond(first, "GOING");

        assertThat(detail(first).myWaitlistPosition()).isEqualTo(1);
    }

    @Test
    void cancellation_promotesFirstAndNotifiesOnce() {
        fullQueue();
        respond(owner, "CANCELED");
        respond(owner, "CANCELED");

        assertThat(
                        notifications.findAll().stream()
                                .filter(
                                        n ->
                                                clubId.equals(n.getClubId())
                                                        && "SCHEDULE_WAITLIST_PROMOTED"
                                                                .equals(n.getNotificationType())))
                .hasSize(1);
    }

    @Test
    void cancellation_promotesInArrivalOrder() {
        fullQueue();
        respond(owner, "NOT_GOING");

        assertThat(
                        List.of(
                                detail(first).myParticipationStatus(),
                                detail(second).myParticipationStatus()))
                .containsExactly("GOING", "WAITLISTED");
    }

    @Test
    void cancelAndRejoin_movesToQueueTail() {
        fullQueue();
        respond(first, "CANCELED");
        respond(first, "GOING");
        respond(owner, "CANCELED");

        assertThat(detail(second).myParticipationStatus()).isEqualTo("GOING");
    }

    @Test
    void increasedCapacity_promotesExistingQueue() {
        fullQueue();
        schedules.updateScheduleEvent(clubId, eventId, owner, request(2, true));

        assertThat(
                        List.of(
                                detail(first).myParticipationStatus(),
                                detail(second).myParticipationStatus()))
                .containsExactly("GOING", "WAITLISTED");
    }

    @Test
    void removedCapacity_promotesEveryone() {
        fullQueue();
        schedules.updateScheduleEvent(clubId, eventId, owner, request(null, true));

        assertThat(detail(second).waitingCount()).isZero();
    }

    @Test
    void decreasingBelowConfirmed_rejectsWithoutDemoting() {
        schedules.updateScheduleEvent(clubId, eventId, owner, request(2, true));
        respond(owner, "GOING");
        respond(first, "GOING");

        assertThatThrownBy(
                        () ->
                                schedules.updateScheduleEvent(
                                        clubId, eventId, owner, request(1, true)))
                .hasMessageContaining("확정된 참석 인원");
    }

    @Test
    void disabledParticipation_closesWaitlist() {
        fullQueue();
        schedules.updateScheduleEvent(clubId, eventId, owner, request(null, false));

        assertThat(detail(first).myParticipationStatus()).isEqualTo("CANCELED");
    }

    @Test
    void endedEvent_cannotAcceptNewRequests() {
        var body =
                new UpsertScheduleEventRequest(
                        "지난 일정",
                        "2000-01-01",
                        null,
                        "10:00",
                        "12:00",
                        1,
                        "",
                        "",
                        true,
                        false,
                        null,
                        false,
                        false,
                        true,
                        true,
                        false);

        eventId = schedules.createScheduleEvent(clubId, owner, body).eventId();

        assertThatThrownBy(() -> respond(first, "GOING")).hasMessageContaining("마감");
    }

    @Test
    void attendance_cannotJumpAheadOfWaitingMembers() {
        fullQueue();

        var event = events.findById(eventId).orElseThrow();

        assertThatThrownBy(() -> waitlist.requireAvailableForAttendance(event, null))
                .hasMessageContaining("대기자");
    }

    @Test
    void verifiedAttendance_selfCancellation_doesNotEraseAttendance() {
        respond(first, "GOING");

        Long profileId =
                participants.findByEventIdIn(List.of(eventId)).getFirst().getClubProfileId();

        attendance.updateEventAttendance(
                clubId,
                eventId,
                profileId,
                owner,
                new UpdateScheduleEventAttendanceRequest("PRESENT", "현장 확인"));

        assertThatThrownBy(() -> respond(first, "CANCELED")).hasMessageContaining("출석 확인");
    }

    @Test
    void inactiveAttendeeAndFirstWaiter_reconciliationPromotesNextActiveMember() {
        fullQueue();

        for (String key : List.of(owner, first)) {
            Long id = profiles.resolveProfileId(key, "회원");
            var member = members.findByClubIdAndProfileId(clubId, id).orElseThrow();

            member.updateMembershipStatus("LEFT");
            members.save(member);
        }

        waitlist.reconcile(clubId, eventId);

        assertThat(detail(second).myParticipationStatus()).isEqualTo("GOING");
    }

    @Test
    void movedIntoPast_closesWaitersWithoutPromoting() {
        fullQueue();

        var body =
                new UpsertScheduleEventRequest(
                        "종료 일정",
                        "2000-01-01",
                        null,
                        "10:00",
                        "12:00",
                        3,
                        "",
                        "",
                        true,
                        false,
                        null,
                        false,
                        false,
                        true,
                        true,
                        false);

        schedules.updateScheduleEvent(clubId, eventId, owner, body);

        assertThat(detail(first).myParticipationStatus()).isEqualTo("CANCELED");
    }

    @Test
    void deletingEvent_notifiesWaitingMembers() {
        fullQueue();
        schedules.deleteScheduleEvent(clubId, eventId, owner);

        assertThat(
                        notifications.findAll().stream()
                                .filter(
                                        n ->
                                                clubId.equals(n.getClubId())
                                                        && "SCHEDULE_WAITLIST_CLOSED"
                                                                .equals(n.getNotificationType())))
                .hasSize(2);
    }

    @Test
    void calendar_unsharedEventStillShowsMyWaiting() {
        fullQueue();

        var body = request(1, true);

        schedules.updateScheduleEvent(
                clubId,
                eventId,
                owner,
                new UpsertScheduleEventRequest(
                        body.title(),
                        body.startDate(),
                        body.endDate(),
                        body.startTime(),
                        body.endTime(),
                        body.attendeeLimit(),
                        body.locationLabel(),
                        body.participationConditionText(),
                        true,
                        false,
                        null,
                        false,
                        false,
                        true,
                        false,
                        false));

        assertThat(schedules.getClubSchedule(clubId, first, 2099, 9).items())
                .anyMatch(
                        i ->
                                i.event() != null
                                        && i.event().eventId().equals(eventId)
                                        && "WAITLISTED".equals(i.event().myParticipationStatus()));
    }

    @Test
    void concurrentLastSeat_onlyOneIsConfirmed() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            var a =
                    pool.submit(
                            () -> {
                                gate.await();

                                return respond(first, "GOING");
                            });
            var b =
                    pool.submit(
                            () -> {
                                gate.await();

                                return respond(second, "GOING");
                            });

            gate.countDown();
            a.get(10, TimeUnit.SECONDS);
            b.get(10, TimeUnit.SECONDS);
        }

        assertThat(
                        participants.findByEventIdIn(List.of(eventId)).stream()
                                .map(ClubEventParticipant::getParticipationStatus))
                .containsExactlyInAnyOrder("GOING", "WAITLISTED");
    }

    @Test
    void concurrentCancellation_onlyOnePromotion() throws Exception {
        fullQueue();

        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            var a =
                    pool.submit(
                            () -> {
                                gate.await();

                                return respond(owner, "CANCELED");
                            });
            var b =
                    pool.submit(
                            () -> {
                                gate.await();

                                return respond(owner, "CANCELED");
                            });

            gate.countDown();
            a.get(10, TimeUnit.SECONDS);
            b.get(10, TimeUnit.SECONDS);
        }

        assertThat(detail(second).myParticipationStatus()).isEqualTo("WAITLISTED");
    }
}
