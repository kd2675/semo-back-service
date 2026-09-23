package semo.back.service.feature.exchange.biz;

import java.time.*;
import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.*;
import semo.back.service.feature.club.biz.ClubNumberService;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.exchange.vo.ExchangeDtos.*;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubExchangeService {
    public static final String FEATURE = "CLUB_EXCHANGE";

    private final ClubExchangeRepository exchanges;
    private final ExchangeParticipationRepository participants;
    private final ExchangeAuditRepository audits;
    private final ExchangeClubSearchRepository search;
    private final ClubRepository clubs;
    private final ClubNumberService numbers;
    private final ClubMemberRepository members;
    private final ClubAccessResolver access;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubNotificationPublisher notifications;

    public Home list(Long clubId, String key, boolean admin, String view, String query, int page) {
        var actor = authorize(clubId, key, admin, false);

        if (!Set.of("DISCOVER", "HOSTED", "LINKED").contains(view)) {
            throw invalid("교류 목록을 확인해주세요.");
        }

        var rows = exchanges.list(clubId, view, admin, text(query, 100, false), now(), page(page));

        return new Home(
                new Page<>(
                        rows.stream().map(e -> item(e, clubId, key, admin)).toList(),
                        page,
                        rows.hasNext()),
                admin && manage(actor));
    }

    public Item detail(Long clubId, Long id, String key, boolean admin) {
        authorize(clubId, key, admin, false);

        return item(event(id), clubId, key, admin);
    }

    public Page<ClubOption> clubs(
            Long clubId, Long exchangeId, String key, String query, int page) {
        authorize(clubId, key, true, true);

        var e = event(exchangeId);

        host(e, clubId);
        open(e);

        String keyword = text(query, 100, false);
        var rows =
                search.search(
                        clubId,
                        exchangeId,
                        keyword,
                        ClubNumberService.normalize(keyword),
                        page(page));
        var codes = numbers.getAll(rows.stream().map(Club::getClubId).toList());

        return new Page<>(
                rows.stream()
                        .map(
                                c ->
                                        new ClubOption(
                                                c.getClubId(),
                                                c.getName(),
                                                c.getRegionLabel(),
                                                codes.get(c.getClubId())))
                        .toList(),
                page,
                rows.hasNext());
    }

    public Page<ClubOption> confirmedClubs(
            Long clubId, Long id, String key, boolean admin, int page) {
        detail(clubId, id, key, admin);

        var rows =
                participants.findByExchangeIdAndStatusCodeOrderByParticipationIdAsc(
                        id, "CONFIRMED", page(page));
        var codes = numbers.getAll(rows.stream().map(ExchangeParticipation::getClubId).toList());

        return new Page<>(
                rows.stream()
                        .map(
                                p ->
                                        new ClubOption(
                                                p.getClubId(),
                                                name(p.getClubId()),
                                                "",
                                                codes.get(p.getClubId())))
                        .toList(),
                page,
                rows.hasNext());
    }

    public Page<Participation> participants(Long clubId, Long id, String key, int page) {
        authorize(clubId, key, true, false);

        var e = event(id);

        if (!e.getClubId().equals(clubId)) {
            throw forbidden();
        }

        var rows = participants.findByExchangeIdOrderByParticipationIdDesc(id, page(page));

        return new Page<>(
                rows.stream().map(p -> participation(e, p, clubId, key, true)).toList(),
                page,
                rows.hasNext());
    }

    public Page<Audit> history(Long clubId, Long id, String key, int page) {
        authorize(clubId, key, true, false);

        var e = event(id);

        enabled(e.getClubId());

        var p = participants.findByExchangeIdAndClubId(id, clubId).orElse(null);

        if (!e.getClubId().equals(clubId) && p == null) {
            throw forbidden();
        }

        var rows =
                audits.history(
                        id,
                        clubId,
                        p == null ? -1 : p.getParticipationId(),
                        e.getClubId().equals(clubId),
                        page(page));

        return new Page<>(
                rows.stream()
                        .map(
                                a ->
                                        new Audit(
                                                a.getAuditId(),
                                                name(a.getClubId()),
                                                a.getClubId().equals(clubId)
                                                        ? a.getActorName()
                                                        : "상대 모임 운영자",
                                                a.getActionCode(),
                                                a.getDetail(),
                                                a.getCreateDate()))
                        .toList(),
                page,
                rows.hasNext());
    }

    /**
     * 날짜·시간을 정한 모임 교류 항목을 공개한다.
     *
     * 처리 규칙: 모임을 대표할 권한을 검사하고 같은 요청의 재전송은 동일 원본을 돌려준다. 내부 업무나 회원 정보를 복제하지 않는다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 간 교류")
    public Item create(Long clubId, String key, Input in) {
        clubs.findForUpdate(clubId).orElseThrow(() -> missing(clubId));

        var actor = authorize(clubId, key, true, true);
        var title = text(in.title(), 160, true);
        var description = text(in.description(), 2000, false);
        var location = text(in.location(), 200, false);

        try {
            UUID.fromString(in.requestKey());
        } catch (RuntimeException ex) {
            throw invalid("작성 식별자를 확인해주세요.");
        }

        var old = exchanges.findByClubIdAndRequestKey(clubId, in.requestKey()).orElse(null);

        if (old != null) {
            if (!Objects.equals(old.getTitle(), title)
                    || !Objects.equals(old.getDescription(), description)
                    || !Objects.equals(old.getLocation(), location)
                    || !Objects.equals(old.getStartsAt(), in.startsAt())
                    || !Objects.equals(old.getEndsAt(), in.endsAt())) {
                throw conflict("다른 내용에 사용된 작성 식별자입니다.");
            }

            return item(old, clubId, key, true);
        }

        dates(in);

        var e =
                exchanges.saveAndFlush(
                        ClubExchange.builder()
                                .clubId(clubId)
                                .requestKey(in.requestKey())
                                .title(title)
                                .description(description)
                                .location(location)
                                .startsAt(in.startsAt())
                                .endsAt(in.endsAt())
                                .statusCode("OPEN")
                                .cancelReason("")
                                .revision(1L)
                                .build());

        audit(e, null, actor, "CREATED", "교류 모집을 작성했습니다.");
        source(e);

        return item(e, clubId, key, true);
    }

    /**
     * 아직 신청·제안·확정이 없는 교류의 공개 내용을 수정한다.
     *
     * 처리 규칙: 상대 모임이 동의한 날짜·시간을 조용히 변경하지 않도록 활성 참가 관계가 생기면 편집을 막는다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 간 교류")
    public Item update(Long clubId, Long id, String key, Input in) {
        var e = lock(id);
        var actor = authorize(clubId, key, true, true);

        host(e, clubId);

        revision(e.getRevision(), in.revision());

        open(e);

        if (participants.existsByExchangeIdAndStatusCodeIn(
                e.getExchangeId(), List.of("PENDING", "CONFIRMED"))) {
            throw conflict("신청·제안·확정이 있는 교류는 내용을 변경할 수 없습니다. 변경이 필요하면 사유를 남겨 취소해주세요.");
        }

        dates(in);
        e.setTitle(text(in.title(), 160, true));
        e.setDescription(text(in.description(), 2000, false));
        e.setLocation(text(in.location(), 200, false));
        e.setStartsAt(in.startsAt());
        e.setEndsAt(in.endsAt());
        e.setRevision(e.getRevision() + 1);
        exchanges.saveAndFlush(e);
        audit(e, null, actor, "UPDATED", "교류 내용을 수정했습니다.");
        source(e);

        return item(e, clubId, key, true);
    }

    /**
     * 참가 신청 또는 주최 모임의 제안을 한 모임씩 접수한다.
     *
     * 처리 규칙: 신청·제안 자체를 보낸 모임의 동의로 취급하며 상대 모임의 승인 한 번으로 확정한다. 교차 요청과 중복 제출은 원본 잠금 안에서 차단한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 간 교류")
    public Item join(Long clubId, Long id, String key, Join in, boolean invitation) {
        var e = lock(id);
        var actor = authorize(clubId, key, true, true);

        open(e);

        revision(e.getRevision(), in.revision());

        Long target = invitation ? in.targetClubId() : clubId;

        if (invitation) {
            host(e, clubId);
        } else if (in.targetClubId() != null) {
            throw invalid("참가 신청의 모임은 현재 모임입니다.");
        }

        if (target == null || target.equals(e.getClubId())) {
            throw invalid("다른 모임을 선택해주세요.");
        }

        var counterpart = enabled(target);

        if (invitation && !"PUBLIC".equals(counterpart.getVisibilityStatus())) {
            throw missing(target);
        }

        var existing = participants.findByExchangeIdAndClubId(id, target).orElse(null);

        if (existing != null) {
            throw conflict("이미 신청 또는 제안한 기록이 있습니다. 해당 기록에서 처리해주세요.");
        }

        var p =
                participants.saveAndFlush(
                        ExchangeParticipation.builder()
                                .exchangeId(id)
                                .clubId(target)
                                .direction(invitation ? "INVITATION" : "APPLICATION")
                                .statusCode("PENDING")
                                .message(text(in.message(), 1000, false))
                                .reply("")
                                .revision(1L)
                                .build());

        audit(e, p, actor, invitation ? "INVITED" : "APPLIED", p.getMessage());

        notifyClub(
                invitation ? target : e.getClubId(),
                e,
                "새 교류 " + (invitation ? "제안" : "참가 신청"),
                "모임의 교류 참여 요청을 확인해주세요.",
                "request:" + p.getParticipationId() + ":" + p.getRevision());

        source(e);

        return item(e, clubId, key, true);
    }

    /**
     * 상대 모임의 요청을 승인·거절하거나 보낸 요청을 철회한다.
     *
     * 처리 규칙: 참가 신청은 주최 측, 제안은 초대받은 모임만 승인한다. 확정은 모임별로 독립적이며 다른 모임의 대기 상태를 바꾸지 않는다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 간 교류")
    public Item respond(
            Long clubId, Long id, Long participationId, String key, String action, Command in) {
        var e = lock(id);
        var actor = authorize(clubId, key, true, true);

        open(e);

        var p =
                participants
                        .findByParticipationIdAndExchangeId(participationId, id)
                        .orElseThrow(() -> missing(participationId));

        enabled(p.getClubId());

        revision(p.getRevision(), in.revision());

        boolean receiver = receiver(e, p, clubId);
        boolean sender = sender(e, p, clubId);
        String reason =
                text(in.reason(), 1000, "reject".equals(action) || "withdraw".equals(action));

        if ("approve".equals(action) || "reject".equals(action)) {
            if (!receiver) {
                throw forbidden();
            }
            if (!"PENDING".equals(p.getStatusCode())) {
                throw conflict("대기 중인 요청만 처리할 수 있습니다.");
            }

            p.setStatusCode("approve".equals(action) ? "CONFIRMED" : "REJECTED");
        } else if ("withdraw".equals(action)) {
            if (!sender) {
                throw forbidden();
            }
            if (!"PENDING".equals(p.getStatusCode())) {
                throw conflict("대기 중인 요청만 철회할 수 있습니다.");
            }

            p.setStatusCode("WITHDRAWN");
        } else {
            throw invalid("처리 항목을 확인해주세요.");
        }

        p.setReply(reason);
        p.setRevision(p.getRevision() + 1);
        participants.saveAndFlush(p);
        audit(e, p, actor, p.getStatusCode(), reason);

        for (Long c : List.of(e.getClubId(), p.getClubId())) {
            notifyClub(
                    c,
                    e,
                    "교류 참여 " + ("CONFIRMED".equals(p.getStatusCode()) ? "확정" : "처리 결과"),
                    "해당 모임의 신청·제안 결과를 확인해주세요.",
                    "result:" + p.getParticipationId() + ":" + p.getRevision());
        }

        source(e);

        return item(e, clubId, key, true);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 간 교류")
    public Item cancel(Long clubId, Long id, String key, Command in) {
        var e = lock(id);
        var actor = authorize(clubId, key, true, true);

        host(e, clubId);

        revision(e.getRevision(), in.revision());

        open(e);
        e.setStatusCode("CANCELLED");
        e.setCancelReason(text(in.reason(), 1000, true));
        e.setRevision(e.getRevision() + 1);
        exchanges.saveAndFlush(e);
        audit(e, null, actor, "CANCELLED", e.getCancelReason());

        for (var p : live(e)) {
            notifyClub(
                    p.getClubId(),
                    e,
                    "교류 취소",
                    "주최 모임이 교류를 취소했습니다. 사유를 확인해주세요.",
                    "cancel:" + e.getRevision());
        }

        source(e);

        return item(e, clubId, key, true);
    }

    private Item item(ClubExchange e, Long clubId, String key, boolean admin) {
        enabled(e.getClubId());

        var p = participants.findByExchangeIdAndClubId(e.getExchangeId(), clubId).orElse(null);
        boolean host = e.getClubId().equals(clubId);

        if (!host
                && !"OPEN".equals(e.getStatusCode())
                && (p == null || (!admin && !"CONFIRMED".equals(p.getStatusCode())))) {
            throw missing(e.getExchangeId());
        }

        boolean canManage = admin && manage(access.requireActiveMember(clubId, key));
        boolean open = "OPEN".equals(e.getStatusCode()) && e.getStartsAt().isAfter(now());
        boolean hasRelations =
                participants.existsByExchangeIdAndStatusCodeIn(
                        e.getExchangeId(), List.of("PENDING", "CONFIRMED"));

        return new Item(
                e.getExchangeId(),
                e.getClubId(),
                name(e.getClubId()),
                e.getTitle(),
                e.getDescription(),
                e.getLocation(),
                e.getStartsAt(),
                e.getEndsAt(),
                "OPEN".equals(e.getStatusCode()) && !e.getStartsAt().isAfter(now())
                        ? "CLOSED"
                        : e.getStatusCode(),
                e.getCancelReason(),
                e.getRevision(),
                participants.countByExchangeIdAndStatusCode(e.getExchangeId(), "CONFIRMED"),
                host,
                canManage,
                host && canManage && open && !hasRelations,
                !host && canManage && open && p == null,
                host && canManage && open,
                host && canManage && open,
                p == null || !admin && !"CONFIRMED".equals(p.getStatusCode())
                        ? null
                        : participation(e, p, clubId, key, admin));
    }

    private Participation participation(
            ClubExchange e, ExchangeParticipation p, Long clubId, String key, boolean admin) {
        boolean canManage = admin && manage(access.requireActiveMember(clubId, key));
        boolean pending =
                "PENDING".equals(p.getStatusCode())
                        && "OPEN".equals(e.getStatusCode())
                        && e.getStartsAt().isAfter(now());
        boolean receiver = receiver(e, p, clubId);

        return new Participation(
                p.getParticipationId(),
                p.getClubId(),
                name(p.getClubId()),
                p.getDirection(),
                p.getStatusCode(),
                admin ? p.getMessage() : "",
                admin ? p.getReply() : "",
                p.getRevision(),
                canManage && pending && receiver,
                canManage && pending && receiver,
                canManage && pending && sender(e, p, clubId));
    }

    private boolean receiver(ClubExchange e, ExchangeParticipation p, Long clubId) {
        return "APPLICATION".equals(p.getDirection())
                ? e.getClubId().equals(clubId)
                : p.getClubId().equals(clubId);
    }

    private boolean sender(ClubExchange e, ExchangeParticipation p, Long clubId) {
        return "APPLICATION".equals(p.getDirection())
                ? p.getClubId().equals(clubId)
                : e.getClubId().equals(clubId);
    }

    private List<ExchangeParticipation> live(ClubExchange e) {
        return participants.findByExchangeIdAndStatusCodeIn(
                e.getExchangeId(), List.of("PENDING", "CONFIRMED"));
    }

    private ClubAccessResolver.ClubAccess authorize(
            Long clubId, String key, boolean admin, boolean write) {
        var a = access.requireActiveMember(clubId, key);

        enabled(clubId);

        if (admin
                && !(write
                        ? manage(a)
                        : permissions.hasAnyPermission(
                                a, ClubCapability.EXCHANGE_VIEW, ClubCapability.EXCHANGE_MANAGE))) {
            throw forbidden();
        }

        return a;
    }

    private boolean manage(ClubAccessResolver.ClubAccess a) {
        return permissions.hasPermission(a, ClubCapability.EXCHANGE_MANAGE);
    }

    private Club enabled(Long id) {
        var c = clubs.findById(id).filter(Club::isActive).orElseThrow(() -> missing(id));

        features.requireFeatureEnabled(id, FEATURE, "모임 간 교류");

        return c;
    }

    private ClubExchange event(Long id) {
        return exchanges.findById(id).orElseThrow(() -> missing(id));
    }

    private ClubExchange lock(Long id) {
        return exchanges.lock(id).orElseThrow(() -> missing(id));
    }

    private void open(ClubExchange e) {
        enabled(e.getClubId());

        if (!"OPEN".equals(e.getStatusCode()) || !e.getStartsAt().isAfter(now())) {
            throw conflict("시작 전 모집 중인 교류만 처리할 수 있습니다.");
        }
    }

    private void host(ClubExchange e, Long clubId) {
        if (!e.getClubId().equals(clubId)) {
            throw forbidden();
        }
    }

    private void dates(Input i) {
        if (i.startsAt() == null
                || i.endsAt() == null
                || !i.startsAt().isAfter(now())
                || i.startsAt().isAfter(now().plusYears(2))
                || !i.endsAt().isAfter(i.startsAt())
                || i.endsAt().isAfter(i.startsAt().plusDays(31))) {
            throw invalid("시작은 현재 이후 2년 이내, 종료는 시작 이후 31일 이내로 설정해주세요.");
        }
    }

    private void revision(Long current, Long input) {
        if (!Objects.equals(current, input)) {
            throw conflict("다른 변경이 반영되었습니다. 새로 확인해주세요.");
        }
    }

    private PageRequest page(int n) {
        if (n < 0 || n > 10000) {
            throw invalid("페이지를 확인해주세요.");
        }

        return PageRequest.of(n, 20);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    private String name(Long id) {
        return clubs.findById(id).map(Club::getName).orElse("모임");
    }

    private String text(String value, int length, boolean required) {
        String v = value == null ? "" : value.trim();

        if (v.length() > length || required && v.isBlank()) {
            throw invalid("필수 내용과 글자 수(" + length + "자)를 확인해주세요.");
        }

        return v;
    }

    private void source(ClubExchange e) {
        ClubActivityContextHolder.setSource("CLUB_EXCHANGE", e.getExchangeId(), null);
    }

    private void audit(
            ClubExchange e,
            ExchangeParticipation p,
            ClubAccessResolver.ClubAccess actor,
            String action,
            String detail) {
        audits.save(
                ExchangeAudit.builder()
                        .exchangeId(e.getExchangeId())
                        .clubId(actor.club().getClubId())
                        .participationId(p == null ? null : p.getParticipationId())
                        .actorProfileId(actor.profileUser().getProfileId())
                        .actorName(actor.clubProfile().getDisplayName())
                        .actionCode(action)
                        .detail(detail)
                        .build());
    }

    private void notifyClub(Long clubId, ClubExchange e, String title, String message, String key) {
        for (var m :
                members.findByClubIdAndMembershipStatusOrderByJoinedAtAscClubMemberIdAsc(
                        clubId, "ACTIVE")) {
            if (Set.of("OWNER", "ADMIN").contains(m.getRoleCode())) {
                notifications.notifyProfile(
                        m.getProfileId(),
                        new NotificationCommand(
                                clubId,
                                "CLUB_EXCHANGE_UPDATE",
                                title,
                                message,
                                "CLUB_EXCHANGE",
                                e.getExchangeId(),
                                "/clubs/" + clubId + "/admin/more/exchanges/" + e.getExchangeId(),
                                "exchange:" + e.getExchangeId() + ":" + clubId + ":" + key));
            }
        }
    }

    private SemoException.ValidationException invalid(String m) {
        return new SemoException.ValidationException(m);
    }

    private SemoException.ConflictException conflict(String m) {
        return new SemoException.ConflictException(m);
    }

    private SemoException.ForbiddenException forbidden() {
        return new SemoException.ForbiddenException("이 모임을 대표해 교류를 처리할 권한이 없습니다.");
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("모임 교류", "id", id);
    }
}
