package semo.back.service.feature.help.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.json.JsonMapper;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.help.vo.HelpDtos;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class HelpService {
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubRepository clubs;
    private final HelpRequestRepository requests;
    private final HelpOfferRepository offers;
    private final HelpEventRepository events;
    private final ClubProfileRepository profiles;
    private final ClubMemberRepository members;
    private final ClubNotificationPublisher notifications;

    private static final Set<String> STATUSES =
            Set.of(
                    "ALL",
                    "OPEN",
                    "MATCHED",
                    "IN_PROGRESS",
                    "COMPLETION_REQUESTED",
                    "COMPLETED",
                    "CANCELLED");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public HelpDtos.Page list(
            Long clubId,
            String userKey,
            boolean admin,
            String status,
            String scope,
            String query,
            int page) {
        var a = access(clubId, userKey, admin);

        if (!STATUSES.contains(Objects.toString(status, ""))
                || !Set.of("ALL", "MINE", "OFFERED").contains(Objects.toString(scope, ""))) {
            throw invalid("조회 조건을 확인해주세요.");
        }
        if (query == null || query.length() > 100) {
            throw invalid("검색어는 100자 이내로 입력해주세요.");
        }

        String term = query.trim().toLowerCase(Locale.ROOT);

        term =
                term.isEmpty()
                        ? ""
                        : "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";

        var rows = requests.search(clubId, profile(a), status, scope, term, page(page));
        var counts =
                rows.isEmpty()
                        ? Map.<Long, Long>of()
                        : offers.counts(rows.map(HelpRequest::getHelpRequestId).toList()).stream()
                                .collect(
                                        Collectors.toMap(
                                                HelpOfferRepository.Count::getRequestId,
                                                HelpOfferRepository.Count::getTotal));

        return new HelpDtos.Page(
                rows.map(
                                h ->
                                        new HelpDtos.Summary(
                                                h.getHelpRequestId(),
                                                h.getTitle(),
                                                h.getAuthorName(),
                                                h.getStatusCode(),
                                                h.getLocation(),
                                                h.getHelpDate(),
                                                own(a, h.getAuthorProfileId()),
                                                counts.getOrDefault(h.getHelpRequestId(), 0L),
                                                h.getCreatedAt()))
                        .toList(),
                page,
                rows.hasNext());
    }

    public HelpDtos.Detail detail(
            Long clubId, String userKey, Long id, boolean admin, int offerPage, int historyPage) {
        var a = access(clubId, userKey, admin);

        return detail(
                requests.findByHelpRequestIdAndClubId(id, clubId).orElseThrow(() -> missing(id)),
                a,
                admin,
                offerPage,
                historyPage);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public HelpDtos.Detail save(Long clubId, String userKey, Long id, HelpDtos.RequestInput input) {
        lockClub(clubId);
        var a = access(clubId, userKey, false);
        var r = normalize(input);
        String digest = hash(List.of(id == null ? "CREATE" : "EDIT", r));

        if (id == null) {
            var old =
                    requests.findByClubIdAndAuthorProfileIdAndRequestKey(
                            clubId, profile(a), r.requestKey());

            if (old.isPresent()) {
                if (!old.get().getRequestHash().equals(digest)) {
                    throw conflict("같은 요청 번호의 작성 내용이 다릅니다.");
                }

                return detail(old.get(), a, false, 0, 0);
            }

            var h =
                    requests.saveAndFlush(
                            HelpRequest.builder()
                                    .clubId(clubId)
                                    .authorProfileId(profile(a))
                                    .authorName(name(a))
                                    .title(r.title())
                                    .body(r.body())
                                    .location(r.location())
                                    .helpDate(r.helpDate())
                                    .statusCode("OPEN")
                                    .revision(0L)
                                    .requestKey(r.requestKey())
                                    .requestHash(digest)
                                    .build());

            event(h, a, "CREATED", null, "", r.requestKey(), digest);

            return detail(h, a, false, 0, 0);
        }

        var h = locked(clubId, id);

        owner(a, h);

        if (replayed(h, a, r.requestKey(), digest)) {
            return detail(h, a, false, 0, 0);
        }

        revision(h, r.revision());
        state(h, "OPEN");
        if (h.isOffersStarted()) {
            throw conflict("지원 이력이 있는 요청의 조건은 변경할 수 없습니다. 취소 후 새로 등록해주세요.");
        }

        h.edit(r.title(), r.body(), r.location(), r.helpDate());
        h.touch();
        requests.flush();

        event(h, a, "EDITED", null, "", r.requestKey(), digest);

        return detail(h, a, false, 0, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public HelpDtos.Detail action(
            Long clubId, String userKey, Long id, String action, HelpDtos.ActionInput r) {
        return execute(clubId, userKey, id, action, r, false);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "일회성 도움 요청", successDetail = "도움 요청을 운영 취소했습니다.")
    public HelpDtos.Detail cancelByAdmin(
            Long clubId, String userKey, Long id, HelpDtos.ActionInput r) {
        var result = execute(clubId, userKey, id, "cancel", r, true);

        ClubActivityContextHolder.setSource("HELP_REQUEST", id, null);

        return result;
    }

    private HelpDtos.Detail execute(
            Long clubId,
            String userKey,
            Long id,
            String action,
            HelpDtos.ActionInput r,
            boolean admin) {
        lockClub(clubId);
        var a = access(clubId, userKey, admin);

        if (admin && !permissions.hasPermission(a, ClubCapability.HELP_MANAGE)) {
            throw forbidden("도움 요청 운영 권한이 없습니다.");
        }
        if (r == null || r.revision() == null || r.revision() < 0) {
            throw invalid("요청 버전을 확인해주세요.");
        }
        uuid(r.requestKey());
        if (r.note() != null && r.note().length() > 2000) {
            throw invalid("내용은 2,000자 이내로 입력해주세요.");
        }
        if (!Set.of(
                        "offer",
                        "withdraw",
                        "select",
                        "start",
                        "request-completion",
                        "confirm",
                        "continue",
                        "cancel")
                .contains(action)) {
            throw invalid("지원하지 않는 작업입니다.");
        }

        var h = locked(clubId, id);
        String digest = hash(List.of(action, admin, r));

        if (replayed(h, a, r.requestKey(), digest)) {
            return detail(h, a, admin, 0, 0);
        }

        revision(h, r.revision());

        HelpOffer selected = selected(h);
        Long offerId = null;
        Long recipient = null;
        String type;
        String note = r.note() == null ? "" : r.note().trim();

        switch (action) {
            case "offer" -> {
                state(h, "OPEN");
                if (own(a, h.getAuthorProfileId())) {
                    throw forbidden("본인 요청에는 지원할 수 없습니다.");
                }

                note = required(r.note(), 2000, "지원 내용");

                var offer =
                        offers.findByHelpRequestIdAndAuthorProfileId(id, profile(a)).orElse(null);

                if (offer != null && !offer.getStatusCode().equals("WITHDRAWN")) {
                    throw conflict("이미 지원한 요청입니다.");
                }

                if (offer == null) {
                    offer =
                            HelpOffer.builder()
                                    .helpRequestId(id)
                                    .authorProfileId(profile(a))
                                    .authorName(name(a))
                                    .build();
                }

                offer.apply(note);
                offers.saveAndFlush(offer);
                offerId = offer.getOfferId();
                h.offered();
                type = "OFFERED";
                recipient = h.getAuthorProfileId();
            }
            case "withdraw" -> {
                var offer =
                        offers.findByHelpRequestIdAndAuthorProfileId(id, profile(a))
                                .orElseThrow(() -> missing(id));

                if (!Set.of("OPEN", "MATCHED").contains(h.getStatusCode())
                        || !Set.of("APPLIED", "SELECTED").contains(offer.getStatusCode())) {
                    throw conflict("진행 시작 전까지만 지원을 철회할 수 있습니다.");
                }

                note = required(r.note(), 2000, "철회 사유");

                if (Objects.equals(h.getSelectedOfferId(), offer.getOfferId())) {
                    h.reopen();
                }

                offer.transition("WITHDRAWN");
                offerId = offer.getOfferId();
                type = "WITHDRAWN";
                recipient = h.getAuthorProfileId();
            }
            case "select" -> {
                owner(a, h);

                state(h, "OPEN");
                if (r.offerId() == null) {
                    throw invalid("지원자를 선택해주세요.");
                }

                var offer =
                        offers.findByOfferIdAndHelpRequestId(r.offerId(), id)
                                .orElseThrow(() -> missing(r.offerId()));

                if (!offer.getStatusCode().equals("APPLIED")) {
                    throw conflict("지원 상태가 변경되었습니다.");
                }

                activeHelper(clubId, offer.getAuthorProfileId());
                offer.transition("SELECTED");
                h.select(offer.getOfferId());
                offerId = offer.getOfferId();
                recipient = offer.getAuthorProfileId();
                type = "SELECTED";
            }
            case "start" -> {
                participant(a, h, selected);

                state(h, "MATCHED");

                activeHelper(clubId, selected.getAuthorProfileId());
                h.transition("IN_PROGRESS");
                type = "STARTED";
                recipient = counterpart(a, h, selected);
            }
            case "request-completion" -> {
                helper(a, selected);

                state(h, "IN_PROGRESS");

                note = required(r.note(), 2000, "완료 내용");
                h.transition("COMPLETION_REQUESTED");
                type = "COMPLETION_REQUESTED";
                recipient = h.getAuthorProfileId();
            }
            case "confirm" -> {
                owner(a, h);

                state(h, "COMPLETION_REQUESTED");

                h.transition("COMPLETED");
                type = "COMPLETED";
                recipient = selected.getAuthorProfileId();
            }
            case "continue" -> {
                owner(a, h);

                state(h, "COMPLETION_REQUESTED");

                note = required(r.note(), 2000, "추가 진행 내용");
                h.transition("IN_PROGRESS");
                type = "CONTINUED";
                recipient = selected.getAuthorProfileId();
            }
            default -> {
                if (!admin) {
                    owner(a, h);
                }

                if (terminal(h)) {
                    throw conflict("이미 종료된 요청입니다.");
                }

                note = required(r.note(), 2000, "취소 사유");
                h.transition("CANCELLED");
                type = admin ? "ADMIN_CANCELLED" : "CANCELLED";
                recipient = selected == null ? null : selected.getAuthorProfileId();

                if (admin) {
                    notify(h, h.getAuthorProfileId(), a, type, r.requestKey());
                }
            }
        }

        // Request lock serializes all offers, state changes, and request-key replays.
        offers.flush();
        h.touch();
        requests.flush();

        event(h, a, type, offerId, note, r.requestKey(), digest);

        if (recipient != null) {
            notify(h, recipient, a, type, r.requestKey());
        }

        return detail(h, a, admin, 0, 0);
    }

    private HelpDtos.Detail detail(
            HelpRequest h, ClubAccess a, boolean admin, int offerPage, int historyPage) {
        var selected = selected(h);
        boolean own = own(a, h.getAuthorProfileId());
        boolean all = admin || own;
        var ownOffer =
                offers.findByHelpRequestIdAndAuthorProfileId(h.getHelpRequestId(), profile(a))
                        .orElse(null);
        var rows = offers.visible(h.getHelpRequestId(), profile(a), all, page(offerPage));
        var history =
                events.visible(
                        h.getHelpRequestId(),
                        profile(a),
                        all,
                        selected != null && own(a, selected.getAuthorProfileId()),
                        page(historyPage));
        boolean helper = selected != null && own(a, selected.getAuthorProfileId());
        boolean open = h.getStatusCode().equals("OPEN");

        return new HelpDtos.Detail(
                h.getHelpRequestId(),
                h.getRevision(),
                h.getTitle(),
                h.getBody(),
                h.getAuthorName(),
                h.getStatusCode(),
                h.getLocation(),
                h.getHelpDate(),
                h.getCreatedAt(),
                own,
                !admin && own && open && !h.isOffersStarted(),
                !admin
                        && !own
                        && open
                        && (ownOffer == null || ownOffer.getStatusCode().equals("WITHDRAWN")),
                !admin && (own || helper) && h.getStatusCode().equals("MATCHED"),
                !admin && helper && h.getStatusCode().equals("IN_PROGRESS"),
                !admin && own && h.getStatusCode().equals("COMPLETION_REQUESTED"),
                !terminal(h)
                        && (admin ? permissions.hasPermission(a, ClubCapability.HELP_MANAGE) : own),
                selected != null && (all || helper) ? offerDto(h, selected, a, admin) : null,
                rows.map(o -> offerDto(h, o, a, admin)).toList(),
                offerPage,
                rows.hasNext(),
                history.map(
                                e ->
                                        new HelpDtos.Event(
                                                e.getEventId(),
                                                e.getEventType(),
                                                e.getActorName(),
                                                e.getNote(),
                                                e.getCreatedAt()))
                        .toList(),
                historyPage,
                history.hasNext());
    }

    private HelpDtos.Offer offerDto(HelpRequest h, HelpOffer o, ClubAccess a, boolean admin) {
        boolean own = own(a, o.getAuthorProfileId());
        boolean applied = o.getStatusCode().equals("APPLIED");
        String status =
                applied && !h.getStatusCode().equals("OPEN") ? "NOT_SELECTED" : o.getStatusCode();

        return new HelpDtos.Offer(
                o.getOfferId(),
                o.getAuthorName(),
                o.getBody(),
                status,
                own,
                !admin
                        && own(a, h.getAuthorProfileId())
                        && applied
                        && h.getStatusCode().equals("OPEN"),
                !admin
                        && own
                        && Set.of("OPEN", "MATCHED").contains(h.getStatusCode())
                        && Set.of("APPLIED", "SELECTED").contains(o.getStatusCode()));
    }

    private HelpDtos.RequestInput normalize(HelpDtos.RequestInput r) {
        if (r == null) {
            throw invalid("요청 내용을 입력해주세요.");
        }
        uuid(r.requestKey());
        if (r.location() != null && r.location().length() > 200) {
            throw invalid("장소는 200자 이내로 입력해주세요.");
        }
        if (r.helpDate() != null
                && (r.helpDate().getYear() < 1000 || r.helpDate().getYear() > 9999)) {
            throw invalid("도움 예정일은 1000년부터 9999년 사이로 입력해주세요.");
        }

        return new HelpDtos.RequestInput(
                required(r.title(), 200, "제목"),
                required(r.body(), 5000, "도움 내용"),
                r.location() == null ? "" : r.location().trim(),
                r.helpDate(),
                r.revision(),
                r.requestKey());
    }

    private ClubAccess access(Long clubId, String userKey, boolean admin) {
        var a = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "HELP_REQUEST", "일회성 도움 요청");

        if (admin
                && !permissions.hasAnyPermission(
                        a, ClubCapability.HELP_VIEW, ClubCapability.HELP_MANAGE)) {
            throw forbidden("도움 요청 운영 조회 권한이 없습니다.");
        }

        return a;
    }

    private void lockClub(Long id) {
        clubs.findForUpdate(id).orElseThrow(() -> missing(id));
    }

    private HelpRequest locked(Long clubId, Long id) {
        return requests.lock(clubId, id).orElseThrow(() -> missing(id));
    }

    private HelpOffer selected(HelpRequest h) {
        return h.getSelectedOfferId() == null
                ? null
                : offers.findByOfferIdAndHelpRequestId(h.getSelectedOfferId(), h.getHelpRequestId())
                        .orElseThrow(() -> missing(h.getSelectedOfferId()));
    }

    private void activeHelper(Long clubId, Long id) {
        if (profiles.findById(id)
                .flatMap(p -> members.findById(p.getClubMemberId()))
                .filter(
                        m ->
                                m.getClubId().equals(clubId)
                                        && m.getMembershipStatus().equals("ACTIVE"))
                .isEmpty()) {
            throw conflict("지원자가 현재 활동 회원이 아닙니다. 요청을 취소하거나 다른 지원자를 선택해주세요.");
        }
    }

    private void notify(HelpRequest h, Long recipient, ClubAccess a, String type, String key) {
        if (own(a, recipient)) {
            return;
        }

        profiles.findById(recipient)
                .flatMap(p -> members.findById(p.getClubMemberId()))
                .filter(
                        m ->
                                m.getClubId().equals(h.getClubId())
                                        && m.getMembershipStatus().equals("ACTIVE"))
                .ifPresent(
                        m ->
                                notifications.notifyProfile(
                                        m.getProfileId(),
                                        new NotificationCommand(
                                                h.getClubId(),
                                                "HELP_" + type,
                                                "도움 요청의 진행 상태가 변경되었습니다.",
                                                h.getTitle(),
                                                "HELP_REQUEST",
                                                h.getHelpRequestId(),
                                                "/clubs/"
                                                        + h.getClubId()
                                                        + "/more/help-requests/"
                                                        + h.getHelpRequestId(),
                                                "help:" + h.getHelpRequestId() + ":" + key)));
    }

    private void event(
            HelpRequest h,
            ClubAccess a,
            String type,
            Long offerId,
            String note,
            String key,
            String digest) {
        events.saveAndFlush(
                HelpEvent.builder()
                        .helpRequestId(h.getHelpRequestId())
                        .actorProfileId(profile(a))
                        .actorName(name(a))
                        .eventType(type)
                        .offerId(offerId)
                        .note(note)
                        .requestKey(key)
                        .requestHash(digest)
                        .build());
    }

    private boolean replayed(HelpRequest h, ClubAccess a, String key, String digest) {
        var old = events.findByHelpRequestIdAndRequestKey(h.getHelpRequestId(), key);

        if (old.isEmpty()) {
            return false;
        }

        if (!Objects.equals(old.get().getActorProfileId(), profile(a))
                || !old.get().getRequestHash().equals(digest)) {
            throw conflict("동일한 요청 번호로 다른 작업을 처리할 수 없습니다.");
        }

        return true;
    }

    private void revision(HelpRequest h, Long expected) {
        if (!Objects.equals(h.getRevision(), expected)) {
            throw conflict("내용이 변경되었습니다. 최신 내용을 확인한 뒤 다시 시도해주세요.");
        }
    }

    private void state(HelpRequest h, String status) {
        if (!h.getStatusCode().equals(status)) {
            throw conflict("현재 상태에서는 이 작업을 할 수 없습니다.");
        }
    }

    private boolean terminal(HelpRequest h) {
        return Set.of("COMPLETED", "CANCELLED").contains(h.getStatusCode());
    }

    private Long profile(ClubAccess a) {
        return a.clubProfile().getClubProfileId();
    }

    private String name(ClubAccess a) {
        return a.clubProfile().getDisplayName();
    }

    private boolean own(ClubAccess a, Long id) {
        return Objects.equals(profile(a), id);
    }

    private void owner(ClubAccess a, HelpRequest h) {
        if (!own(a, h.getAuthorProfileId())) {
            throw forbidden("요청자만 이 작업을 할 수 있습니다.");
        }
    }

    private void helper(ClubAccess a, HelpOffer o) {
        if (o == null || !own(a, o.getAuthorProfileId())) {
            throw forbidden("선택된 지원자만 이 작업을 할 수 있습니다.");
        }
    }

    private void participant(ClubAccess a, HelpRequest h, HelpOffer o) {
        if (!own(a, h.getAuthorProfileId())) {
            helper(a, o);
        }
    }

    private Long counterpart(ClubAccess a, HelpRequest h, HelpOffer o) {
        return own(a, h.getAuthorProfileId()) ? o.getAuthorProfileId() : h.getAuthorProfileId();
    }

    private PageRequest page(int n) {
        if (n < 0 || n > 10000) {
            throw invalid("페이지 번호가 올바르지 않습니다.");
        }

        return PageRequest.of(n, 20);
    }

    private String required(String s, int max, String label) {
        if (s == null || s.isBlank() || s.length() > max) {
            throw invalid(label + "은 1~" + max + "자로 입력해주세요.");
        }

        return s.trim();
    }

    private void uuid(String s) {
        try {
            if (s == null || !UUID.fromString(s).toString().equals(s)) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException e) {
            throw invalid("요청 번호가 올바르지 않습니다.");
        }
    }

    private String hash(Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            JSON.writeValueAsString(value)
                                                    .getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private SemoException.ValidationException invalid(String s) {
        return new SemoException.ValidationException(s);
    }

    private SemoException.ConflictException conflict(String s) {
        return new SemoException.ConflictException(s);
    }

    private SemoException.ForbiddenException forbidden(String s) {
        return new SemoException.ForbiddenException(s);
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("도움 요청/지원", "id", id);
    }
}
