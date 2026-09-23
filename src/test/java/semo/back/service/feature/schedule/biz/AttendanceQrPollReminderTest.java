package semo.back.service.feature.schedule.biz;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;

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
import semo.back.service.feature.notification.biz.NotificationPreferenceService;
import semo.back.service.feature.poll.biz.ClubVoteReminderService;
import semo.back.service.feature.poll.vo.VoteReminderDtos;
import semo.back.service.feature.profile.biz.ProfileUserService;
import semo.back.service.feature.schedule.vo.*;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
class AttendanceQrPollReminderTest {
    @Autowired ClubService clubs;
    @Autowired ClubFeatureService features;
    @Autowired ClubScheduleService schedules;
    @Autowired ClubAttendanceQrService qr;
    @Autowired ClubVoteReminderService reminders;
    @Autowired ClubScheduleAttendanceService attendance;
    @Autowired ProfileUserService profiles;
    @Autowired FeatureCatalogRepository catalogs;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository clubProfiles;
    @Autowired ClubEventParticipantRepository participants;
    @Autowired ScheduleAttendanceQrRepository sessions;
    @Autowired ScheduleVoteReminderRepository settings;
    @Autowired ClubNotificationRepository notifications;
    @Autowired NotificationPreferenceService preferences;
    @Autowired ClubScheduleVoteRepository votes;
    String owner, first, second;
    Long clubId, eventId, voteId;
    LocalDateTime end;

