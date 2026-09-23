package semo.back.service.feature.guest.biz;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.guest.vo.GuestDtos.*;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.*;

import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubGuestService {
    public static final String FEATURE = "GUEST_VISIT";
    private static final Set<String> LIVE = Set.of("PENDING", "APPROVED", "WAITLISTED");
    private static final Set<String> STATES =
            Set.of(
                    "ALL",
                    "PENDING",
                    "APPROVED",
                    "ATTENDED",
                    "NO_SHOW",
                    "REJECTED",
                    "CANCELLED",
                    "WAITLISTED",
                    "SESSION_CANCELLED");

    @jakarta.persistence.PersistenceContext(unitName = "pubEntityManager")
    private jakarta.persistence.EntityManager entityManager;

    private final GuestApplicationRepository applications;
    private final ClubScheduleEventRepository events;
    private final GuestSessionRepository legacySessions;
    private final GuestAuditRepository audits;
    private final GuestSettingRepository settings;
    private final GuestDiscoveryRepository discovery;
    private final ClubRepository clubs;
    private final ProfileUserRepository profiles;
    private final ClubMemberRepository members;
    private final ClubAccessResolver access;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubFeatureService features;
    private final ClubNotificationPublisher notifications;

    /**
     * 게스트 신청 기능을 사용하는 공개 모임과 기존 활동 안내를 찾는다.
     *
     * 처리 규칙: 개인 신청과 과거 체험 회차는 공개 탐색 결과에 포함하지 않는다.
     */
    public Page<ClubInfo> discover(String key, Long clubId, String query, int page) {
        var actor = profile(key);
        var rows = discovery.discover(clubId, text(query, 100, false), page(page));

        return new Page<>(
                rows.stream().map(c -> clubInfo(c, actor)).toList(), page, rows.hasNext());
    }

    public ClubInfo clubInfo(Long clubId, String key) {
        var p = profile(key);
        var c = enabled(clubId);

        if (!"PUBLIC".equals(c.getVisibilityStatus()) && !activeMember(clubId, p.getProfileId())) {
            throw missing(clubId);
        }

        return clubInfo(c, p);
    }

    public Home home(Long clubId, String key, boolean admin, String status, int page) {
        var p = profile(key);

        memberAccess(clubId, key, admin, false);

        state(status);

        var rows = applications.list(clubId, p.getProfileId(), admin, status, page(page));

        return new Home(
                clubInfo(enabled(clubId), p),
                new Page<>(
                        rows.stream().map(a -> view(a, p, admin)).toList(), page, rows.hasNext()),
                admin && canManage(clubId, key));
    }

    public Page<Application> mine(String key, int page) {
        var p = profile(key);
        var rows = applications.findOwned(p.getProfileId(), page(page));

        return new Page<>(rows.stream().map(a -> view(a, p, false)).toList(), page, rows.hasNext());
    }

    public Application detail(Long clubId, Long id, String key, boolean admin, boolean member) {
        var p = profile(key);
        var a = application(clubId, id);

        if (admin) {
            memberAccess(clubId, key, true, false);
        } else if (member) {
            memberAccess(clubId, key, false, false);

            if (!p.getProfileId().equals(a.getSubmittedByProfileId())) {
                throw forbidden();
            }
        } else if (!owns(a, p)) {
            throw forbidden();
        }

        return view(a, p, admin);
    }

    /**
     * 게스트 신청이 허용된 기존 일정의 제목과 시간만 제공한다.
     *
     * 처리 규칙: 모임 공개 여부와 기능 활성화를 검사하며 장소·회원·본문은 응답하지 않는다.
     */
    public Page<ScheduleOption> schedules(Long clubId, String key, int page) {
        clubInfo(clubId, key);

        if (!features.isFeatureEnabled(clubId, "SCHEDULE_MANAGE")) {
            return new Page<>(List.of(), page, false);
        }

        var rows = events.findGuestOptions(clubId, now(), now().plusYears(1), page(page));

        return new Page<>(
                rows.stream()
                        .map(
                                e ->
                                        new ScheduleOption(
                                                e.getEventId(),
                                                e.getTitle(),
                                                e.getStartAt(),
                                                e.getEndAt()))
                        .toList(),
                page,
                rows.hasNext());
    }

    public Page<Candidate> candidates(Long clubId, String key, String query, int page) {
        memberAccess(clubId, key, false, false);

        if (!policy(clubId).memberInvites()) {
            throw forbidden();
        }

        String q = text(query, 100, true);

        if (q.length() < 2) {
            throw invalid("이름을 두 글자 이상 입력해주세요.");
        }

        var rows = profiles.findGuestCandidates(clubId, q, page(page));

        return new Page<>(
                rows.stream()
                        .map(
                                p ->
                                        new Candidate(
                                                p.getProfileId(),
                                                p.getDisplayName(),
                                                p.getProfileColor()))
                        .toList(),
                page,
                rows.hasNext());
    }

    /**
     * 본인 또는 현재 모임 회원이 게스트의 희망 날짜·시간을 신청한다.
     *
     * 처리 규칙: 별도 회차를 생성하지 않으며 운영자도 대신 신청하면 승인 대기로 접수한다. 동일 요청 재전송과 대상자 중복을 모임 잠금 안에서 확인한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public Application apply(Long clubId, String key, Input in, boolean onBehalf) {
        lock(clubId);

        var club = enabled(clubId);
        var actor = profile(key);
        ProfileUser target = actor;
        boolean external = onBehalf && in.profileId() == null;
        String externalName = text(in.guestName(), 100, external);
        String contact = text(in.guestContact(), 100, false);

        if (!external && (!externalName.isBlank() || !contact.isBlank())) {
            throw invalid("앱 사용자 선택과 직접 입력을 함께 사용할 수 없습니다.");
        }

        if (onBehalf) {
            memberAccess(clubId, key, false, false);

            if (!policy(clubId).memberInvites()) {
                throw forbidden();
            }

            target =
                    external
                            ? null
                            : profiles.findById(in.profileId())
                                    .orElseThrow(() -> missing(in.profileId()));
        } else if (!"PUBLIC".equals(club.getVisibilityStatus()) || in.profileId() != null) {
            throw forbidden();
        }

        if (target != null) {
            requireGuest(clubId, target);
        }

        Long targetId = target == null ? null : target.getProfileId();
        String targetName =
                target == null ? externalName : text(target.getDisplayName(), 100, true);

        try {
            UUID.fromString(in.requestKey());
        } catch (RuntimeException e) {
            throw invalid("신청 식별자가 올바르지 않습니다.");
        }

        var message = text(in.message(), 1000, false);
        var old = applications.findByClubIdAndRequestKey(clubId, in.requestKey()).orElse(null);

        if (old != null) {
            if (!actor.getProfileId().equals(old.getSubmittedByProfileId())
                    || !Objects.equals(targetId, old.getProfileId())
                    || (external
                            && (!targetName.equals(old.getDisplayName())
                                    || !contact.equals(old.getGuestContact())))
                    || !Objects.equals(in.eventId(), old.getEventId())
                    || (in.eventId() == null
                            && (!Objects.equals(in.startsAt(), old.getStartsAt())
                                    || !Objects.equals(in.endsAt(), old.getEndsAt())))
                    || !message.equals(old.getMessage())) {
                throw conflict("다른 내용에 사용한 신청 식별자입니다.");
            }

            return view(old, actor, false);
        }

        ClubScheduleEvent event = null;
        LocalDateTime start = in.startsAt(), end = in.endsAt();

        if (in.eventId() != null) {
            features.requireFeatureEnabled(clubId, "SCHEDULE_MANAGE", "일정");
            event =
                    events.findForUpdate(in.eventId(), clubId)
                            .filter(this::availableEvent)
                            .orElseThrow(() -> conflict("게스트 신청할 수 없는 일정입니다. 목록을 다시 확인해주세요."));
            start = event.getStartAt();
            end = event.getEndAt();
        }

        if (start == null
                || !start.isAfter(now())
                || start.isAfter(now().plusYears(1))
                || (event == null
                        && (end == null || !end.isAfter(start) || end.isAfter(start.plusDays(7))))
                || (event != null && end != null && end.isBefore(start))) {
            throw invalid("희망 시간은 현재 이후 1년 이내, 종료는 시작 이후 7일 이내로 입력해주세요.");
        }

        if (targetId != null) {
            limit(clubId, targetId);
        }

        var same =
                external
                        ? applications.findExternalDuplicates(
                                clubId, actor.getProfileId(), targetName, contact, start)
                        : applications.findByClubIdAndProfileIdAndStartsAt(clubId, targetId, start);

        if (same.stream()
                .anyMatch(
                        a ->
                                (onBehalf && !external)
                                        || LIVE.contains(a.getStatusCode())
                                        || "ATTENDED".equals(a.getStatusCode()))) {
            throw conflict("같은 날짜·시간에 신청한 기록이 있습니다. 신청 목록에서 확인해주세요.");
        }
        if (applications.countByClubIdAndSubmittedByProfileIdAndStatusCode(
                        clubId, actor.getProfileId(), "PENDING")
                >= 20) {
            throw conflict("이 모임에 제출한 승인 대기는 최대 20건입니다.");
        }

        var a =
                applications.saveAndFlush(
                        GuestApplication.builder()
                                .clubId(clubId)
                                .profileId(targetId)
                                .guestContact(external ? contact : null)
                                .requestKey(in.requestKey())
                                .startsAt(start)
                                .endsAt(end)
                                .eventId(in.eventId())
                                .eventTitle(event == null ? null : event.getTitle())
                                .displayName(targetName)
                                .message(message)
                                .statusCode("PENDING")
                                .submittedAt(now())
                                .submittedByProfileId(actor.getProfileId())
                                .submittedByName(text(actor.getDisplayName(), 100, true))
                                .inviterProfileId(onBehalf ? actor.getProfileId() : null)
                                .reviewReason("")
                                .revision(1L)
                                .build());

        audit(
                a,
                actor,
                onBehalf ? "MEMBER_APPLIED" : "APPLIED",
                onBehalf ? targetName + " 님을 대신 신청: " + message : message);

        if (onBehalf && !external) {
            notify(
                    a,
                    actor.getDisplayName() + " 님이 게스트 참여를 대신 신청했습니다. 내 게스트 신청에서 확인하거나 취소할 수 있습니다.",
                    "MEMBER_APPLIED");
        }

        for (var operator :
                members.findByClubIdAndMembershipStatusOrderByJoinedAtAscClubMemberIdAsc(
                        clubId, "ACTIVE")) {
            if (Set.of("OWNER", "ADMIN").contains(operator.getRoleCode())) {
                notifications.notifyProfile(
                        operator.getProfileId(),
                        new NotificationCommand(
                                clubId,
                                "GUEST_APPLICATION_RECEIVED",
                                "새 게스트 신청",
                                "희망 날짜·시간과 신청자를 확인해주세요.",
                                "GUEST_APPLICATION",
                                a.getApplicationId(),
                                "/clubs/" + clubId + "/admin/more/guests/" + a.getApplicationId(),
                                "guest-apply:" + a.getApplicationId() + ":" + a.getRevision()));
            }
        }

        return view(a, actor, false);
    }

    /**
     * 앱 사용자는 본인이 취소하고 앱 미사용 게스트는 신청한 회원이 시작 전 취소한다.
     *
     * 처리 규칙: 신청 기록을 삭제하지 않으며 앱 사용자의 승인된 요청을 다른 회원이 취소할 수 없다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public Application cancel(Long clubId, Long id, String key, Command in, boolean withdraw) {
        lock(clubId);

        var actor = profile(key);
        var a = application(clubId, id);

        lockLinkedSchedule(a);

        revision(a.getRevision(), in.revision());

        if (withdraw) {
            memberAccess(clubId, key, false, false);

            if (!actor.getProfileId().equals(a.getSubmittedByProfileId())
                    || !isMemberSubmitted(a)) {
                throw forbidden();
            }
            if (a.getProfileId() != null && !"PENDING".equals(a.getStatusCode())) {
                throw conflict("앱 사용자 신청은 승인 대기에서만 철회할 수 있습니다.");
            }
        } else if (!owns(a, actor)) {
            throw forbidden();
        }

        if (!LIVE.contains(a.getStatusCode()) || !starts(a).isAfter(now()) && !scheduleChanged(a)) {
            throw conflict("시작 전 신청만 취소할 수 있습니다.");
        }

        change(
                a,
                actor,
                "CANCELLED",
                (withdraw ? "대신 신청한 회원이 철회했습니다. " : "") + text(in.reason(), 1000, false));

        return view(a, actor, false);
    }

    /**
     * 제출된 희망 날짜·시간을 검토해 승인 또는 거절로 신청을 마무리한다.
     *
     * 처리 규칙: 회차와 정원·자동 대기는 만들지 않는다. 앱 사용자는 승인 시 회원 여부와 승인 횟수 한도를 재검사한다. 앱 미사용 게스트의 실제 신원·방문 횟수는 운영자가 확인한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "게스트 참여")
    public Application review(Long clubId, Long id, String key, String action, Command in) {
        lock(clubId);
        memberAccess(clubId, key, true, true);

        var actor = profile(key);
        var a = application(clubId, id);

        lockLinkedSchedule(a);

        revision(a.getRevision(), in.revision());

        String reason = text(in.reason(), 1000, "reject".equals(action));

        switch (action) {
            case "approve" -> {
                if (!Set.of("PENDING", "WAITLISTED").contains(a.getStatusCode())
                        || !starts(a).isAfter(now())) {
                    throw conflict("시작 전 승인 대기 신청만 승인할 수 있습니다.");
                }

                if (a.getProfileId() != null) {
                    requireGuest(
                            clubId,
                            profiles.findById(a.getProfileId()).orElseThrow(this::forbidden));
                }

                if (scheduleChanged(a)) {
                    throw conflict("연결한 일정이 변경되거나 신청이 중단되었습니다. 기존 요청을 취소하고 다시 신청해주세요.");
                }

                if (a.getProfileId() != null) {
                    limit(clubId, a.getProfileId());
                }

                a.setMeetingGuide(text(in.meetingGuide(), 2000, false));
                change(a, actor, "APPROVED", reason);
            }
            case "reject" -> {
                if (!Set.of("PENDING", "WAITLISTED").contains(a.getStatusCode())
                        || !starts(a).isAfter(now()) && !scheduleChanged(a)) {
                    throw conflict("시작 전 신청만 거절할 수 있습니다.");
                }

                change(a, actor, "REJECTED", reason);
            }
            default -> throw invalid("처리 항목을 확인해주세요.");
        }

        ClubActivityContextHolder.setSource("GUEST_APPLICATION", id, null);

        return view(a, actor, true);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "게스트 참여")
    public Policy policy(Long clubId, String key, Policy input) {
        lock(clubId);
        memberAccess(clubId, key, true, true);

        var old = policy(clubId);

        revision(old.revision(), input.revision());
        if (input.maxVisits() < 1 || input.maxVisits() > 100) {
            throw invalid("앱 계정당 승인 한도는 1~100회입니다.");
        }

        settings.save(
                GuestSetting.builder()
                        .clubId(clubId)
                        .maxVisits(input.maxVisits())
                        .memberInvites(input.memberInvites())
                        .revision(old.revision() + 1)
                        .build());

        var actor = profile(key);

        audits.save(
                GuestAudit.builder()
                        .clubId(clubId)
                        .actorProfileId(actor.getProfileId())
                        .actorName(actor.getDisplayName())
                        .actionCode("POLICY_CHANGED")
                        .detail(
                                "체험 한도 "
                                        + input.maxVisits()
                                        + "회, 회원 대신 신청 "
                                        + input.memberInvites())
                        .build());

        return policy(clubId);
    }

    public Page<Audit> history(Long clubId, Long id, String key, int page) {
        memberAccess(clubId, key, true, false);
        application(clubId, id);

        var rows = audits.findByClubIdAndApplicationIdOrderByAuditIdDesc(clubId, id, page(page));

        return new Page<>(
                rows.stream()
                        .map(
                                a ->
                                        new Audit(
                                                a.getAuditId(),
                                                a.getActorName(),
                                                a.getActionCode(),
                                                a.getDetail(),
                                                a.getCreateDate()))
                        .toList(),
                page,
                rows.hasNext());
    }

    private ClubInfo clubInfo(Club c, ProfileUser p) {
        boolean member = activeMember(c.getClubId(), p.getProfileId());

        return new ClubInfo(
                c.getClubId(),
                c.getName(),
                c.getSummary(),
                c.getRegionLabel(),
                c.getMeetingSchedule(),
                c.getFeeGuide(),
                policy(c.getClubId()),
                "PUBLIC".equals(c.getVisibilityStatus())
                        && members.findByClubIdAndProfileId(c.getClubId(), p.getProfileId())
                                .isEmpty(),
                member && policy(c.getClubId()).memberInvites());
    }

    private Application view(GuestApplication a, ProfileUser actor, boolean admin) {
        var c = clubs.findById(a.getClubId()).orElseThrow(() -> missing(a.getClubId()));
        boolean own = owns(a, actor);
        boolean external = a.getProfileId() == null;
        boolean responsible = external && own && activeMember(a.getClubId(), actor.getProfileId());
        boolean active = c.isActive() && features.isFeatureEnabled(c.getClubId(), FEATURE);
        boolean manage = admin && canManage(c.getClubId(), actor.getUserKey());
        boolean proxy = isMemberSubmitted(a);
        boolean confirmed = Set.of("APPROVED", "ATTENDED", "NO_SHOW").contains(a.getStatusCode());
        var legacy =
                a.getSessionId() == null
                        ? null
                        : legacySessions.findById(a.getSessionId()).orElse(null);
        String guide =
                a.getMeetingGuide() != null
                        ? a.getMeetingGuide()
                        : legacy == null ? null : legacy.getMeetingGuide();

        return new Application(
                a.getApplicationId(),
                a.getClubId(),
                c.getName(),
                a.getDisplayName(),
                a.getMessage(),
                a.getStatusCode(),
                own || admin ? a.getReviewReason() : "",
                proxy,
                a.getSubmittedByName(),
                starts(a),
                a.getEndsAt() != null ? a.getEndsAt() : legacy == null ? null : legacy.getEndsAt(),
                a.getSubmittedAt(),
                active && (admin || own && confirmed && (!external || responsible)) ? guide : null,
                a.getRevision(),
                own
                        && LIVE.contains(a.getStatusCode())
                        && (starts(a).isAfter(now()) || scheduleChanged(a)),
                active
                        && proxy
                        && actor.getProfileId().equals(a.getSubmittedByProfileId())
                        && (external
                                ? LIVE.contains(a.getStatusCode())
                                : "PENDING".equals(a.getStatusCode()))
                        && (starts(a).isAfter(now()) || scheduleChanged(a)),
                manage,
                activeMember(a.getClubId(), a.getProfileId()),
                legacy != null,
                !starts(a).isAfter(now()),
                a.getEventId(),
                a.getEventTitle(),
                scheduleChanged(a),
                external,
                admin || own ? a.getGuestContact() : null);
    }

    /**
     * 연결 일정과 신청의 동시 변경을 직렬화한다.
     *
     * 처리 규칙: 일정 수정과 같은 순서로 일정 행을 먼저 잠근 뒤 신청 버전을 다시 읽는다.
     */
    private void lockLinkedSchedule(GuestApplication a) {
        if (a.getEventId() != null) {
            events.findForUpdate(a.getEventId(), a.getClubId());
            entityManager.refresh(a);
        }
    }

    private boolean availableEvent(ClubScheduleEvent e) {
        return e.isGuestApplicationsEnabled()
                && !"CANCELLED".equals(e.getEventStatus())
                && !"PRIVATE".equals(e.getVisibilityStatus());
    }

    private boolean scheduleChanged(GuestApplication a) {
        if (a.getEventId() == null) {
            return false;
        }

        var e = events.findByEventIdAndClubId(a.getEventId(), a.getClubId()).orElse(null);

        return e == null
                || !availableEvent(e)
                || !Objects.equals(e.getStartAt(), a.getStartsAt())
                || !Objects.equals(e.getEndAt(), a.getEndsAt());
    }

    private LocalDateTime starts(GuestApplication a) {
        return a.getStartsAt() != null
                ? a.getStartsAt()
                : legacySessions
                        .findById(a.getSessionId())
                        .map(GuestSession::getStartsAt)
                        .orElse(a.getSubmittedAt());
    }

    private boolean owns(GuestApplication a, ProfileUser actor) {
        return actor.getProfileId().equals(a.getProfileId())
                || (a.getProfileId() == null
                        && actor.getProfileId().equals(a.getSubmittedByProfileId()));
    }

    private boolean isMemberSubmitted(GuestApplication a) {
        return a.getSubmittedByProfileId() != null
                && !a.getSubmittedByProfileId().equals(a.getProfileId());
    }

    private void change(GuestApplication a, ProfileUser actor, String status, String reason) {
        a.setStatusCode(status);
        a.setReviewReason(reason);
        a.setRevision(a.getRevision() + 1);
        applications.saveAndFlush(a);
        audit(a, actor, status, reason);

        notify(a, "게스트 신청 상태가 변경되었습니다. 내 게스트 신청에서 결과를 확인해주세요.", status);

        if (a.getProfileId() != null
                && isMemberSubmitted(a)
                && activeMember(a.getClubId(), a.getSubmittedByProfileId())) {
            notifications.notifyProfile(
                    a.getSubmittedByProfileId(),
                    new NotificationCommand(
                            a.getClubId(),
                            "GUEST_VISIT_UPDATE",
                            "대신 신청한 게스트 처리 결과",
                            "신청 상태가 변경되었습니다.",
                            "GUEST_APPLICATION",
                            a.getApplicationId(),
                            "/clubs/" + a.getClubId() + "/more/guests/" + a.getApplicationId(),
                            "guest-submitter:" + a.getApplicationId() + ":" + a.getRevision()));
        }
    }

    private void notify(GuestApplication a, String message, String event) {
        notifications.notifyProfile(
                a.getProfileId() == null ? a.getSubmittedByProfileId() : a.getProfileId(),
                new NotificationCommand(
                        a.getClubId(),
                        "GUEST_VISIT_UPDATE",
                        "게스트 참여 안내",
                        message,
                        "GUEST_APPLICATION",
                        a.getApplicationId(),
                        "/guest/requests/" + a.getClubId() + "/" + a.getApplicationId(),
                        "guest:" + a.getApplicationId() + ":" + event + ":" + a.getRevision()));
    }

    private void audit(GuestApplication a, ProfileUser actor, String action, String detail) {
        audits.save(
                GuestAudit.builder()
                        .clubId(a.getClubId())
                        .sessionId(a.getSessionId())
                        .applicationId(a.getApplicationId())
                        .actorProfileId(actor.getProfileId())
                        .actorName(actor.getDisplayName())
                        .actionCode(action)
                        .detail(detail)
                        .build());
    }

    private Policy policy(Long clubId) {
        return settings.findById(clubId)
                .map(s -> new Policy(s.getMaxVisits(), s.isMemberInvites(), s.getRevision()))
                .orElse(new Policy(3, true, 0));
    }

    private void memberAccess(Long clubId, String key, boolean admin, boolean write) {
        var a = access.requireActiveMember(clubId, key);

        enabled(clubId);

        if (admin
                && !(write
                        ? permissions.hasPermission(a, ClubCapability.GUEST_MANAGE)
                        : permissions.hasAnyPermission(
                                a, ClubCapability.GUEST_VIEW, ClubCapability.GUEST_MANAGE))) {
            throw forbidden();
        }
    }

    private boolean canManage(Long clubId, String key) {
        return permissions.hasPermission(
                access.requireActiveMember(clubId, key), ClubCapability.GUEST_MANAGE);
    }

    private Club enabled(Long id) {
        var c = clubs.findById(id).filter(Club::isActive).orElseThrow(() -> missing(id));

        features.requireFeatureEnabled(id, FEATURE, "게스트 참여");

        return c;
    }

    private void lock(Long clubId) {
        clubs.findForUpdate(clubId).orElseThrow(() -> missing(clubId));
    }

    private ProfileUser profile(String key) {
        return profiles.findByUserKey(key)
                .filter(p -> !p.getUserKey().startsWith("withdrawn:"))
                .orElseThrow(() -> new SemoException.UnauthorizedException("기본 프로필을 먼저 만들어주세요."));
    }

    private boolean activeMember(Long clubId, Long profileId) {
        if (profileId == null) {
            return false;
        }

        return members.findByClubIdAndProfileId(clubId, profileId)
                .filter(m -> "ACTIVE".equals(m.getMembershipStatus()))
                .isPresent();
    }

    private void requireGuest(Long clubId, ProfileUser p) {
        if (p.getUserKey().startsWith("withdrawn:")
                || members.findByClubIdAndProfileId(clubId, p.getProfileId()).isPresent()) {
            throw conflict("현재 또는 이전 모임 회원은 가입·복귀 절차를 이용해주세요.");
        }
    }

    private void limit(Long clubId, Long profileId) {
        if (applications.reservedVisits(clubId, profileId) >= policy(clubId).maxVisits()) {
            throw conflict("이 모임의 앱 계정당 승인 한도에 도달했습니다.");
        }
    }

    private GuestApplication application(Long clubId, Long id) {
        return applications.findByApplicationIdAndClubId(id, clubId).orElseThrow(() -> missing(id));
    }

    private PageRequest page(int n) {
        if (n < 0 || n > 10000) {
            throw invalid("페이지 범위를 확인해주세요.");
        }

        return PageRequest.of(n, 20);
    }

    private void state(String value) {
        if (!STATES.contains(value)) {
            throw invalid("신청 상태를 확인해주세요.");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    private String text(String v, int length, boolean required) {
        String s = v == null ? "" : v.trim();

        if (s.length() > length || required && s.isBlank()) {
            throw invalid("입력 내용과 글자 수(" + length + "자)를 확인해주세요.");
        }

        return s;
    }

    private void revision(Long old, Long next) {
        if (!Objects.equals(old, next)) {
            throw conflict("다른 변경이 반영되었습니다. 새로 확인해주세요.");
        }
    }

    private SemoException.ValidationException invalid(String m) {
        return new SemoException.ValidationException(m);
    }

    private SemoException.ConflictException conflict(String m) {
        return new SemoException.ConflictException(m);
    }

    private SemoException.ForbiddenException forbidden() {
        return new SemoException.ForbiddenException("게스트 신청 권한이 없습니다.");
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("게스트 신청", "id", id);
    }
}
