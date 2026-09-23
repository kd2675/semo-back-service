package semo.back.service.feature.benefit.biz;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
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

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.benefit.vo.BenefitContracts.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubBenefitService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter INPUT_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    private final ClubRepository clubs;
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final MembershipBenefitRepository benefits;
    private final BenefitIssuanceRepository issuances;
    private final BenefitEventRepository events;
    private final BenefitOperationRepository operations;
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
            boolean myOnly,
            Long benefitId) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        PageRequest paging = page(page);
        String search = text(query, 100, false).toLowerCase(Locale.ROOT),
                filter = text(status, 20, true).toUpperCase(Locale.ROOT);

        if (!Set.of("ALL", "ACTIVE", "PAUSED", "CLOSED").contains(filter)) {
            throw validation("혜택 상태 필터를 확인해주세요.");
        }

        List<MembershipBenefit> rows;
        boolean hasMore;

        if (benefitId != null) {
            rows = List.of(benefit(clubId, benefitId));
            hasMore = false;
        } else {
            var feed = benefits.findFeed(clubId, id(access), filter, search, myOnly, paging);

            rows = feed.getContent();
            hasMore = feed.hasNext();
        }

        var states =
                states(
                        rows.stream().map(MembershipBenefit::getMembershipBenefitId).toList(),
                        id(access));
        LocalDate today = today();

        return new Home(
                clubId,
                access.club().getName(),
                rights.view(),
                rights.manage(),
                today,
                rows.stream()
                        .map(
                                row ->
                                        toBenefit(
                                                row,
                                                rights,
                                                states.get(row.getMembershipBenefitId()),
                                                today))
                        .toList(),
                hasMore,
                issuances.countPending(clubId, admin ? null : id(access), today),
                admin ? issuances.countOverdue(clubId, today) : 0);
    }

    public Detail getDetail(
            Long clubId,
            Long benefitId,
            String userKey,
            boolean admin,
            int issuancePage,
            int eventPage,
            Long issuanceId) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        MembershipBenefit benefit = benefit(clubId, benefitId);
        Long scope = rights.view() ? null : id(access);

        page(issuancePage);

        List<BenefitIssuance> rows;
        boolean hasMore;

        if (issuanceId == null) {
            var feed = issuances.findVisible(benefitId, scope, page(issuancePage));

            rows = feed.getContent();
            hasMore = feed.hasNext();
        } else {
            BenefitIssuance issuance = issuance(clubId, benefitId, issuanceId);

            visible(issuance, access, rights);
            rows = List.of(issuance);
            hasMore = false;
        }

        var eventRows = events.findVisible(benefitId, scope, page(eventPage));
        LocalDate today = today();
        Set<Long> active =
                activeProfiles(
                        clubId, rows.stream().map(BenefitIssuance::getClubProfileId).toList());
        var redemptions =
                latestRedemptions(
                        rows.stream()
                                .filter(row -> "REDEEMED".equals(row.getStatusCode()))
                                .map(BenefitIssuance::getBenefitIssuanceId)
                                .toList());

        return new Detail(
                toBenefit(
                        benefit,
                        rights,
                        states(List.of(benefitId), id(access)).get(benefitId),
                        today),
                rows.stream()
                        .map(
                                row ->
                                        toIssuance(
                                                row,
                                                benefit,
                                                access,
                                                rights,
                                                active,
                                                redemptions.get(row.getBenefitIssuanceId()),
                                                today))
                        .toList(),
                eventRows.stream().map(row -> toEvent(row, access, rights.view())).toList(),
                hasMore,
                eventRows.hasNext(),
                issuancePage,
                eventPage,
                rights.view(),
                rights.manage(),
                today);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 혜택")
    public Benefit saveBenefit(Long clubId, Long benefitId, String userKey, BenefitRequest body) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        requireManage(rights);
        if (body == null) {
            throw validation("혜택 정보를 입력해주세요.");
        }

        MembershipBenefit benefit =
                benefitId == null
                        ? MembershipBenefit.builder().clubId(clubId).statusCode("ACTIVE").build()
                        : benefit(clubId, benefitId);

        if (benefitId == null) {
            if (body.expectedVersion() != null) {
                throw validation("새 혜택에는 이전 버전을 입력하지 않습니다.");
            }
        } else {
            version(body.expectedVersion(), benefit.getVersion());

            requireNotClosed(benefit);
            if (issuances.existsByMembershipBenefitId(benefitId)) {
                throw conflict("발급 이력이 있는 혜택은 조건을 수정할 수 없습니다. 새 혜택으로 등록해주세요.");
            }
        }

        String title = text(body.title(), 120, true),
                description = text(body.description(), 2000, true),
                instructions = text(body.redemptionInstructions(), 2000, true);
        LocalDate start = date(body.startsOn()), end = date(body.endsOn());

        if (end.isBefore(start) || end.isAfter(start.plusDays(365)) || end.isBefore(today())) {
            throw validation("종료일은 오늘 또는 이후이고, 시작·종료일 포함 최대 366일이어야 합니다.");
        }
        if (body.totalQuantity() == null
                || body.totalQuantity() < 1
                || body.totalQuantity() > 1_000_000
                || body.perMemberLimit() == null
                || body.perMemberLimit() < 1
                || body.perMemberLimit() > 100
                || body.perMemberLimit() > body.totalQuantity()) {
            throw validation("전체 1~1,000,000회, 회원당 1~100회이며 회원 한도는 전체 한도 이하여야 합니다.");
        }

        benefit.update(
                title,
                description,
                instructions,
                start,
                end,
                body.totalQuantity(),
                body.perMemberLimit());
        benefits.saveAndFlush(benefit);
        saveEvent(
                benefit,
                access,
                null,
                null,
                benefitId == null ? "CREATE" : "UPDATE",
                "",
                benefit.getStatusCode(),
                "혜택 정보를 저장했습니다.");
        activity();

        return toBenefit(
                benefit,
                rights,
                states(List.of(benefit.getMembershipBenefitId()), id(access))
                        .get(benefit.getMembershipBenefitId()),
                today());
    }

    /**
     * 회원 혜택의 발급·사용·정정·종료를 이력과 함께 처리한다.
     *
     * 처리 규칙: 전체·회원별 발급 한도와 유효기간을 검증하고 사용 정정은 최신 사용 이력을 가리킬 때만 허용한다.
     *
     * 주의: 사용·만료된 발급도 한도에 포함하며 종료된 혜택의 사용 정정은 다시 사용 가능한 발급으로 무조건 되돌리지 않는다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 혜택 처리")
    public Event command(
            Long clubId, Long benefitId, String userKey, EventRequest body, boolean admin) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        if (admin) {
            requireView(rights);
        }

        if (body == null) {
            throw validation("처리 내용을 입력해주세요.");
        }

        Action action = action(body.actionCode());
        String note = text(body.note(), 1000, action != Action.ISSUE && action != Action.REDEEM),
                key = key(body.operationKey());

        target(action, body);
        nonnegative(body.expectedVersion());

        MembershipBenefit benefit = benefit(clubId, benefitId);
        BenefitIssuance issuance =
                body.issuanceId() == null ? null : issuance(clubId, benefitId, body.issuanceId());

        if (issuance != null) {
            visible(issuance, access, rights);
        }

        authorize(action, issuance, access, rights);

        if (body.redemptionEventId() != null) {
            events.findByBenefitEventIdAndBenefitIssuanceIdAndMembershipBenefitIdAndClubId(
                            body.redemptionEventId(), body.issuanceId(), benefitId, clubId)
                    .orElseThrow(() -> notFound("BenefitEvent", body.redemptionEventId()));
        }

        String hash =
                hash(
                        id(access),
                        benefitId,
                        action.name(),
                        body.expectedVersion(),
                        body.issuanceId(),
                        body.redemptionEventId(),
                        note);
        BenefitOperation previous =
                operations.findByClubIdAndOperationKey(clubId, key).orElse(null);

        if (previous != null) {
            if (!hash.equals(previous.getPayloadHash())) {
                throw conflict("이 작업 번호는 다른 내용 또는 행위자가 이미 사용했습니다.");
            }

            return toEvent(
                    events.findById(previous.getBenefitEventId()).orElseThrow(), access, true);
        }

        version(body.expectedVersion(), benefit.getVersion());

        if (action != Action.REVERSE_REDEMPTION) {
            requireNotClosed(benefit);
        }

        benefit.advanceVersion();

        LocalDate today = today();
        String before = issuance == null ? benefit.getStatusCode() : issuance.getStatusCode(),
                after;

        switch (action) {
            case ISSUE -> {
                requireState(benefit.getStatusCode(), Set.of("ACTIVE"));
                requirePeriod(benefit, today);
                if (issuances.countCommitted(benefitId, null) >= benefit.getTotalQuantity()) {
                    throw conflict("전체 발급 한도를 모두 사용했습니다.");
                }
                if (issuances.countCommitted(benefitId, id(access))
                        >= benefit.getPerMemberLimit()) {
                    throw conflict("회원별 발급 한도를 모두 사용했습니다. 사용·만료된 발급도 한도에 포함됩니다.");
                }

                issuance =
                        issuances.saveAndFlush(
                                BenefitIssuance.builder()
                                        .clubId(clubId)
                                        .membershipBenefitId(benefitId)
                                        .clubProfileId(id(access))
                                        .memberName(name(access))
                                        .note(note)
                                        .statusCode("ISSUED")
                                        .build());
                before = "";
                after = "ISSUED";
            }
            case REDEEM -> {
                requireState(issuance.getStatusCode(), Set.of("ISSUED"));
                requirePeriod(benefit, today);
                if (!activeProfiles(clubId, List.of(issuance.getClubProfileId()))
                        .contains(issuance.getClubProfileId())) {
                    throw conflict("현재 활동 중인 회원의 발급만 사용 처리할 수 있습니다.");
                }

                issuance.changeStatus("REDEEMED");
                after = "REDEEMED";
            }
            case CANCEL_ISSUANCE -> {
                requireState(issuance.getStatusCode(), Set.of("ISSUED"));

                issuance.changeStatus("CANCELLED");
                after = "CANCELLED";
            }
            case REVERSE_REDEMPTION -> {
                requireState(issuance.getStatusCode(), Set.of("REDEEMED"));
                if (!body.redemptionEventId()
                        .equals(events.findLatestRedemption(issuance.getBenefitIssuanceId()))) {
                    throw conflict("현재 사용 이력과 정정 대상이 다릅니다. 최신 발급 내역을 확인해주세요.");
                }

                after =
                        today.isAfter(benefit.getEndsOn())
                                ? "EXPIRED"
                                : "CLOSED".equals(benefit.getStatusCode()) ? "CANCELLED" : "ISSUED";
                issuance.changeStatus(after);
            }
            case PAUSE_ISSUANCE -> {
                requireState(benefit.getStatusCode(), Set.of("ACTIVE"));
                requireNotExpired(benefit, today);

                benefit.changeStatus("PAUSED");
                after = "PAUSED";
            }
            case RESUME_ISSUANCE -> {
                requireState(benefit.getStatusCode(), Set.of("PAUSED"));
                requireNotExpired(benefit, today);

                benefit.changeStatus("ACTIVE");
                after = "ACTIVE";
            }
            case EXPIRE_ISSUANCES -> {
                if (!today.isAfter(benefit.getEndsOn())) {
                    throw conflict("유효기간 다음 날부터 일괄 만료 처리할 수 있습니다.");
                }
                if (issuances.countByMembershipBenefitIdAndStatusCode(benefitId, "ISSUED") == 0) {
                    throw conflict("만료 처리할 미사용 발급이 없습니다.");
                }

                List<BenefitIssuance> rows;

                while (!(rows = issuances.findIssued(benefitId, PageRequest.of(0, 30))).isEmpty()) {
                    for (BenefitIssuance row : rows) {
                        row.changeStatus("EXPIRED");

                        notifyEvent(
                                saveEvent(
                                        benefit,
                                        access,
                                        row,
                                        null,
                                        "EXPIRE_ISSUANCE",
                                        "ISSUED",
                                        "EXPIRED",
                                        note));
                    }
                }

                before = "ISSUED";
                after = "EXPIRED";
            }
            case CLOSE_BENEFIT -> {
                if (issuances.countByMembershipBenefitIdAndStatusCode(benefitId, "ISSUED") > 0) {
                    throw conflict("미사용 발급을 먼저 취소·사용·만료 처리한 뒤 혜택을 종료해주세요.");
                }

                benefit.changeStatus("CLOSED");
                after = "CLOSED";
            }
            default -> throw validation("지원하지 않는 혜택 처리입니다.");
        }

        BenefitEvent event =
                saveEvent(
                        benefit,
                        access,
                        issuance,
                        body.redemptionEventId(),
                        action.name(),
                        before,
                        after,
                        note);

        operations.saveAndFlush(
                BenefitOperation.builder()
                        .clubId(clubId)
                        .operationKey(key)
                        .payloadHash(hash)
                        .actorClubProfileId(id(access))
                        .benefitEventId(event.getBenefitEventId())
                        .build());

        notifyEvent(event);

        activity();

        return toEvent(event, access, true);
    }

    private void authorize(
            Action action, BenefitIssuance issuance, ClubAccess access, Access rights) {
        if (action == Action.ISSUE) {
            return;
        }

        if (action == Action.CANCEL_ISSUANCE) {
            if (!id(access).equals(issuance.getClubProfileId()) && !rights.manage()) {
                throw forbidden("본인의 미사용 발급만 취소할 수 있습니다.");
            }
        } else {
            requireManage(rights);
        }
    }

    private BenefitEvent saveEvent(
            MembershipBenefit benefit,
            ClubAccess actor,
            BenefitIssuance issuance,
            Long sourceEventId,
            String action,
            String before,
            String after,
            String note) {
        BenefitEvent event =
                events.saveAndFlush(
                        BenefitEvent.builder()
                                .clubId(benefit.getClubId())
                                .membershipBenefitId(benefit.getMembershipBenefitId())
                                .benefitIssuanceId(
                                        issuance == null ? null : issuance.getBenefitIssuanceId())
                                .sourceEventId(sourceEventId)
                                .actionCode(action)
                                .fromStatusCode(before)
                                .toStatusCode(after)
                                .note(note)
                                .actorClubProfileId(id(actor))
                                .actorName(name(actor))
                                .beneficiaryClubProfileId(
                                        issuance == null ? null : issuance.getClubProfileId())
                                .memberName(issuance == null ? "" : issuance.getMemberName())
                                .version(benefit.getVersion())
                                .build());

        entityManager.detach(event);

        return events.findById(event.getBenefitEventId()).orElseThrow();
    }

    private record BenefitState(
            long committed,
            long issued,
            long redeemed,
            long expired,
            long ownCommitted,
            boolean history,
            boolean mine) {}

    private Map<Long, BenefitState> states(List<Long> benefitIds, Long profileId) {
        if (benefitIds.isEmpty()) {
            return Map.of();
        }

        var counts =
                issuances.countForBenefits(benefitIds, profileId).stream()
                        .collect(
                                Collectors.toMap(
                                        BenefitIssuanceRepository.BenefitCounts::getBenefitId,
                                        row -> row));

        return benefitIds.stream()
                .collect(
                        Collectors.toMap(
                                value -> value,
                                value -> {
                                    var row = counts.get(value);

                                    return row == null
                                            ? new BenefitState(0, 0, 0, 0, 0, false, false)
                                            : new BenefitState(
                                                    row.getCommittedCount(),
                                                    row.getIssuedCount(),
                                                    row.getRedeemedCount(),
                                                    row.getExpiredCount(),
                                                    row.getOwnCommittedCount(),
                                                    row.getHistoryCount() > 0,
                                                    row.getOwnHistoryCount() > 0);
                                }));
    }

    private Set<Long> activeProfiles(Long clubId, List<Long> ids) {
        return ids.isEmpty()
                ? Set.of()
                : Set.copyOf(
                        issuances.findActiveProfiles(clubId, ids.stream().distinct().toList()));
    }

    private Map<Long, Long> latestRedemptions(List<Long> ids) {
        return ids.isEmpty()
                ? Map.of()
                : events.findLatestRedemptions(ids).stream()
                        .collect(
                                Collectors.toMap(
                                        BenefitEventRepository.Redemption::getIssuanceId,
                                        BenefitEventRepository.Redemption::getEventId));
    }

    private Benefit toBenefit(
            MembershipBenefit row, Access rights, BenefitState state, LocalDate today) {
        boolean active = "ACTIVE".equals(row.getStatusCode()),
                open = !"CLOSED".equals(row.getStatusCode()),
                period = period(row, today);
        List<String> actions = new ArrayList<>();
        long
                remaining =
                        active && period
                                ? Math.max(0, row.getTotalQuantity() - state.committed())
                                : 0,
                myRemaining =
                        active && period
                                ? Math.min(
                                        remaining,
                                        Math.max(0, row.getPerMemberLimit() - state.ownCommitted()))
                                : 0;

        if (open) {
            if (active && period && remaining > 0 && myRemaining > 0) {
                actions.add("ISSUE");
            }

            if (rights.manage()) {
                if (!state.history() && !today.isAfter(row.getEndsOn())) {
                    actions.add("UPDATE");
                }

                if (!today.isAfter(row.getEndsOn())) {
                    actions.add(active ? "PAUSE_ISSUANCE" : "RESUME_ISSUANCE");
                }

                if (today.isAfter(row.getEndsOn()) && state.issued() > 0) {
                    actions.add("EXPIRE_ISSUANCES");
                }

                if (state.issued() == 0) {
                    actions.add("CLOSE_BENEFIT");
                }
            }
        }

        return new Benefit(
                row.getMembershipBenefitId(),
                row.getTitle(),
                row.getDescription(),
                row.getRedemptionInstructions(),
                row.getStartsOn(),
                row.getEndsOn(),
                row.getTotalQuantity(),
                row.getPerMemberLimit(),
                row.getStatusCode(),
                row.getVersion(),
                state.committed(),
                state.issued(),
                state.redeemed(),
                state.expired(),
                remaining,
                state.ownCommitted(),
                myRemaining,
                state.mine(),
                actions);
    }

    private Issuance toIssuance(
            BenefitIssuance row,
            MembershipBenefit benefit,
            ClubAccess access,
            Access rights,
            Set<Long> active,
            Long redemptionId,
            LocalDate today) {
        boolean mine = id(access).equals(row.getClubProfileId()),
                memberActive = active.contains(row.getClubProfileId());
        List<String> actions = new ArrayList<>();

        if ("ISSUED".equals(row.getStatusCode()) && !"CLOSED".equals(benefit.getStatusCode())) {
            if (rights.manage() && memberActive && period(benefit, today)) {
                actions.add("REDEEM");
            }

            if (mine || rights.manage()) {
                actions.add("CANCEL_ISSUANCE");
            }
        }

        if ("REDEEMED".equals(row.getStatusCode()) && rights.manage() && redemptionId != null) {
            actions.add("REVERSE_REDEMPTION");
        }

        return new Issuance(
                row.getBenefitIssuanceId(),
                row.getClubProfileId(),
                row.getMemberName(),
                mine,
                memberActive,
                row.getNote(),
                row.getStatusCode(),
                "REDEEMED".equals(row.getStatusCode()) ? redemptionId : null,
                time(row.getCreatedAt()),
                time(row.getUpdatedAt()),
                actions);
    }

    private Event toEvent(BenefitEvent row, ClubAccess access, boolean all) {
        boolean reveal = all || id(access).equals(row.getBeneficiaryClubProfileId());

        return new Event(
                row.getBenefitEventId(),
                row.getMembershipBenefitId(),
                row.getBenefitIssuanceId(),
                row.getSourceEventId(),
                row.getActionCode(),
                row.getFromStatusCode(),
                row.getToStatusCode(),
                reveal ? row.getNote() : "",
                reveal ? row.getActorName() : "",
                reveal ? row.getActorMode() : null,
                reveal ? row.getMemberName() : "",
                row.getVersion(),
                time(row.getCreatedAt()));
    }

    private void notifyEvent(BenefitEvent event) {
        if (event.getBeneficiaryClubProfileId() == null) {
            return;
        }

        notifications.notifyClubProfile(
                event.getBeneficiaryClubProfileId(),
                new NotificationCommand(
                        event.getClubId(),
                        "BENEFIT_STATUS",
                        "회원 혜택 처리 알림",
                        "회원 혜택의 발급 또는 사용 상태가 변경되었습니다. 내 처리 이력을 확인해주세요.",
                        "MEMBERSHIP_BENEFIT",
                        event.getMembershipBenefitId(),
                        "/clubs/"
                                + event.getClubId()
                                + "/more/benefits?status=ALL&benefitId="
                                + event.getMembershipBenefitId()
                                + "&issuanceId="
                                + event.getBenefitIssuanceId(),
                        "benefit-event:" + event.getBenefitEventId()));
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
        boolean manage = permissions.hasPermission(access, ClubCapability.BENEFIT_MANAGE);

        return new Access(
                manage || permissions.hasPermission(access, ClubCapability.BENEFIT_VIEW), manage);
    }

    private ClubAccess writeAccess(Long clubId, String userKey) {
        clubs.findForUpdate(clubId)
                .filter(Club::isActive)
                .orElseThrow(() -> notFound("Club", clubId));

        return access(clubId, userKey);
    }

    private ClubAccess access(Long clubId, String userKey) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "MEMBERSHIP_BENEFIT", "회원 혜택");

        return access;
    }

    private MembershipBenefit benefit(Long clubId, Long benefitId) {
        if (benefitId == null || benefitId < 1) {
            throw validation("유효한 혜택을 선택해주세요.");
        }

        return benefits.findByMembershipBenefitIdAndClubId(benefitId, clubId)
                .orElseThrow(() -> notFound("MembershipBenefit", benefitId));
    }

    private BenefitIssuance issuance(Long clubId, Long benefitId, Long issuanceId) {
        if (issuanceId == null || issuanceId < 1) {
            throw validation("유효한 발급을 선택해주세요.");
        }

        return issuances
                .findByBenefitIssuanceIdAndMembershipBenefitIdAndClubId(
                        issuanceId, benefitId, clubId)
                .orElseThrow(() -> notFound("BenefitIssuance", issuanceId));
    }

    private static void visible(BenefitIssuance row, ClubAccess access, Access rights) {
        if (!rights.view() && !id(access).equals(row.getClubProfileId())) {
            throw notFound("BenefitIssuance", row.getBenefitIssuanceId());
        }
    }

    private static void requireView(Access rights) {
        if (!rights.view()) {
            throw forbidden("회원 혜택 운영 이력을 조회할 권한이 없습니다.");
        }
    }

    private static void requireManage(Access rights) {
        if (!rights.manage()) {
            throw forbidden("회원 혜택 운영 담당자만 처리할 수 있습니다.");
        }
    }

    private static void requireNotClosed(MembershipBenefit benefit) {
        if ("CLOSED".equals(benefit.getStatusCode())) {
            throw conflict("이미 종료된 혜택입니다. 기존 사용의 정정만 가능합니다.");
        }
    }

    private static boolean period(MembershipBenefit benefit, LocalDate today) {
        return !today.isBefore(benefit.getStartsOn()) && !today.isAfter(benefit.getEndsOn());
    }

    private static void requirePeriod(MembershipBenefit benefit, LocalDate today) {
        if (!period(benefit, today)) {
            throw conflict("혜택 유효기간 안에서만 발급·사용할 수 있습니다.");
        }
    }

    private static void requireNotExpired(MembershipBenefit benefit, LocalDate today) {
        if (today.isAfter(benefit.getEndsOn())) {
            throw conflict("유효기간이 지난 혜택은 발급 상태를 변경할 수 없습니다.");
        }
    }

    private static void requireState(String state, Set<String> allowed) {
        if (!allowed.contains(state)) {
            throw conflict("현재 상태에서는 처리할 수 없습니다. 최신 이력을 확인해주세요.");
        }
    }

    private static Action action(String value) {
        try {
            return Action.valueOf(text(value, 30, true).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw validation("지원하지 않는 혜택 처리입니다.");
        }
    }

    private static void target(Action action, EventRequest body) {
        Long issuance = body.issuanceId(), source = body.redemptionEventId();

        if ((issuance != null && issuance < 1) || (source != null && source < 1)) {
            throw validation("유효한 처리 대상을 선택해주세요.");
        }

        boolean valid =
                switch (action) {
                    case REVERSE_REDEMPTION -> issuance != null && source != null;
                    case REDEEM, CANCEL_ISSUANCE -> issuance != null && source == null;
                    default -> issuance == null && source == null;
                };

        if (!valid) {
            throw validation("이 작업에 필요한 대상만 정확히 선택해주세요.");
        }
    }

    private static LocalDate date(String value) {
        try {
            LocalDate date = LocalDate.parse(value == null ? "" : value, INPUT_DATE);

            if (date.getYear() < 2000 || date.getYear() > 2100) {
                throw validation("날짜는 2000~2100년 범위여야 합니다.");
            }

            return date;
        } catch (DateTimeParseException exception) {
            throw validation("날짜를 연-월-일 형식으로 정확히 입력해주세요.");
        }
    }

    private static void nonnegative(Integer value) {
        if (value == null || value < 0) {
            throw validation("이전 버전은 0 이상의 정수로 입력해주세요.");
        }
    }

    private static void version(Integer expected, int current) {
        nonnegative(expected);

        if (expected != current || current == Integer.MAX_VALUE) {
            throw conflict("다른 작업으로 혜택이 변경되었습니다. 최신 정보를 불러온 뒤 확인해주세요.");
        }
    }

    private static Long id(ClubAccess access) {
        return access.clubProfile().getClubProfileId();
    }

    private static String name(ClubAccess access) {
        return access.clubProfile().getDisplayName();
    }

    private static LocalDate today() {
        return LocalDate.now(SEOUL);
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
        ClubActivityContextHolder.setDetails("회원 혜택의 발급·사용 기록을 처리했습니다.", "회원 혜택 처리를 완료하지 못했습니다.");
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