    @BeforeEach
    void setup() {
        if (catalogs.count() == 0) {
            seedFeatureCatalogs(catalogs);
        }

        String id = UUID.randomUUID().toString();

        owner = "qr-o-" + id;
        first = "qr-a-" + id;
        second = "qr-b-" + id;
        clubId =
                clubs.createClub(
                                owner,
                                "운영자",
                                new CreateClubRequest(
                                        "QR 알림 검증", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        enable("SCHEDULE_MANAGE", "ATTENDANCE", "POLL");
        member(first);
        member(second);
        eventId =
                schedules
                        .createScheduleEvent(
                                clubId,
                                owner,
                                eventRequest(LocalDate.now(ZoneId.of("Asia/Seoul")), 1))
                        .eventId();
        end = LocalDateTime.now(ZoneId.of("Asia/Seoul")).plusDays(1).withSecond(0).withNano(0);
        voteId = schedules.createScheduleVote(clubId, owner, voteRequest(end)).voteId();
    }

    void enable(String... keys) {
        features.updateClubFeatures(clubId, owner, new UpdateClubFeaturesRequest(List.of(keys)));
    }

    void member(String key) {
        Long id = profiles.resolveProfileId(key, "회원");
        var m =
                members.save(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(id)
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        clubProfiles.save(
                ClubProfile.builder().clubMemberId(m.getClubMemberId()).displayName("회원").build());
    }

    Long profile(String key) {
        return profiles.resolveProfileId(key, "회원");
    }

    Long clubProfile(String key) {
        return clubProfiles
                .findByClubMemberId(
                        members.findByClubIdAndProfileId(clubId, profile(key))
                                .orElseThrow()
                                .getClubMemberId())
                .orElseThrow()
                .getClubProfileId();
    }

    void dormant(String key) {
        var m = members.findByClubIdAndProfileId(clubId, profile(key)).orElseThrow();

        m.updateMembershipStatus("DORMANT");
        members.save(m);
    }

    UpsertScheduleEventRequest eventRequest(LocalDate date, Integer limit) {
        return new UpsertScheduleEventRequest(
                "현장 일정",
                date.toString(),
                null,
                null,
                null,
                limit,
                "체육관",
                "",
                true,
                false,
                null,
                false,
                false,
                false,
                false,
                false);
    }

    UpsertScheduleVoteRequest voteRequest(LocalDateTime until) {
        return new UpsertScheduleVoteRequest(
                "선택 투표",
                LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(1).toString(),
                until.toLocalDate().toString(),
                "00:00",
                until.toLocalTime().toString(),
                List.of("첫째", "둘째"),
                false,
                false,
                false,
                false);
    }

    void going(String key) {
        schedules.updateScheduleEventParticipation(
                clubId, eventId, key, new UpdateScheduleEventParticipationRequest("GOING"));
    }

    AttendanceQrDtos.TokenRequest token() {
        return new AttendanceQrDtos.TokenRequest(qr.issue(clubId, eventId, owner).token());
    }

    ClubEventParticipant participant(String key) {
        return participants.findByEventIdAndClubProfileId(eventId, clubProfile(key)).orElseThrow();
    }

    void configure(boolean enabled, int minutes, long revision) {
        reminders.configure(
                clubId, voteId, owner, new VoteReminderDtos.Configure(enabled, minutes, revision));
    }

    Clock at(LocalDateTime time) {
        var zone = ZoneId.of("Asia/Seoul");

        return Clock.fixed(time.atZone(zone).toInstant(), zone);
    }

    void dispatch() {
        reminders.dispatch(clubId, voteId, at(end.minusMinutes(5)));
    }

    List<ClubNotification> sent() {
        return notifications.findAll().stream()
                .filter(
                        n ->
                                clubId.equals(n.getClubId())
                                        && "POLL_DEADLINE_REMINDER".equals(n.getNotificationType()))
                .toList();
    }

    void select(String who) {
        Long option =
                schedules
                        .getScheduleVoteDetail(clubId, voteId, who)
                        .options()
                        .getFirst()
                        .voteOptionId();

        schedules.submitScheduleVoteSelection(
                clubId, voteId, who, new SubmitScheduleVoteSelectionRequest(option));
    }

    @Test
    void qr_confirmedMember_checksInToExistingLedger() {
        going(first);
        qr.checkIn(clubId, eventId, first, token());

        assertThat(participant(first).getAttendanceStatus()).isEqualTo("PRESENT");
    }

    @Test
    void qr_repeatedConfirmation_preservesFirstTimestamp() {
        going(first);

        var t = token();

        qr.checkIn(clubId, eventId, first, t);

        var before = participant(first).getCheckedInAt();

        qr.checkIn(clubId, eventId, first, t);

        assertThat(participant(first).getCheckedInAt()).isEqualTo(before);
    }

    @Test
    void qr_verifier_isIssuingOperator() {
        going(first);
        qr.checkIn(clubId, eventId, first, token());

        assertThat(participant(first).getVerifiedByClubProfileId()).isEqualTo(clubProfile(owner));
    }

    @Test
    void qr_preview_doesNotMarkAttendance() {
        going(first);
        qr.preview(clubId, eventId, first, token());

        assertThat(participant(first).getAttendanceStatus()).isNull();
    }

    @Test
    void qr_onlyHashIsStored_andStatusNeverReturnsToken() {
        var issued = qr.issue(clubId, eventId, owner);

        assertThat(
                        List.of(
                                sessions.findById(eventId)
                                        .orElseThrow()
                                        .getTokenHash()
                                        .equals(issued.token()),
                                qr.status(clubId, eventId, owner).token() != null))
                .containsOnly(false);
    }

    @Test
    void qr_expiry_roundTripsExactly() {
        var issued = qr.issue(clubId, eventId, owner);

        assertThat(qr.status(clubId, eventId, owner).expiresAt()).isEqualTo(issued.expiresAt());
    }

    @Test
    void qr_member_cannotIssue() {
        assertThatThrownBy(() -> qr.issue(clubId, eventId, first)).hasMessageContaining("권한");
    }

    @Test
    void qr_notRegistered_cannotCheckIn() {
        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, token()))
                .hasMessageContaining("확정");
    }

    @Test
    void qr_waitlisted_cannotBypassCapacity() {
        going(owner);
        going(first);

        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, token()))
                .hasMessageContaining("대기");
    }

    @Test
    void qr_manualAbsent_isNotOverwritten() {
        going(first);
        attendance.updateEventAttendance(
                clubId,
                eventId,
                clubProfile(first),
                owner,
                new UpdateScheduleEventAttendanceRequest("ABSENT", "확인"));

        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, token()))
                .hasMessageContaining("변경할 수 없습니다");
    }

    @Test
    void qr_manualLate_isPreserved() {
        going(first);
        attendance.updateEventAttendance(
                clubId,
                eventId,
                clubProfile(first),
                owner,
                new UpdateScheduleEventAttendanceRequest("LATE", "지각"));
        qr.checkIn(clubId, eventId, first, token());

        assertThat(participant(first).getAttendanceStatus()).isEqualTo("LATE");
    }

    @Test
    void qr_regeneration_invalidatesOldToken() {
        going(first);

        var old = token();

        token();

        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, old))
                .hasMessageContaining("만료");
    }

    @Test
    void qr_revocation_invalidatesToken() {
        going(first);

        var t = token();

        qr.revoke(clubId, eventId, owner);

        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, t)).hasMessageContaining("만료");
    }

    @Test
    void qr_expiredToken_rejected() {
        going(first);

        var t = token();
        var s = sessions.findById(eventId).orElseThrow();

        s.revoke(LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusSeconds(1));
        sessions.save(s);

        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, t)).hasMessageContaining("만료");
    }

    @Test
    void qr_featureOff_rejected() {
        going(first);

        var t = token();

        enable("SCHEDULE_MANAGE", "POLL");

        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, t))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void qr_issuerDormant_rejected() {
        going(first);

        var t = token();

        dormant(owner);

        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, t)).hasMessageContaining("만료");
    }

    @Test
    void qr_memberDormant_rejected() {
        going(first);

        var t = token();

        dormant(first);

        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, t))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void qr_tomorrowEvent_cannotIssue() {
        eventId =
                schedules
                        .createScheduleEvent(
                                clubId,
                                owner,
                                eventRequest(
                                        LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1), null))
                        .eventId();

        assertThatThrownBy(() -> token()).hasMessageContaining("진행 날짜");
    }

    @Test
    void qr_deletedEvent_deletesSession() {
        token();
        schedules.deleteScheduleEvent(clubId, eventId, owner);

        assertThat(sessions.existsById(eventId)).isFalse();
    }

    @Test
    void qr_differentEvent_rejected() {
        going(first);

        var t = token();

        eventId =
                schedules
                        .createScheduleEvent(
                                clubId,
                                owner,
                                eventRequest(LocalDate.now(ZoneId.of("Asia/Seoul")), null))
                        .eventId();
        going(first);

        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, t)).hasMessageContaining("만료");
    }

    @Test
    void reminder_defaultDisabled_sendsNothing() {
        dispatch();

        assertThat(sent()).isEmpty();
    }

    @Test
    void reminder_onlyPollEnabled_worksIndependently() {
        enable("POLL");
        configure(true, 10, 0);
        dispatch();

        assertThat(sent()).hasSize(3);
    }

    @Test
    void reminder_beforeDue_sendsNothing() {
        configure(true, 10, 0);
        reminders.dispatch(clubId, voteId, at(end.minusMinutes(11)));

        assertThat(sent()).isEmpty();
    }

    @Test
    void reminder_atDeadline_sendsNothing() {
        configure(true, 10, 0);
        reminders.dispatch(clubId, voteId, at(end));

        assertThat(sent()).isEmpty();
    }

    @Test
    void reminder_closedVote_sendsNothing() {
        configure(true, 10, 0);
        schedules.closeScheduleVote(clubId, voteId, owner);
        dispatch();

        assertThat(sent()).isEmpty();
    }

    @Test
    void reminder_featureOff_sendsNothing() {
        configure(true, 10, 0);
        enable("SCHEDULE_MANAGE", "ATTENDANCE");
        dispatch();

        assertThat(sent()).isEmpty();
    }

    @Test
    void reminder_answeredAndDormantMembers_excluded() {
        configure(true, 10, 0);
        select(first);
        dormant(second);
        dispatch();

        assertThat(sent().stream().map(ClubNotification::getProfileId))
                .containsExactly(profile(owner));
    }

    @Test
    void reminder_optedOutMembers_excluded() {
        configure(true, 10, 0);
        preferences.update(first, null, false);
        preferences.update(second, clubId, false);
        dispatch();

        assertThat(sent().stream().map(ClubNotification::getProfileId))
                .containsExactly(profile(owner));
    }

    @Test
    void reminder_repeatDispatch_isIdempotent() {
        configure(true, 10, 0);
        dispatch();
        dispatch();

        assertThat(sent()).hasSize(3);
    }

    @Test
    void reminder_toggleAndLeadChange_doesNotResendSameDeadline() {
        configure(true, 10, 0);
        dispatch();
        configure(false, 60, 1);
        configure(true, 60, 2);
        dispatch();

        assertThat(sent()).hasSize(3);
    }

    @Test
    void reminder_changedDeadline_allowsNewReminder() {
        configure(true, 10, 0);
        dispatch();
        end = end.plusHours(1);
        schedules.updateScheduleVote(clubId, voteId, owner, voteRequest(end));
        dispatch();

        assertThat(sent()).hasSize(6);
    }

    @Test
    void reminder_member_cannotConfigure() {
        assertThatThrownBy(
                        () ->
                                reminders.configure(
                                        clubId,
                                        voteId,
                                        first,
                                        new VoteReminderDtos.Configure(true, 10, 0L)))
                .hasMessageContaining("권한");
    }

    @Test
    void reminder_invalidLead_rejected() {
        assertThatThrownBy(() -> configure(true, 11, 0)).hasMessageContaining("시점");
    }

    @Test
    void reminder_staleRevision_rejected() {
        configure(true, 10, 0);

        assertThatThrownBy(() -> configure(false, 60, 0)).hasMessageContaining("변경");
    }

    @Test
    void reminder_sameRetry_isIdempotent() {
        configure(true, 10, 0);
        configure(true, 10, 0);

        assertThat(reminders.get(clubId, voteId, owner).revision()).isEqualTo(1);
    }

    @Test
    void reminder_revisionBeyondBoxedLongCache_isAccepted() {
        var s =
                ScheduleVoteReminder.builder()
                        .voteId(voteId)
                        .enabled(false)
                        .minutesBefore(60)
                        .revision(128L)
                        .afterProfileId(0L)
                        .build();

        settings.save(s);
        configure(true, 10, 128);

        assertThat(reminders.get(clubId, voteId, owner).revision()).isEqualTo(129);
    }

    @Test
    void reminder_deletedVote_deletesSetting() {
        configure(true, 10, 0);
        schedules.deleteScheduleVote(clubId, voteId, owner);

        assertThat(settings.existsById(voteId)).isFalse();
    }

    @Test
    void reminder_concurrentWorkers_doNotDuplicate() throws Exception {
        configure(true, 10, 0);

        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            var a =
                    pool.submit(
                            () -> {
                                gate.await();
                                dispatch();

                                return true;
                            });
            var b =
                    pool.submit(
                            () -> {
                                gate.await();
                                dispatch();

                                return true;
                            });

            gate.countDown();
            a.get(15, TimeUnit.SECONDS);
            b.get(15, TimeUnit.SECONDS);
        }

        assertThat(sent()).hasSize(3);
    }

    @Test
    void reminder_dateOnlyDeadline_doesNotResetCursorAfterReload() {
        var r = voteRequest(end);

        schedules.updateScheduleVote(
                clubId,
                voteId,
                owner,
                new UpsertScheduleVoteRequest(
                        r.title(),
                        r.voteStartDate(),
                        r.voteEndDate(),
                        null,
                        null,
                        r.optionLabels(),
                        false,
                        false,
                        false,
                        false));
        configure(true, 60, 0);

        LocalDateTime due = end.toLocalDate().atTime(23, 30);

        reminders.dispatch(clubId, voteId, at(due));

        var completed = settings.findById(voteId).orElseThrow().getCompletedAt();

        reminders.dispatch(clubId, voteId, at(due.plusMinutes(1)));

        assertThat(settings.findById(voteId).orElseThrow().getCompletedAt()).isEqualTo(completed);
    }

    @Test
    void qr_issuerRoleRevoked_rejected() {
        going(first);

        var t = token();
        var m = members.findByClubIdAndProfileId(clubId, profile(owner)).orElseThrow();

        m.updateRoleCode("MEMBER");
        members.save(m);

        assertThatThrownBy(() -> qr.checkIn(clubId, eventId, first, t)).hasMessageContaining("만료");
    }

    @Test
    void reminder_moreThanOneBatch_resumesWithoutDuplicates() {
        for (int i = 0; i < 99; i++) {
            member("batch-" + UUID.randomUUID());
        }

        configure(true, 10, 0);
        dispatch();
        dispatch();
        dispatch();

        assertThat(sent()).hasSize(102);
    }

    @Test
    void qr_concurrentConfirmation_hasOneAttendanceRecord() throws Exception {
        going(first);

        var t = token();

        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            var a =
                    pool.submit(
                            () -> {
                                gate.await();

                                return qr.checkIn(clubId, eventId, first, t);
                            });
            var b =
                    pool.submit(
                            () -> {
                                gate.await();

                                return qr.checkIn(clubId, eventId, first, t);
                            });

            gate.countDown();
            a.get(15, TimeUnit.SECONDS);
            b.get(15, TimeUnit.SECONDS);
        }

        assertThat(participants.findByEventIdIn(List.of(eventId))).hasSize(1);
    }

    @Test
    void reminder_concurrentResponse_completesWithoutDuplicateRecipients() throws Exception {
        configure(true, 10, 0);

        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            var response =
                    pool.submit(
                            () -> {
                                gate.await();
                                select(first);

                                return true;
                            });
            var reminder =
                    pool.submit(
                            () -> {
                                gate.await();
                                dispatch();

                                return true;
                            });

            gate.countDown();
            response.get(15, TimeUnit.SECONDS);
            reminder.get(15, TimeUnit.SECONDS);
        }

        dispatch();

        assertThat(sent().stream().map(ClubNotification::getProfileId)).doesNotHaveDuplicates();
    }
}
