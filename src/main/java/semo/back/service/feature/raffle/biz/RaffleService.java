package semo.back.service.feature.raffle.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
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
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.*;
import semo.back.service.feature.raffle.vo.RaffleDtos;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class RaffleService {
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubRepository clubs;
    private final RaffleCampaignRepository campaigns;
    private final RaffleEntryRepository entries;
    private final RaffleRoundRepository rounds;
    private final RaffleSelectionRepository selections;
    private final RaffleEventRepository events;
    private final ClubNotificationPublisher notifications;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public RaffleDtos.Page list(
            Long clubId, String userKey, boolean admin, String status, String query, int page) {
        var access = access(clubId, userKey, admin, false);

        if (status == null
                || !(admin
                                ? Set.of("ALL", "DRAFT", "OPEN", "CLOSED", "DRAWN", "CANCELLED")
                                : Set.of("ALL", "OPEN", "CLOSED", "DRAWN", "CANCELLED"))
                        .contains(status)) {
            throw invalid("추첨 상태를 확인해주세요.");
        }
        if (query == null || query.length() > 100) {
            throw invalid("검색어는 100자 이내로 입력해주세요.");
        }

        String term = query.trim().toLowerCase(Locale.ROOT);

        term =
                term.isEmpty()
                        ? ""
                        : "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";

        var rows = campaigns.search(clubId, admin, status, term, page(page));

        return new RaffleDtos.Page(
                rows.map(
                                r ->
                                        new RaffleDtos.Summary(
                                                r.getRaffleId(),
                                                r.getTitle(),
                                                r.getStatusCode(),
                                                r.getWinnerCount()))
                        .toList(),
                page,
                rows.hasNext(),
                admin && manage(access));
    }

    public RaffleDtos.Detail detail(
            Long clubId, String userKey, Long id, boolean admin, int roundPage) {
        var access = access(clubId, userKey, admin, false);
        var r =
                campaigns
                        .findByRaffleIdAndClubIdAndDeletedFalse(id, clubId)
                        .orElseThrow(() -> missing(id));

        visible(r, admin);

        return detail(r, access, admin, roundPage);
    }

    public RaffleDtos.EntryPage entrants(Long clubId, String userKey, Long id, int page) {
        access(clubId, userKey, true, false);
        campaigns.findByRaffleIdAndClubIdAndDeletedFalse(id, clubId).orElseThrow(() -> missing(id));

        var rows = entries.findByRaffleIdOrderByEntryIdDesc(id, page(page));

        return new RaffleDtos.EntryPage(rows.map(this::entryDto).toList(), page, rows.hasNext());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "무료 추첨", successDetail = "무료 추첨 초안을 저장했습니다.")
    public RaffleDtos.Detail create(Long clubId, String userKey, RaffleDtos.DraftRequest input) {
        var access = access(clubId, userKey, true, true);
        var request = draft(input);
        String digest = hash(request);

        clubs.findForUpdate(clubId).orElseThrow(() -> missing(clubId));

        var prior = campaigns.findByClubIdAndRequestKey(clubId, request.requestKey());

        if (prior.isPresent()) {
            var r = prior.get();

            visible(r, true);

            if (!r.getRequestHash().equals(digest)
                    || !r.getCreatedByProfileId().equals(profile(access))) {
                throw conflict("같은 요청 번호로 다른 초안을 저장할 수 없습니다.");
            }

            return detail(r, access, true, 0);
        }

        var r =
                campaigns.saveAndFlush(
                        RaffleCampaign.builder()
                                .clubId(clubId)
                                .title(request.title())
                                .prizeDescription(request.prizeDescription())
                                .rules(request.rules())
                                .winnerCount(request.winnerCount())
                                .statusCode("DRAFT")
                                .revision(0L)
                                .createdByProfileId(profile(access))
                                .requestKey(request.requestKey())
                                .requestHash(digest)
                                .build());

        record(r, access, "CREATED", request.requestKey(), hash(List.of("CREATE", request)), "");
        source(r);

        return detail(r, access, true, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "무료 추첨", successDetail = "무료 추첨 초안을 수정했습니다.")
    public RaffleDtos.Detail edit(
            Long clubId, String userKey, Long id, RaffleDtos.DraftRequest input) {
        var access = access(clubId, userKey, true, true);
        var r = lock(clubId, id);

        visible(r, true);

        var request = draft(input);
        String digest = hash(List.of("EDIT", request));

        if (replay(r, access, request.requestKey(), digest)) {
            return detail(r, access, true, 0);
        }

        revision(r.getRevision(), request.revision());
        state(r, "DRAFT");

        r.edit(request.title(), request.prizeDescription(), request.rules(), request.winnerCount());
        campaigns.flush();
        record(r, access, "EDITED", request.requestKey(), digest, "");
        source(r);

        return detail(r, access, true, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "무료 추첨", successDetail = "무료 추첨 운영 상태를 변경했습니다.")
    public RaffleDtos.Detail operate(
            Long clubId, String userKey, Long id, String action, RaffleDtos.ActionRequest request) {
        var access = access(clubId, userKey, true, true);
        var r = lock(clubId, id);

        check(request);

        String digest = hash(List.of(action, request));

        if (replay(r, access, request.requestKey(), digest)) {
            if (r.isDeleted()) {
                return null;
            }

            visible(r, true);

            return detail(r, access, true, 0);
        }

        visible(r, true);

        revision(r.getRevision(), request.revision());

        String note = "";

        switch (action) {
            case "publish" -> {
                state(r, "DRAFT");

                r.transition("OPEN", LocalDateTime.now());
            }
            case "close" -> {
                state(r, "OPEN");

                r.transition("CLOSED", LocalDateTime.now());
            }
            case "delete" -> {
                state(r, "DRAFT");

                r.delete();
            }
            case "cancel" -> {
                if (!Set.of("OPEN", "CLOSED").contains(r.getStatusCode())) {
                    throw conflict("응모 중 또는 마감한 추첨만 취소할 수 있습니다.");
                }

                note = required(request.reason(), 1000, "취소 사유");
                r.transition("CANCELLED", LocalDateTime.now());
            }
            case "draw" -> {
                state(r, "CLOSED");

                draw(r, access, null, "최초 추첨");
                r.transition("DRAWN", LocalDateTime.now());
            }
            case "redraw" -> {
                state(r, "DRAWN");

                note = required(request.reason(), 1000, "재추첨 사유");

                if (request.selectionId() == null) {
                    throw invalid("교체할 당첨자를 선택해주세요.");
                }

                var previous =
                        selections
                                .findBySelectionIdAndRaffleId(request.selectionId(), id)
                                .orElseThrow(() -> missing(request.selectionId()));

                if (!previous.isCurrentWinner()) {
                    throw conflict("이미 교체된 당첨자입니다.");
                }

                draw(r, access, previous, note);
                r.touch();
            }
            default -> throw invalid("추첨 작업을 확인해주세요.");
        }

        campaigns.flush();
        record(r, access, action.toUpperCase(Locale.ROOT), request.requestKey(), digest, note);
        source(r);

        return r.isDeleted() ? null : detail(r, access, true, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public RaffleDtos.Detail participate(
            Long clubId, String userKey, Long id, String action, RaffleDtos.ActionRequest request) {
        var access = access(clubId, userKey, false, false);
        var r = lock(clubId, id);

        visible(r, false);
        check(request);

        String digest = hash(List.of(action, request));

        if (replay(r, access, request.requestKey(), digest)) {
            return detail(r, access, false, 0);
        }

        var mine = entries.findByRaffleIdAndClubProfileId(id, profile(access)).orElse(null);

        switch (action) {
            case "enter" -> {
                state(r, "OPEN");
                if (!Boolean.TRUE.equals(request.agree())) {
                    throw invalid("응모 조건과 당첨자 이름 공개에 동의해주세요.");
                }
                revision(mine == null ? 0L : mine.getRevision(), request.revision());
                if (mine != null && mine.isEntered()) {
                    throw conflict("이미 응모했습니다.");
                }

                if (mine == null) {
                    mine =
                            RaffleEntry.builder()
                                    .raffleId(id)
                                    .clubProfileId(profile(access))
                                    .displayName(access.clubProfile().getDisplayName())
                                    .entered(false)
                                    .revision(0L)
                                    .build();
                }

                mine.enter(access.clubProfile().getDisplayName());
                entries.saveAndFlush(mine);
            }
            case "withdraw" -> {
                state(r, "OPEN");
                if (mine == null || !mine.isEntered()) {
                    throw conflict("현재 응모 내역이 없습니다.");
                }
                revision(mine.getRevision(), request.revision());

                mine.withdraw();
                entries.flush();
            }
            case "confirm" -> {
                state(r, "DRAWN");
                revision(r.getRevision(), request.revision());
                if (request.selectionId() == null) {
                    throw invalid("당첨 내역을 선택해주세요.");
                }

                var winner =
                        selections
                                .findBySelectionIdAndRaffleId(request.selectionId(), id)
                                .orElseThrow(() -> missing(request.selectionId()));

                if (mine == null || !winner.getEntryId().equals(mine.getEntryId())) {
                    throw new SemoException.ForbiddenException("본인의 당첨 내역만 확인할 수 있습니다.");
                }
                if (!winner.isCurrentWinner() || winner.getConfirmedAt() != null) {
                    throw conflict("현재 확인 가능한 당첨 내역이 아닙니다.");
                }

                winner.confirm(LocalDateTime.now());
                selections.flush();
            }
            default -> throw invalid("응모 작업을 확인해주세요.");
        }

        record(r, access, action.toUpperCase(Locale.ROOT), request.requestKey(), digest, "");

        return detail(r, access, false, 0);
    }

    private void draw(
            RaffleCampaign r, ClubAccess access, RaffleSelection previous, String reason) {
        // Only explicit, non-withdrawn entries whose membership is still active enter this pool.
        // Every selection ever made is excluded, including winners replaced in earlier rounds.
        var pool = new ArrayList<>(entries.eligible(r.getClubId(), r.getRaffleId()));

        if (pool.isEmpty()) {
            throw conflict("추첨 가능한 응모자가 없습니다.");
        }

        int count = previous == null ? Math.min(r.getWinnerCount(), pool.size()) : 1;

        Collections.shuffle(pool, RANDOM);

        var round =
                rounds.saveAndFlush(
                        RaffleRound.builder()
                                .raffleId(r.getRaffleId())
                                .roundNumber(rounds.countByRaffleId(r.getRaffleId()) + 1)
                                .reason(reason)
                                .eligibleCount(pool.size())
                                .selectedCount(count)
                                .actorProfileId(profile(access))
                                .build());

        if (previous != null) {
            previous.replace();
            selections.flush();

            notify(
                    r,
                    entries.findById(previous.getEntryId()).orElseThrow().getClubProfileId(),
                    "REPLACED",
                    "재추첨으로 당첨 상태가 변경되었습니다.",
                    round.getRoundId());
        }

        for (int i = 0; i < count; i++) {
            var candidate = pool.get(i);

            selections.save(
                    RaffleSelection.builder()
                            .raffleId(r.getRaffleId())
                            .roundId(round.getRoundId())
                            .entryId(candidate.getEntryId())
                            .displayName(candidate.getDisplayName())
                            .slotNumber(previous == null ? i + 1 : previous.getSlotNumber())
                            .currentWinner(true)
                            .replacesSelectionId(
                                    previous == null ? null : previous.getSelectionId())
                            .build());

            notify(
                    r,
                    candidate.getClubProfileId(),
                    "WINNER",
                    "무료 추첨에 당첨되었습니다.",
                    round.getRoundId());
        }

        selections.flush();
    }

    private RaffleDtos.Detail detail(
            RaffleCampaign r, ClubAccess access, boolean admin, int roundPage) {
        var mine =
                entries.findByRaffleIdAndClubProfileId(r.getRaffleId(), profile(access))
                        .orElse(null);
        var history = rounds.findByRaffleIdOrderByRoundNumberDesc(r.getRaffleId(), page(roundPage));
        var grouped =
                history.isEmpty()
                        ? Map.<Long, List<RaffleSelection>>of()
                        : selections
                                .findByRoundIdInOrderBySlotNumber(
                                        history.map(RaffleRound::getRoundId).toList())
                                .stream()
                                .collect(Collectors.groupingBy(RaffleSelection::getRoundId));
        var current =
                selections.findByRaffleIdAndCurrentWinnerTrueOrderBySlotNumber(r.getRaffleId());
        String cancel =
                r.getStatusCode().equals("CANCELLED")
                        ? events.findFirstByRaffleIdAndEventTypeOrderByEventIdDesc(
                                        r.getRaffleId(), "CANCEL")
                                .map(RaffleEvent::getNote)
                                .orElse("")
                        : "";

        return new RaffleDtos.Detail(
                r.getRaffleId(),
                r.getRevision(),
                r.getTitle(),
                r.getPrizeDescription(),
                r.getRules(),
                r.getWinnerCount(),
                r.getStatusCode(),
                r.getPublishedAt(),
                r.getClosedAt(),
                cancel,
                entries.countByRaffleIdAndEnteredTrue(r.getRaffleId()),
                entries.eligibleCount(r.getClubId(), r.getRaffleId()),
                mine == null ? null : entryDto(mine),
                current.stream().map(s -> winner(s, mine, admin)).toList(),
                history.map(
                                h ->
                                        new RaffleDtos.Round(
                                                h.getRoundId(),
                                                h.getRoundNumber(),
                                                h.getReason(),
                                                h.getEligibleCount(),
                                                h.getSelectedCount(),
                                                h.getCreatedAt(),
                                                grouped
                                                        .getOrDefault(h.getRoundId(), List.of())
                                                        .stream()
                                                        .map(s -> winner(s, mine, admin))
                                                        .toList()))
                        .toList(),
                roundPage,
                history.hasNext(),
                admin && manage(access));
    }

    private RaffleDtos.Winner winner(RaffleSelection s, RaffleEntry entry, boolean admin) {
        boolean mine = entry != null && entry.getEntryId().equals(s.getEntryId());

        return new RaffleDtos.Winner(
                s.getSelectionId(),
                s.getSlotNumber(),
                s.getDisplayName(),
                s.isCurrentWinner(),
                s.getReplacesSelectionId(),
                s.getConfirmedAt(),
                mine,
                !admin && mine && s.isCurrentWinner() && s.getConfirmedAt() == null);
    }

    private RaffleDtos.Entry entryDto(RaffleEntry e) {
        return new RaffleDtos.Entry(
                e.getEntryId(),
                e.getRevision(),
                e.getDisplayName(),
                e.isEntered(),
                e.getUpdatedAt());
    }

    private boolean replay(RaffleCampaign r, ClubAccess access, String key, String digest) {
        var previous = events.findByRaffleIdAndRequestKey(r.getRaffleId(), key);

        if (previous.isEmpty()) {
            return false;
        }

        if (!previous.get().getActorProfileId().equals(profile(access))
                || !previous.get().getRequestHash().equals(digest)) {
            throw conflict("같은 요청 번호로 다른 작업을 처리할 수 없습니다.");
        }

        return true;
    }

    private void record(
            RaffleCampaign r, ClubAccess a, String type, String key, String digest, String note) {
        events.saveAndFlush(
                RaffleEvent.builder()
                        .raffleId(r.getRaffleId())
                        .actorProfileId(profile(a))
                        .eventType(type)
                        .requestKey(key)
                        .requestHash(digest)
                        .note(note)
                        .build());
    }

    private void notify(RaffleCampaign r, Long recipient, String type, String title, Long round) {
        notifications.notifyClubProfile(
                recipient,
                new NotificationCommand(
                        r.getClubId(),
                        "RAFFLE_" + type,
                        title,
                        r.getTitle(),
                        "RAFFLE",
                        r.getRaffleId(),
                        "/clubs/" + r.getClubId() + "/more/raffles/" + r.getRaffleId(),
                        "raffle:" + round + ":" + type));
    }

    private RaffleDtos.DraftRequest draft(RaffleDtos.DraftRequest r) {
        if (r == null || r.winnerCount() == null || r.winnerCount() < 1 || r.winnerCount() > 100) {
            throw invalid("당첨 인원은 1~100명으로 설정해주세요.");
        }
        uuid(r.requestKey());

        return new RaffleDtos.DraftRequest(
                required(r.title(), 200, "제목"),
                required(r.prizeDescription(), 3000, "경품 안내"),
                required(r.rules(), 3000, "응모 조건"),
                r.winnerCount(),
                r.revision(),
                r.requestKey());
    }

    private void check(RaffleDtos.ActionRequest r) {
        if (r == null || r.revision() == null || r.revision() < 0) {
            throw invalid("버전을 확인해주세요.");
        }
        uuid(r.requestKey());
    }

    private ClubAccess access(Long clubId, String userKey, boolean admin, boolean write) {
        var a = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "FREE_RAFFLE", "무료 추첨");

        if ((admin
                        && !permissions.hasAnyPermission(
                                a, ClubCapability.RAFFLE_VIEW, ClubCapability.RAFFLE_MANAGE))
                || (write && !manage(a))) {
            throw new SemoException.ForbiddenException("추첨 운영 권한이 없습니다.");
        }

        return a;
    }

    private boolean manage(ClubAccess a) {
        return permissions.hasPermission(a, ClubCapability.RAFFLE_MANAGE);
    }

    private Long profile(ClubAccess a) {
        return a.clubProfile().getClubProfileId();
    }

    private RaffleCampaign lock(Long clubId, Long id) {
        return campaigns.lock(clubId, id).orElseThrow(() -> missing(id));
    }

    private void visible(RaffleCampaign r, boolean admin) {
        if (r.isDeleted() || (!admin && r.getStatusCode().equals("DRAFT"))) {
            throw missing(r.getRaffleId());
        }
    }

    private void state(RaffleCampaign r, String expected) {
        if (!r.getStatusCode().equals(expected)) {
            throw conflict("추첨 상태가 변경되었거나 지금은 처리할 수 없는 작업입니다.");
        }
    }

    private void revision(Long actual, Long expected) {
        if (!Objects.equals(actual, expected)) {
            throw conflict("내용이 변경되었습니다. 최신 내용을 확인한 뒤 다시 시도해주세요.");
        }
    }

    private PageRequest page(int n) {
        if (n < 0 || n > 10000) {
            throw invalid("페이지 번호를 확인해주세요.");
        }

        return PageRequest.of(n, 20);
    }

    private String required(String value, int max, String label) {
        if (value == null || value.isBlank() || value.length() > max) {
            throw invalid(label + "은 1~" + max + "자로 입력해주세요.");
        }

        return value.trim();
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

    private void source(RaffleCampaign r) {
        ClubActivityContextHolder.setSource("RAFFLE", r.getRaffleId(), null);
    }

    private SemoException.ValidationException invalid(String message) {
        return new SemoException.ValidationException(message);
    }

    private SemoException.ConflictException conflict(String message) {
        return new SemoException.ConflictException(message);
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("무료 추첨", "id", id);
    }
}
