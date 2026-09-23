package semo.back.service.feature.manitto.biz;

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
import semo.back.service.feature.manitto.vo.ManittoDtos;
import semo.back.service.feature.manitto.vo.ManittoDtos.Pair;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ManittoService {
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubRepository clubs;
    private final ManittoCampaignRepository campaigns;
    private final ManittoParticipantRepository participants;
    private final ManittoExclusionRepository exclusions;
    private final ManittoEventRepository events;
    private final ClubProfileRepository profiles;
    private final ClubMemberRepository members;
    private final ClubNotificationPublisher notifications;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> STATES =
            Set.of("OPEN", "CLOSED", "ASSIGNED", "ENDED", "REVEALED", "CANCELLED");
    private static final Set<String> PUBLIC_EVENTS =
            Set.of("CREATE", "CLOSE", "REOPEN", "DRAW", "END", "REVEAL", "CANCEL");
    private static final Set<String> ADMIN_EVENTS =
            Set.of("CREATE", "CLOSE", "REOPEN", "DRAW", "END", "REVEAL", "CANCEL", "EXCLUSIONS");

    public ManittoDtos.Page list(
            Long clubId, String userKey, boolean admin, String status, String query, int page) {
        var a = access(clubId, userKey, admin);

        if (!"ALL".equals(status) && !STATES.contains(status == null ? "" : status)) {
            throw invalid("상태를 확인해주세요.");
        }
        if (query == null || query.length() > 100) {
            throw invalid("검색어는 100자 이내로 입력해주세요.");
        }

        String term = query.trim().toLowerCase(Locale.ROOT);

        term =
                term.isEmpty()
                        ? ""
                        : "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";

        var rows = campaigns.search(clubId, status, term, page(page));

        return new ManittoDtos.Page(
                rows.map(
                                m ->
                                        new ManittoDtos.Summary(
                                                m.getManittoId(),
                                                m.getTitle(),
                                                m.getStatusCode(),
                                                participants.countByManittoIdAndActiveTrue(
                                                        m.getManittoId())))
                        .toList(),
                page,
                rows.hasNext(),
                admin && manager(a));
    }

    public ManittoDtos.Detail detail(
            Long clubId, String userKey, Long id, boolean admin, int page) {
        var a = access(clubId, userKey, admin);

        return detail(
                campaigns.findByManittoIdAndClubId(id, clubId).orElseThrow(() -> missing(id)),
                a,
                admin,
                page);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "마니또·비밀 친구", successDetail = "마니또 모집 등록")
    public ManittoDtos.Detail create(Long clubId, String userKey, ManittoDtos.CreateInput input) {
        lockClub(clubId);
        var a = access(clubId, userKey, true);
        requireManager(a);
        if (input == null) {
            throw invalid("모집 내용을 입력해주세요.");
        }
        uuid(input.requestKey());

        var r =
                new ManittoDtos.CreateInput(
                        required(input.title(), 200, "제목"),
                        required(input.description(), 3000, "진행 안내"),
                        input.requestKey());
        String digest = hash(r);
        var prior = campaigns.findByClubIdAndRequestKey(clubId, r.requestKey());

        if (prior.isPresent()) {
            var m = prior.get();

            if (!m.getCreatedByProfileId().equals(profile(a))
                    || !m.getRequestHash().equals(digest)) {
                throw conflict("같은 요청 번호로 다른 모집을 저장할 수 없습니다.");
            }

            return detail(m, a, true, 0);
        }

        var m =
                campaigns.saveAndFlush(
                        ManittoCampaign.builder()
                                .clubId(clubId)
                                .title(r.title())
                                .description(r.description())
                                .statusCode("OPEN")
                                .revision(0L)
                                .createdByProfileId(profile(a))
                                .requestKey(r.requestKey())
                                .requestHash(digest)
                                .build());

        event(m, a, "CREATE", "", r.requestKey(), digest);
        ClubActivityContextHolder.setSource("MANITTO", m.getManittoId(), null);

        return detail(m, a, true, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "마니또·비밀 친구", successDetail = "마니또 운영 상태 변경")
    public ManittoDtos.Detail operate(
            Long clubId, String userKey, Long id, String action, ManittoDtos.ActionInput input) {
        lockClub(clubId);
        var a = access(clubId, userKey, true);
        requireManager(a);
        var m = lock(clubId, id);
        validate(input);

        String type = action.toUpperCase(Locale.ROOT);
        String digest = hash(List.of(type, input));

        if (!Set.of("CLOSE", "REOPEN", "EXCLUSIONS", "DRAW", "END", "REVEAL", "CANCEL")
                .contains(type)) {
            throw invalid("지원하지 않는 작업입니다.");
        }

        if (replay(m, a, input.requestKey(), digest)) {
            return detail(m, a, true, 0);
        }

        revision(m, input.revision());

        String note = "";

        switch (type) {
            case "CLOSE" -> {
                state(m, "OPEN");

                m.transition("CLOSED");
            }
            case "REOPEN" -> {
                state(m, "CLOSED");

                m.transition("OPEN");
            }
            case "EXCLUSIONS" -> {
                state(m, "CLOSED");

                var pairs = normalizePairs(m, input.exclusions());

                exclusions.deleteByManittoId(id);
                exclusions.flush();
                exclusions.saveAll(
                        pairs.stream()
                                .map(
                                        p ->
                                                ManittoExclusion.builder()
                                                        .manittoId(id)
                                                        .firstProfileId(p.firstProfileId())
                                                        .secondProfileId(p.secondProfileId())
                                                        .build())
                                .toList());
                m.touch();
            }
            case "DRAW" -> {
                state(m, "CLOSED");

                var rows = participants.findByManittoIdAndActiveTrueOrderByParticipantId(id);
                var eligible =
                        rows.stream()
                                .filter(p -> activeMember(clubId, p.getProfileId()).isPresent())
                                .toList();
                var result =
                        ManittoMatcher.match(
                                eligible.stream().map(ManittoParticipant::getProfileId).toList(),
                                pairs(id));

                // Only persist after a complete matching exists. Departed members are omitted,
                // never partially assigned.
                for (var p : rows) {
                    if (result.containsKey(p.getProfileId())) {
                        p.assign(result.get(p.getProfileId()));
                    } else {
                        p.withdraw();
                    }
                }

                m.transition("ASSIGNED");

                notifyParticipants(m, eligible, "DRAW", input.requestKey());
            }
            case "END" -> {
                state(m, "ASSIGNED");

                m.transition("ENDED");
            }
            case "REVEAL" -> {
                state(m, "ENDED");

                m.transition("REVEALED");

                notifyParticipants(
                        m,
                        participants.findByManittoIdAndActiveTrueOrderByParticipantId(id),
                        "REVEAL",
                        input.requestKey());
            }
            case "CANCEL" -> {
                if (Set.of("REVEALED", "CANCELLED").contains(m.getStatusCode())) {
                    throw conflict("이미 공개하거나 취소한 모임은 변경할 수 없습니다.");
                }

                note = required(input.note(), 1000, "취소 사유");
                m.transition("CANCELLED");

                notifyParticipants(
                        m,
                        participants.findByManittoIdAndActiveTrueOrderByParticipantId(id),
                        "CANCEL",
                        input.requestKey());
            }
            default -> throw invalid("지원하지 않는 작업입니다.");
        }

        campaigns.flush();

        event(m, a, type, note, input.requestKey(), digest);
        ClubActivityContextHolder.setSource("MANITTO", id, null);

        return detail(m, a, true, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public ManittoDtos.Detail participate(
            Long clubId, String userKey, Long id, String action, ManittoDtos.ActionInput input) {
        lockClub(clubId);
        var a = access(clubId, userKey, false);
        var m = lock(clubId, id);
        validate(input);
        if (!Set.of("join", "withdraw", "confirm").contains(action)) {
            throw invalid("지원하지 않는 작업입니다.");
        }

        String type = action.toUpperCase(Locale.ROOT), digest = hash(List.of(type, input));

        if (replay(m, a, input.requestKey(), digest)) {
            return detail(m, a, false, 0);
        }

        var p = participants.findByManittoIdAndProfileId(id, profile(a)).orElse(null);

        // Personal actions validate current lifecycle/own row, not other members' changing
        // revision.
        switch (action) {
            case "join" -> {
                if (!Boolean.TRUE.equals(input.agreed())) {
                    throw invalid("짝 배정과 종료 후 이름·짝 공개에 동의해주세요.");
                }
                state(m, "OPEN");
                if (p != null && p.isActive()) {
                    throw conflict("이미 참가 중입니다.");
                }
                if (participants.countByManittoIdAndActiveTrue(id) >= 100) {
                    throw conflict("참가는 최대 100명까지 가능합니다.");
                }

                if (p == null) {
                    participants.save(
                            ManittoParticipant.builder()
                                    .manittoId(id)
                                    .profileId(profile(a))
                                    .displayName(a.clubProfile().getDisplayName())
                                    .active(true)
                                    .confirmed(false)
                                    .build());
                } else {
                    p.enroll(a.clubProfile().getDisplayName());
                }

                m.touch();
            }
            case "withdraw" -> {
                state(m, "OPEN");
                if (p == null || !p.isActive()) {
                    throw conflict("참가 중인 회원만 철회할 수 있습니다.");
                }

                p.withdraw();
                m.touch();
            }
            case "confirm" -> {
                if (!Set.of("ASSIGNED", "ENDED", "REVEALED").contains(m.getStatusCode())) {
                    throw conflict("아직 짝을 확인할 수 없습니다.");
                }
                if (p == null || !p.isActive() || p.getTargetProfileId() == null) {
                    throw forbidden("배정된 참가자만 본인의 짝을 확인할 수 있습니다.");
                }

                p.confirm();
            }
            default -> throw invalid("지원하지 않는 작업입니다.");
        }

        participants.flush();
        campaigns.flush();

        event(m, a, type, "", input.requestKey(), digest);

        return detail(m, a, false, 0);
    }

    private ManittoDtos.Detail detail(ManittoCampaign m, ClubAccess a, boolean admin, int page) {
        var rows = participants.findByManittoIdAndActiveTrueOrderByParticipantId(m.getManittoId());
        var me =
                rows.stream()
                        .filter(p -> p.getProfileId().equals(profile(a)))
                        .findFirst()
                        .orElse(null);
        boolean revealed = m.getStatusCode().equals("REVEALED"),
                assigned = Set.of("ASSIGNED", "ENDED", "REVEALED").contains(m.getStatusCode()),
                open = m.getStatusCode().equals("OPEN");
        Map<Long, String> names =
                rows.stream()
                        .collect(
                                Collectors.toMap(
                                        ManittoParticipant::getProfileId,
                                        ManittoParticipant::getDisplayName));
        var history =
                events.findByManittoIdAndEventTypeInOrderByEventIdDesc(
                        m.getManittoId(), admin ? ADMIN_EVENTS : PUBLIC_EVENTS, page(page));

        return new ManittoDtos.Detail(
                m.getManittoId(),
                m.getRevision(),
                m.getTitle(),
                m.getDescription(),
                m.getStatusCode(),
                rows.size(),
                me != null,
                admin && manager(a),
                !admin && open && me == null && rows.size() < 100,
                !admin && open && me != null,
                !admin && assigned && me != null && !me.isConfirmed(),
                !admin && assigned && me != null && me.isConfirmed()
                        ? names.get(me.getTargetProfileId())
                        : null,
                admin
                        ? rows.stream()
                                .map(
                                        p ->
                                                new ManittoDtos.Participant(
                                                        p.getProfileId(),
                                                        p.getDisplayName(),
                                                        p.isConfirmed()))
                                .toList()
                        : List.of(),
                admin ? pairs(m.getManittoId()) : List.of(),
                revealed
                        ? rows.stream()
                                .map(
                                        p ->
                                                new ManittoDtos.Match(
                                                        p.getDisplayName(),
                                                        names.get(p.getTargetProfileId())))
                                .toList()
                        : List.of(),
                history.map(
                                e ->
                                        new ManittoDtos.Event(
                                                e.getEventId(),
                                                e.getEventType(),
                                                e.getActorName(),
                                                e.getNote(),
                                                e.getCreatedAt()))
                        .toList(),
                page,
                history.hasNext());
    }

    private List<Pair> normalizePairs(ManittoCampaign m, List<Pair> input) {
        if (input == null || input.size() > 500) {
            throw invalid("제외 조건은 최대 500쌍까지 설정할 수 있습니다.");
        }

        var ids =
                participants
                        .findByManittoIdAndActiveTrueOrderByParticipantId(m.getManittoId())
                        .stream()
                        .map(ManittoParticipant::getProfileId)
                        .collect(Collectors.toSet());
        Set<Pair> unique = new LinkedHashSet<>();

        for (var pair : input) {
            if (pair == null
                    || pair.firstProfileId() == null
                    || pair.secondProfileId() == null
                    || pair.firstProfileId().equals(pair.secondProfileId())
                    || !ids.contains(pair.firstProfileId())
                    || !ids.contains(pair.secondProfileId())) {
                throw invalid("서로 다른 참가자 두 명을 선택해주세요.");
            }
            if (!unique.add(
                    new Pair(
                            Math.min(pair.firstProfileId(), pair.secondProfileId()),
                            Math.max(pair.firstProfileId(), pair.secondProfileId())))) {
                throw invalid("중복된 제외 조건입니다.");
            }
        }

        return List.copyOf(unique);
    }

    private List<Pair> pairs(Long id) {
        return exclusions.findByManittoIdOrderByExclusionId(id).stream()
                .map(e -> new Pair(e.getFirstProfileId(), e.getSecondProfileId()))
                .toList();
    }

    private void notifyParticipants(
            ManittoCampaign m, List<ManittoParticipant> rows, String type, String key) {
        for (var p : rows) {
            activeMember(m.getClubId(), p.getProfileId())
                    .ifPresent(
                            member ->
                                    notifications.notifyProfile(
                                            member.getProfileId(),
                                            new NotificationCommand(
                                                    m.getClubId(),
                                                    "MANITTO_" + type,
                                                    switch (type) {
                                                        case "DRAW" -> "마니또 짝이 배정되었습니다.";
                                                        case "REVEAL" -> "마니또 결과가 공개되었습니다.";
                                                        default -> "마니또가 취소되었습니다.";
                                                    },
                                                    "마니또 화면에서 확인해주세요.",
                                                    "MANITTO",
                                                    m.getManittoId(),
                                                    "/clubs/"
                                                            + m.getClubId()
                                                            + "/more/manitto/"
                                                            + m.getManittoId(),
                                                    "manitto:" + m.getManittoId() + ":" + key)));
        }
    }

    private Optional<ClubMember> activeMember(Long clubId, Long profileId) {
        return profiles.findById(profileId)
                .flatMap(p -> members.findById(p.getClubMemberId()))
                .filter(
                        m ->
                                m.getClubId().equals(clubId)
                                        && m.getMembershipStatus().equals("ACTIVE"));
    }

    private void event(
            ManittoCampaign m, ClubAccess a, String type, String note, String key, String digest) {
        events.saveAndFlush(
                ManittoEvent.builder()
                        .manittoId(m.getManittoId())
                        .actorProfileId(profile(a))
                        .actorName(a.clubProfile().getDisplayName())
                        .eventType(type)
                        .note(note)
                        .requestKey(key)
                        .requestHash(digest)
                        .build());
    }

    private boolean replay(ManittoCampaign m, ClubAccess a, String key, String digest) {
        var old = events.findByManittoIdAndRequestKey(m.getManittoId(), key);

        if (old.isEmpty()) {
            return false;
        }

        if (!old.get().getActorProfileId().equals(profile(a))
                || !old.get().getRequestHash().equals(digest)) {
            throw conflict("같은 요청 번호로 다른 작업을 처리할 수 없습니다.");
        }

        return true;
    }

    private ClubAccess access(Long clubId, String key, boolean admin) {
        var a = accessResolver.requireActiveMember(clubId, key);

        features.requireFeatureEnabled(clubId, "MANITTO", "마니또·비밀 친구");

        if (admin
                && !permissions.hasAnyPermission(
                        a, ClubCapability.MANITTO_VIEW, ClubCapability.MANITTO_MANAGE)) {
            throw forbidden("마니또 운영 조회 권한이 없습니다.");
        }

        return a;
    }

    private boolean manager(ClubAccess a) {
        return permissions.hasPermission(a, ClubCapability.MANITTO_MANAGE);
    }

    private void requireManager(ClubAccess a) {
        if (!manager(a)) {
            throw forbidden("마니또 운영 권한이 없습니다.");
        }
    }

    private void lockClub(Long id) {
        clubs.findForUpdate(id).orElseThrow(() -> missing(id));
    }

    private ManittoCampaign lock(Long clubId, Long id) {
        return campaigns.lock(clubId, id).orElseThrow(() -> missing(id));
    }

    private Long profile(ClubAccess a) {
        return a.clubProfile().getClubProfileId();
    }

    private void revision(ManittoCampaign m, Long rev) {
        if (!Objects.equals(m.getRevision(), rev)) {
            throw conflict("참가자나 상태가 변경되었습니다. 창을 닫고 최신 내용을 확인한 뒤 다시 시도해주세요.");
        }
    }

    private void state(ManittoCampaign m, String state) {
        if (!m.getStatusCode().equals(state)) {
            throw conflict("현재 상태에서는 이 작업을 할 수 없습니다.");
        }
    }

    private void validate(ManittoDtos.ActionInput r) {
        if (r == null || r.revision() == null || r.revision() < 0) {
            throw invalid("버전을 확인해주세요.");
        }
        uuid(r.requestKey());
        if (r.note() != null && r.note().length() > 1000) {
            throw invalid("사유는 1,000자 이내로 입력해주세요.");
        }
        if (r.exclusions() != null && r.exclusions().size() > 500) {
            throw invalid("제외 조건은 최대 500쌍입니다.");
        }
    }

    private void uuid(String key) {
        try {
            if (key == null || !UUID.fromString(key).toString().equals(key)) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException e) {
            throw invalid("요청 번호를 확인해주세요.");
        }
    }

    private PageRequest page(int page) {
        if (page < 0 || page > 10000) {
            throw invalid("페이지 번호를 확인해주세요.");
        }

        return PageRequest.of(page, 20);
    }

    private String required(String value, int max, String label) {
        if (value == null || value.isBlank() || value.length() > max) {
            throw invalid(label + "은 1~" + max + "자로 입력해주세요.");
        }

        return value.trim();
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
        return new SemoException.ResourceNotFoundException("마니또", "id", id);
    }
}
