package semo.back.service.feature.schedule.biz;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;
import semo.back.service.feature.profile.biz.RecordPersonalAchievements;
import semo.back.service.feature.schedule.biz.policy.ClubSchedulePermissionService;
import semo.back.service.feature.schedule.vo.AttendanceQrDtos;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubAttendanceQrService {
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubSchedulePermissionService permissions;
    private final ClubScheduleWaitlistService waitlist;
    private final ClubScheduleEventRepository events;
    private final ScheduleAttendanceQrRepository sessions;
    private final ClubEventParticipantRepository participants;
    private final ClubProfileRepository profiles;
    private final ClubMemberRepository members;
    private final ProfileUserRepository users;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public AttendanceQrDtos.Session status(Long clubId, Long eventId, String userKey) {
        var a = access(clubId, userKey);

        manage(a);

        event(clubId, eventId);

        return sessions.findById(eventId)
                .map(
                        s ->
                                new AttendanceQrDtos.Session(
                                        null,
                                        iso(s.getExpiresAt()),
                                        s.getExpiresAt().isAfter(now())))
                .orElse(new AttendanceQrDtos.Session(null, null, false));
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public AttendanceQrDtos.Session issue(Long clubId, Long eventId, String userKey) {
        var a = access(clubId, userKey);

        manage(a);

        var e = waitlist.lock(clubId, eventId);

        usable(e);

        byte[] bytes = new byte[32];

        RANDOM.nextBytes(bytes);

        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var expires = now().plusMinutes(5).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        var s =
                sessions.findById(eventId)
                        .orElseGet(() -> ScheduleAttendanceQr.builder().eventId(eventId).build());

        s.issue(hash(token), a.clubProfile().getClubProfileId(), expires);
        sessions.saveAndFlush(s);

        return new AttendanceQrDtos.Session(token, iso(expires), true);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public void revoke(Long clubId, Long eventId, String userKey) {
        var a = access(clubId, userKey);

        manage(a);
        waitlist.lock(clubId, eventId);
        sessions.findById(eventId).ifPresent(s -> s.revoke(now()));
    }

    public AttendanceQrDtos.CheckIn preview(
            Long clubId, Long eventId, String userKey, AttendanceQrDtos.TokenRequest request) {
        var a = access(clubId, userKey);
        var e = event(clubId, eventId);

        validate(e, a, request);

        var p = participant(eventId, a.clubProfile().getClubProfileId());

        return response(e, a, p);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordPersonalAchievements(
            value = {Metric.ATTENDANCE, Metric.ACTIVE_MONTHS},
            scope = RecordPersonalAchievements.Scope.ACTOR)
    public AttendanceQrDtos.CheckIn checkIn(
            Long clubId, Long eventId, String userKey, AttendanceQrDtos.TokenRequest request) {
        var a = access(clubId, userKey);
        var e = waitlist.lock(clubId, eventId);
        var session = validate(e, a, request);
        var p = participant(eventId, a.clubProfile().getClubProfileId());

        if (p.getAttendanceStatus() == null) {
            p.checkInByQr(now(), session.getIssuerProfileId());
            participants.flush();
        } else if (!Set.of("PRESENT", "LATE").contains(p.getAttendanceStatus())) {
            throw new SemoException.ConflictException(
                    "운영자가 기록한 출석 상태는 QR로 변경할 수 없습니다. 운영자에게 확인해주세요.");
        }

        return response(e, a, p);
    }

    private AttendanceQrDtos.CheckIn response(
            ClubScheduleEvent e, ClubAccessResolver.ClubAccess a, ClubEventParticipant p) {
        return new AttendanceQrDtos.CheckIn(
                e.getEventId(),
                e.getTitle(),
                a.clubProfile().getDisplayName(),
                p.getAttendanceStatus(),
                p.getCheckedInAt() == null ? null : iso(p.getCheckedInAt()),
                p.getAttendanceStatus() == null);
    }

    private ClubEventParticipant participant(Long eventId, Long profileId) {
        var p =
                participants
                        .findByEventIdAndClubProfileId(eventId, profileId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ConflictException(
                                                "참석이 확정된 회원만 QR 출석을 확인할 수 있습니다."));

        if (!"GOING".equals(p.getParticipationStatus())) {
            throw new SemoException.ConflictException("참석 대기·불참 상태에서는 QR 출석을 확인할 수 없습니다.");
        }

        return p;
    }

    private ScheduleAttendanceQr validate(
            ClubScheduleEvent e, ClubAccessResolver.ClubAccess a, AttendanceQrDtos.TokenRequest r) {
        usable(e);

        if (r == null || r.token() == null || !r.token().matches("[A-Za-z0-9_-]{43}")) {
            throw invalid();
        }

        var session = sessions.findById(e.getEventId()).orElseThrow(this::invalid);

        if (!session.getExpiresAt().isAfter(now())
                || !MessageDigest.isEqual(
                        hash(r.token()).getBytes(StandardCharsets.US_ASCII),
                        session.getTokenHash().getBytes(StandardCharsets.US_ASCII))) {
            throw invalid();
        }

        var issuer = profiles.findById(session.getIssuerProfileId()).orElseThrow(this::invalid);
        var member = members.findById(issuer.getClubMemberId()).orElseThrow(this::invalid);

        if (!member.getClubId().equals(e.getClubId())
                || !"ACTIVE".equals(member.getMembershipStatus())) {
            throw invalid();
        }

        var user = users.findById(member.getProfileId()).orElseThrow(this::invalid);

        if (!permissions.canManageAttendance(
                new ClubAccessResolver.ClubAccess(a.club(), member, issuer, user))) {
            throw invalid();
        }

        return session;
    }

    private void usable(ClubScheduleEvent e) {
        LocalDate today = now().toLocalDate();
        LocalDate end =
                e.getEndAt() == null ? e.getStartAt().toLocalDate() : e.getEndAt().toLocalDate();

        if (!e.isParticipationEnabled()
                || "CANCELLED".equals(e.getEventStatus())
                || today.isBefore(e.getStartAt().toLocalDate())
                || today.isAfter(end)) {
            throw new SemoException.ConflictException("QR 출석은 참석 응답을 사용하는 일정의 진행 날짜에만 가능합니다.");
        }
    }

    private ClubAccessResolver.ClubAccess access(Long clubId, String key) {
        var a = accessResolver.requireActiveMember(clubId, key);

        features.requireFeatureEnabled(clubId, "SCHEDULE_MANAGE", "일정");
        features.requireFeatureEnabled(clubId, "ATTENDANCE", "출석");

        return a;
    }

    private void manage(ClubAccessResolver.ClubAccess a) {
        if (!permissions.canManageAttendance(a)) {
            throw new SemoException.ForbiddenException("출석 관리 권한이 필요합니다.");
        }
    }

    private ClubScheduleEvent event(Long clubId, Long id) {
        return events.findByEventIdAndClubId(id, clubId)
                .orElseThrow(() -> new SemoException.ResourceNotFoundException("일정", "id", id));
    }

    private SemoException.ValidationException invalid() {
        return new SemoException.ValidationException("만료되었거나 사용할 수 없는 QR입니다. 현장의 새 QR을 스캔해주세요.");
    }

    private LocalDateTime now() {
        return LocalDateTime.now(SEOUL);
    }

    private String iso(LocalDateTime value) {
        return value.atZone(SEOUL).toInstant().toString();
    }

    private String hash(String token) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
