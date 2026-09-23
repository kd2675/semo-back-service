package semo.back.service.feature.volunteerhours.biz;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.feature.profile.biz.RecordPersonalAchievements;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;
import semo.back.service.feature.volunteerhours.vo.VolunteerHoursContracts.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubVolunteerHoursService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter INPUT_TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm")
                    .withResolverStyle(ResolverStyle.STRICT);

    private final ClubRepository clubs;
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final VolunteerTimeClaimRepository claims;
    private final VolunteerTimeEventRepository events;
    private final VolunteerTimeOperationRepository operations;
    private final ClubNotificationPublisher notifications;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager entityManager;

    public Home getHome(
            Long clubId,
            String userKey,
            boolean admin,
            int page,
            String query,
            String status,
            Long claimId) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        PageRequest paging = page(page);
        String search = text(query, 100, false).toLowerCase(Locale.ROOT);
        String filter = text(status, 20, false).toUpperCase(Locale.ROOT);

        if (filter.isEmpty()) {
            filter = admin ? "SUBMITTED" : "ALL";
        }

        if (!Set.of("ALL", "DRAFT", "SUBMITTED", "RETURNED", "APPROVED", "WITHDRAWN", "REVOKED")
                .contains(filter)) {
            throw validation("시간 신청 상태 필터를 확인해주세요.");
        }

        Long scope = admin ? null : id(access);
        List<VolunteerTimeClaim> rows;
        boolean hasMore;

        if (claimId != null) {
            VolunteerTimeClaim row = claim(clubId, claimId);

            if (!admin && !id(access).equals(row.getClubProfileId())) {
                throw notFound("VolunteerTimeClaim", claimId);
            }

            rows = List.of(row);
            hasMore = false;
        } else {
            var feed = claims.findFeed(clubId, scope, filter, search, paging);

            rows = feed.getContent();
            hasMore = feed.hasNext();
        }

        LocalDateTime now = now();
        var sources = latest(rows);
        Set<Long> active = active(clubId, rows);

        return new Home(
                clubId,
                access.club().getName(),
                rights.view(),
                rights.manage(),
                now,
                rows.stream()
                        .map(
                                row ->
                                        toClaim(
                                                row,
                                                access,
                                                rights,
                                                active,
                                                sources.getOrDefault(
                                                        row.getVolunteerTimeClaimId(), List.of())))
                        .toList(),
                hasMore,
                claims.sumApprovedMinutes(clubId, scope),
                admin
                        ? claims.countReviewPending(clubId, id(access))
                        : claims.countOwnPending(clubId, id(access)),
                admin ? claims.countReviewOverdue(clubId, id(access), now.minusDays(7)) : 0);
    }

    public Detail getDetail(
            Long clubId, Long claimId, String userKey, boolean admin, int eventPage) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        VolunteerTimeClaim row = claim(clubId, claimId);

        visible(row, access, rights);

        var history =
                events.findByVolunteerTimeClaimIdOrderByVolunteerTimeEventIdDesc(
                        claimId, page(eventPage));

        return new Detail(
                toClaim(
                        row,
                        access,
                        rights,
                        active(clubId, List.of(row)),
                        latest(List.of(row)).getOrDefault(claimId, List.of())),
                history.stream().map(this::toEvent).toList(),
                history.hasNext(),
                eventPage,
                rights.view(),
                rights.manage(),
                now());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "봉사·활동 시간")
    @RecordPersonalAchievements(value = {Metric.VOLUNTEER_MINUTES})
    public Claim saveClaim(
            Long clubId, Long claimId, String userKey, ClaimRequest body, boolean admin) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        if (admin) {
            requireView(rights);
        }

        if (body == null) {
            throw validation("활동 내용을 입력해주세요.");
        }

        VolunteerTimeClaim row;

        if (claimId == null) {
            if (body.expectedVersion() != null) {
                throw validation("새 초안에는 이전 버전을 입력하지 않습니다.");
            }

            if (body.previousClaimId() != null) {
                VolunteerTimeClaim previous = claim(clubId, body.previousClaimId());

                if (!id(access).equals(previous.getClubProfileId())) {
                    throw notFound("VolunteerTimeClaim", body.previousClaimId());
                }
                requireState(previous.getStatusCode(), Set.of("REVOKED"));
            }

            row =
                    VolunteerTimeClaim.builder()
                            .clubId(clubId)
                            .clubProfileId(id(access))
                            .memberName(name(access))
                            .statusCode("DRAFT")
                            .previousClaimId(body.previousClaimId())
                            .build();
        } else {
            row = claim(clubId, claimId);
            visible(row, access, rights);

            requireOwn(row, access);

            version(body.expectedVersion(), row.getVersion());

            requireState(row.getStatusCode(), Set.of("DRAFT", "RETURNED"));
            if (!Objects.equals(body.previousClaimId(), row.getPreviousClaimId())) {
                throw validation("정정 원본은 변경할 수 없습니다.");
            }

            row.incrementVersion();
        }

        String title = text(body.activityTitle(), 120, true),
                description = text(body.description(), 2000, true),
                evidence = text(body.evidenceText(), 2000, true),
                url = evidenceUrl(body.evidenceUrl());
        LocalDateTime start = dateTime(body.startsAt()), end = dateTime(body.endsAt());
        int net = recorded(start, end, body.breakMinutes());

        row.update(title, description, start, end, body.breakMinutes(), net, evidence, url);
        claims.saveAndFlush(row);
        saveEvent(
                row,
                access,
                null,
                claimId == null ? "CREATE" : "UPDATE",
                claimId == null ? "" : row.getStatusCode(),
                "활동 내용을 저장했습니다.",
                0);
        activity();

        return toClaim(
                row,
                access,
                rights,
                Set.of(id(access)),
                latest(List.of(row)).getOrDefault(row.getVolunteerTimeClaimId(), List.of()));
    }

    /**
     * 봉사시간의 제출·인정·보완·취소를 근거 이력과 함께 처리한다.
     *
     * 처리 규칙: 최신 제출 또는 인정 이력을 대상으로 검증하고 인정 시 시간 구간 중복을 막으며 인정·취소 시간을 양수·음수 변화량으로 남긴다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "봉사·활동 시간")
    @RecordPersonalAchievements(value = {Metric.VOLUNTEER_MINUTES})
    public Event command(
            Long clubId, Long claimId, String userKey, EventRequest body, boolean admin) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        if (admin) {
            requireView(rights);
        }

        VolunteerTimeClaim row = claim(clubId, claimId);

        visible(row, access, rights);

        if (body == null) {
            throw validation("처리 내용을 입력해주세요.");
        }

        Action action = action(body.actionCode());

        authorize(action, row, access, rights);

        String key = key(body.operationKey()),
                note = text(body.note(), 1000, action != Action.SUBMIT);

        nonnegative(body.expectedVersion());

        boolean needsSource = Set.of(Action.APPROVE, Action.RETURN, Action.REVOKE).contains(action);

        if (needsSource != (body.sourceEventId() != null)
                || (body.sourceEventId() != null && body.sourceEventId() < 1)) {
            throw validation("이 작업에 필요한 원본 이력을 정확히 선택해주세요.");
        }

        if (body.sourceEventId() != null) {
            events.findByVolunteerTimeEventIdAndVolunteerTimeClaimIdAndClubId(
                            body.sourceEventId(), claimId, clubId)
                    .orElseThrow(() -> notFound("VolunteerTimeEvent", body.sourceEventId()));
        }

        String signature =
                hash(
                        id(access),
                        claimId,
                        action,
                        body.expectedVersion(),
                        body.sourceEventId(),
                        note);
        var prior = operations.findByClubIdAndOperationKey(clubId, key);

        if (prior.isPresent()) {
            if (!id(access).equals(prior.get().getActorClubProfileId())
                    || !signature.equals(prior.get().getPayloadHash())) {
                throw conflict("같은 작업 번호로 다른 내용을 처리할 수 없습니다.");
            }

            return toEvent(events.findById(prior.get().getVolunteerTimeEventId()).orElseThrow());
        }

        version(body.expectedVersion(), row.getVersion());

        String before = row.getStatusCode();
        int delta = 0;

        switch (action) {
            case SUBMIT -> {
                requireState(before, Set.of("DRAFT", "RETURNED"));

                recorded(row.getStartsAt(), row.getEndsAt(), row.getBreakMinutes());
                text(row.getEvidenceText(), 2000, true);
                evidenceUrl(row.getEvidenceUrl());
                row.transition("SUBMITTED", now());
            }
            case WITHDRAW -> {
                requireState(before, Set.of("DRAFT", "SUBMITTED", "RETURNED"));

                row.transition("WITHDRAWN", null);
            }
            case APPROVE, RETURN -> {
                requireState(before, Set.of("SUBMITTED"));
                requireLatest(claimId, "SUBMIT", body.sourceEventId());

                if (action == Action.APPROVE) {
                    if (!active(clubId, List.of(row)).contains(row.getClubProfileId())) {
                        throw conflict("현재 활성 회원의 신청만 인정할 수 있습니다. 보완 요청으로 돌려보낼 수 있습니다.");
                    }
                    if (claims.countApprovedOverlaps(
                                    clubId,
                                    row.getClubProfileId(),
                                    claimId,
                                    row.getStartsAt(),
                                    row.getEndsAt())
                            > 0) {
                        throw conflict(
                                "이미 인정된 활동 시간과 기간이 겹칩니다. 휴게 시간을 제외해도 활동 구간이 겹치면 중복 인정할 수 없습니다.");
                    }

                    row.transition("APPROVED", null);
                    delta = row.getRecordedMinutes();
                } else {
                    row.transition("RETURNED", null);
                }
            }
            case REVOKE -> {
                requireState(before, Set.of("APPROVED"));
                requireLatest(claimId, "APPROVE", body.sourceEventId());

                row.transition("REVOKED", null);
                delta = -row.getRecordedMinutes();
            }
        }

        row.incrementVersion();
        claims.saveAndFlush(row);

        VolunteerTimeEvent event =
                saveEvent(row, access, body.sourceEventId(), action.name(), before, note, delta);

        operations.saveAndFlush(
                VolunteerTimeOperation.builder()
                        .clubId(clubId)
                        .operationKey(key)
                        .payloadHash(signature)
                        .actorClubProfileId(id(access))
                        .volunteerTimeEventId(event.getVolunteerTimeEventId())
                        .build());

        notifyEvent(event);

        activity();

        return toEvent(event);
    }

    private VolunteerTimeEvent saveEvent(
            VolunteerTimeClaim row,
            ClubAccess actor,
            Long source,
            String action,
            String before,
            String note,
            int delta) {
        VolunteerTimeEvent event =
                events.saveAndFlush(
                        VolunteerTimeEvent.builder()
                                .clubId(row.getClubId())
                                .volunteerTimeClaimId(row.getVolunteerTimeClaimId())
                                .sourceEventId(source)
                                .actorClubProfileId(id(actor))
                                .clubProfileId(row.getClubProfileId())
                                .actorName(name(actor))
                                .memberName(row.getMemberName())
                                .activityTitle(row.getActivityTitle())
                                .description(row.getDescription())
                                .startsAt(row.getStartsAt())
                                .endsAt(row.getEndsAt())
                                .breakMinutes(row.getBreakMinutes())
                                .recordedMinutes(row.getRecordedMinutes())
                                .evidenceText(row.getEvidenceText())
                                .evidenceUrl(row.getEvidenceUrl())
                                .actionCode(action)
                                .fromStatusCode(before)
                                .toStatusCode(row.getStatusCode())
                                .note(note)
                                .creditDeltaMinutes(delta)
                                .creditedMinutesAfter(
                                        "APPROVED".equals(row.getStatusCode())
                                                ? row.getRecordedMinutes()
                                                : 0)
                                .version(row.getVersion())
                                .build());

        entityManager.detach(event);

        return events.findById(event.getVolunteerTimeEventId()).orElseThrow();
    }

    private Map<Long, List<VolunteerTimeEvent>> latest(List<VolunteerTimeClaim> rows) {
        return rows.isEmpty()
                ? Map.of()
                : events
                        .findLatestSources(
                                rows.stream()
                                        .map(VolunteerTimeClaim::getVolunteerTimeClaimId)
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.groupingBy(VolunteerTimeEvent::getVolunteerTimeClaimId));
    }

    private Set<Long> active(Long clubId, List<VolunteerTimeClaim> rows) {
        return rows.isEmpty()
                ? Set.of()
                : Set.copyOf(
                        claims.findActiveProfiles(
                                clubId,
                                rows.stream()
                                        .map(VolunteerTimeClaim::getClubProfileId)
                                        .distinct()
                                        .toList()));
    }

    private Claim toClaim(
            VolunteerTimeClaim row,
            ClubAccess access,
            Access rights,
            Set<Long> active,
            List<VolunteerTimeEvent> sources) {
        boolean mine = id(access).equals(row.getClubProfileId()),
                memberActive = active.contains(row.getClubProfileId());
        List<String> actions = new ArrayList<>();

        if (mine && Set.of("DRAFT", "RETURNED").contains(row.getStatusCode())) {
            actions.addAll(List.of("UPDATE", "SUBMIT", "WITHDRAW"));
        }

        if (mine && "SUBMITTED".equals(row.getStatusCode())) {
            actions.add("WITHDRAW");
        }

        if (!mine && rights.manage() && "SUBMITTED".equals(row.getStatusCode())) {
            if (memberActive) {
                actions.add("APPROVE");
            }

            actions.add("RETURN");
        }

        if ((mine || rights.manage()) && "APPROVED".equals(row.getStatusCode())) {
            actions.add("REVOKE");
        }

        if (mine && "REVOKED".equals(row.getStatusCode())) {
            actions.add("CORRECT");
        }

        Long submission = latestId(sources, "SUBMIT"), approval = latestId(sources, "APPROVE");
        String review =
                sources.stream()
                        .filter(
                                e ->
                                        Set.of("APPROVE", "RETURN", "REVOKE")
                                                .contains(e.getActionCode()))
                        .max(Comparator.comparing(VolunteerTimeEvent::getVolunteerTimeEventId))
                        .map(VolunteerTimeEvent::getNote)
                        .orElse("");

        return new Claim(
                row.getVolunteerTimeClaimId(),
                row.getActivityTitle(),
                row.getDescription(),
                row.getStartsAt(),
                row.getEndsAt(),
                row.getBreakMinutes(),
                row.getRecordedMinutes(),
                "APPROVED".equals(row.getStatusCode()) ? row.getRecordedMinutes() : 0,
                row.getEvidenceText(),
                row.getEvidenceUrl(),
                row.getStatusCode(),
                row.getVersion(),
                row.getClubProfileId(),
                row.getMemberName(),
                mine,
                memberActive,
                row.getPreviousClaimId(),
                submission,
                approval,
                review,
                time(row.getSubmittedAt()),
                time(row.getCreatedAt()),
                time(row.getUpdatedAt()),
                actions);
    }

    private static Long latestId(List<VolunteerTimeEvent> rows, String action) {
        return rows.stream()
                .filter(row -> action.equals(row.getActionCode()))
                .map(VolunteerTimeEvent::getVolunteerTimeEventId)
                .max(Long::compare)
                .orElse(null);
    }

    private Event toEvent(VolunteerTimeEvent row) {
        return new Event(
                row.getVolunteerTimeEventId(),
                row.getVolunteerTimeClaimId(),
                row.getSourceEventId(),
                row.getActionCode(),
                row.getFromStatusCode(),
                row.getToStatusCode(),
                row.getNote(),
                row.getActorName(),
                row.getActorMode(),
                row.getMemberName(),
                row.getActivityTitle(),
                row.getDescription(),
                row.getStartsAt(),
                row.getEndsAt(),
                row.getBreakMinutes(),
                row.getRecordedMinutes(),
                row.getEvidenceText(),
                row.getEvidenceUrl(),
                row.getCreditDeltaMinutes(),
                row.getCreditedMinutesAfter(),
                row.getVersion(),
                time(row.getCreatedAt()));
    }

    private void notifyEvent(VolunteerTimeEvent event) {
        notifications.notifyClubProfile(
                event.getClubProfileId(),
                new NotificationCommand(
                        event.getClubId(),
                        "VOLUNTEER_HOURS_STATUS",
                        "봉사·활동 시간 처리 알림",
                        "시간 신청의 처리 상태가 변경되었습니다. 내 신청 내용을 확인해주세요.",
                        "VOLUNTEER_TIME_CLAIM",
                        event.getVolunteerTimeClaimId(),
                        "/clubs/"
                                + event.getClubId()
                                + "/more/volunteer-hours?status=ALL&claimId="
                                + event.getVolunteerTimeClaimId(),
                        "volunteer-time-event:" + event.getVolunteerTimeEventId()));
    }

    private record Access(boolean view, boolean manage) {}

    private Access scopedRights(ClubAccess access, boolean admin) {
        Access rights = rights(access);

        if (admin) {
            requireView(rights);

            return rights;
        }

        return new Access(false, false);
    }

    private Access rights(ClubAccess access) {
        boolean manage = permissions.hasPermission(access, ClubCapability.VOLUNTEER_MANAGE);

        return new Access(
                manage || permissions.hasPermission(access, ClubCapability.VOLUNTEER_VIEW), manage);
    }

    private ClubAccess writeAccess(Long clubId, String userKey) {
        clubs.findForUpdate(clubId)
                .filter(Club::isActive)
                .orElseThrow(() -> notFound("Club", clubId));

        return access(clubId, userKey);
    }

    private ClubAccess access(Long clubId, String userKey) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "VOLUNTEER_HOURS", "봉사·활동 시간");

        return access;
    }

    private VolunteerTimeClaim claim(Long clubId, Long claimId) {
        if (claimId == null || claimId < 1) {
            throw validation("유효한 시간 신청을 선택해주세요.");
        }

        return claims.findByVolunteerTimeClaimIdAndClubId(claimId, clubId)
                .orElseThrow(() -> notFound("VolunteerTimeClaim", claimId));
    }

    private static void visible(VolunteerTimeClaim row, ClubAccess access, Access rights) {
        if (!rights.view() && !id(access).equals(row.getClubProfileId())) {
            throw notFound("VolunteerTimeClaim", row.getVolunteerTimeClaimId());
        }
    }

    private static void requireView(Access rights) {
        if (!rights.view()) {
            throw forbidden("봉사·활동 시간 운영 조회 권한이 필요합니다.");
        }
    }

    private static void requireOwn(VolunteerTimeClaim row, ClubAccess access) {
        if (!id(access).equals(row.getClubProfileId())) {
            throw forbidden("본인의 시간 신청만 작성하거나 철회할 수 있습니다.");
        }
    }

    private static void authorize(
            Action action, VolunteerTimeClaim row, ClubAccess access, Access rights) {
        switch (action) {
            case SUBMIT, WITHDRAW -> requireOwn(row, access);
            case APPROVE, RETURN -> {
                if (!rights.manage()) {
                    throw forbidden("봉사·활동 시간 검토 권한이 필요합니다.");
                }
                if (id(access).equals(row.getClubProfileId())) {
                    throw forbidden("본인의 신청을 검토할 수 없습니다. 다른 운영 담당자의 확인이 필요합니다.");
                }
            }
            case REVOKE -> {
                if (!rights.manage()) {
                    requireOwn(row, access);
                }
            }
        }
    }

    private void requireLatest(Long claimId, String action, Long source) {
        if (!Objects.equals(events.findLatestSource(claimId, action), source)) {
            throw conflict("검토 대상 원본이 변경되었습니다. 최신 제출·승인 이력을 확인해주세요.");
        }
    }

    private static int recorded(LocalDateTime start, LocalDateTime end, Integer pause) {
        long gross = Duration.between(start, end).toMinutes();

        if (!end.isAfter(start) || end.isAfter(now()) || gross < 1 || gross > 1440) {
            throw validation("활동은 한국 시간 기준 이미 종료된 1분~24시간 구간으로 입력해주세요.");
        }
        if (pause == null || pause < 0 || pause > 1439 || pause >= gross) {
            throw validation("휴게 시간은 전체 활동 시간보다 작은 0 이상의 정수여야 합니다.");
        }

        return Math.toIntExact(gross) - pause;
    }

    private static LocalDateTime dateTime(String value) {
        try {
            if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}")) {
                throw validation("날짜와 시각을 연-월-일T시:분 형식으로 입력해주세요.");
            }

            LocalDateTime parsed = LocalDateTime.parse(value, INPUT_TIME);

            if (parsed.getYear() < 2000 || parsed.getYear() > 2100) {
                throw validation("활동 날짜는 2000~2100년 범위여야 합니다.");
            }

            return parsed;
        } catch (DateTimeParseException exception) {
            throw validation("유효한 활동 날짜와 시각을 입력해주세요.");
        }
    }

    private static String evidenceUrl(String value) {
        String url = text(value, 2000, false);

        if (url.isEmpty()) {
            return null;
        }

        try {
            URI uri = new URI(url);

            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getUserInfo() != null) {
                throw validation("증빙 링크는 계정 정보가 없는 HTTPS 주소로 입력해주세요.");
            }

            return url;
        } catch (URISyntaxException exception) {
            throw validation("유효한 HTTPS 증빙 주소를 입력해주세요.");
        }
    }

    private static void requireState(String state, Set<String> allowed) {
        if (!allowed.contains(state)) {
            throw conflict("현재 상태에서는 처리할 수 없습니다. 최신 신청 이력을 확인해주세요.");
        }
    }

    private static Action action(String value) {
        try {
            return Action.valueOf(text(value, 30, true).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw validation("지원하지 않는 시간 신청 처리입니다.");
        }
    }

    private static void nonnegative(Integer value) {
        if (value == null || value < 0) {
            throw validation("이전 버전은 0 이상의 정수여야 합니다.");
        }
    }

    private static void version(Integer expected, int current) {
        nonnegative(expected);

        if (expected != current || current == Integer.MAX_VALUE) {
            throw conflict("다른 작업으로 신청이 변경되었습니다. 최신 내용을 불러온 뒤 확인해주세요.");
        }
    }

    private static Long id(ClubAccess access) {
        return access.clubProfile().getClubProfileId();
    }

    private static String name(ClubAccess access) {
        return access.clubProfile().getDisplayName();
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(SEOUL).truncatedTo(ChronoUnit.MINUTES);
    }

    private static LocalDateTime time(LocalDateTime value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.SECONDS);
    }

    private static PageRequest page(int page) {
        if (page < 0 || page > 10000) {
            throw validation("페이지 범위를 확인해주세요.");
        }

        return PageRequest.of(page, 30);
    }

    private static String text(String value, int max, boolean required) {
        String text = value == null ? "" : value.trim();

        if ((required && text.isEmpty()) || text.length() > max) {
            throw validation("필수 입력과 " + max + "자 이내 길이를 확인해주세요.");
        }

        return text;
    }

    private static String key(String value) {
        if (value == null
                || !value.trim()
                        .matches(
                                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            throw validation("유효한 작업 번호가 필요합니다.");
        }

        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static String hash(Object... parts) {
        StringBuilder body = new StringBuilder();

        for (Object part : parts) {
            String value = Objects.toString(part, "<null>");

            body.append(value.length()).append(':').append(value);
        }

        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(body.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static void activity() {
        ClubActivityContextHolder.setDetails(
                "봉사·활동 시간의 신청·검토 기록을 처리했습니다.", "봉사·활동 시간 처리를 완료하지 못했습니다.");
    }

    private static SemoException.ValidationException validation(String message) {
        return new SemoException.ValidationException(message);
    }

    private static SemoException.ConflictException conflict(String message) {
        return new SemoException.ConflictException(message);
    }

    private static SemoException.ForbiddenException forbidden(String message) {
        return new SemoException.ForbiddenException(message);
    }

    private static SemoException.ResourceNotFoundException notFound(String type, Long id) {
        return new SemoException.ResourceNotFoundException(type, "id", id);
    }
}
