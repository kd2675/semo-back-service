package semo.back.service.feature.sponsorship.biz;

import java.net.URI;
import java.net.URISyntaxException;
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
import java.util.stream.Stream;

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
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.position.biz.ClubCapability;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;
import semo.back.service.feature.sponsorship.vo.SponsorshipContracts.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubSponsorshipService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter INPUT_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final Set<String> UNRESOLVED = Set.of("OPEN", "RETURNED", "SUBMITTED");

    private final ClubRepository clubs;
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final SponsorshipAgreementRepository agreements;
    private final SponsorshipObligationRepository obligations;
    private final SponsorshipEventRepository events;
    private final SponsorshipOperationRepository operations;
    private final ClubProfileRepository profiles;
    private final ClubMemberRepository members;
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
            Long agreementId) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        PageRequest paging = page(page);
        String search = text(query, 100, false).toLowerCase(Locale.ROOT),
                filter = text(status, 20, true).toUpperCase(Locale.ROOT);

        if (!Set.of("ALL", "DRAFT", "ACTIVE", "CLOSED", "CANCELLED", "TERMINATED")
                .contains(filter)) {
            throw validation("협약 상태 필터를 확인해주세요.");
        }

        List<SponsorshipAgreement> rows;
        boolean hasMore;

        if (agreementId != null) {
            SponsorshipAgreement row = agreement(clubId, agreementId);

            visible(row, rights);
            rows = List.of(row);
            hasMore = false;
        } else {
            var feed =
                    agreements.findFeed(
                            clubId, id(access), rights.view(), filter, search, myOnly, paging);

            rows = feed.getContent();
            hasMore = feed.hasNext();
        }

        var states =
                states(
                        rows.stream().map(SponsorshipAgreement::getSponsorshipAgreementId).toList(),
                        id(access));
        LocalDate today = today();
        long review = admin ? obligations.countReviewPending(clubId) : 0,
                closing = admin ? agreements.countReadyToClose(clubId, today) : 0;
        long pending =
                admin
                        ? review + closing + obligations.countUnsubmittedOverdue(clubId, today)
                        : obligations.countAssignedPending(clubId, id(access), today);
        long overdue =
                admin
                        ? obligations.countOverdue(clubId, today)
                        : obligations.countAssignedOverdue(clubId, id(access), today);

        return new Home(
                clubId,
                access.club().getName(),
                rights.view(),
                rights.manage(),
                today,
                rows.stream()
                        .map(
                                row ->
                                        toAgreement(
                                                row,
                                                rights,
                                                states.get(row.getSponsorshipAgreementId()),
                                                today))
                        .toList(),
                hasMore,
                pending,
                overdue,
                review,
                closing);
    }

    public Detail getDetail(
            Long clubId,
            Long agreementId,
            String userKey,
            boolean admin,
            int obligationPage,
            int eventPage,
            Long obligationId) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        SponsorshipAgreement agreement = agreement(clubId, agreementId);

        visible(agreement, rights);
        page(obligationPage);

        Long scope = rights.view() ? null : id(access);
        List<SponsorshipObligation> rows;
        boolean hasMore;

        if (obligationId == null) {
            var feed = obligations.findVisible(agreementId, scope, page(obligationPage));

            rows = feed.getContent();
            hasMore = feed.hasNext();
        } else {
            SponsorshipObligation row = obligation(clubId, agreementId, obligationId);

            visible(row, access, rights);
            rows = List.of(row);
            hasMore = false;
        }

        var eventRows = events.findVisible(agreementId, scope, page(eventPage));
        LocalDate today = today();
        Set<Long> active =
                activeProfiles(
                        clubId,
                        rows.stream().map(SponsorshipObligation::getAssigneeProfileId).toList());
        var ids = rows.stream().map(SponsorshipObligation::getSponsorshipObligationId).toList();
        var submissions = submissions(ids);
        var resolutions = resolutions(ids);

        return new Detail(
                toAgreement(
                        agreement,
                        rights,
                        states(List.of(agreementId), id(access)).get(agreementId),
                        today),
                rows.stream()
                        .map(
                                row ->
                                        toObligation(
                                                row,
                                                agreement,
                                                access,
                                                rights,
                                                active,
                                                submissions.get(row.getSponsorshipObligationId()),
                                                resolutions.get(row.getSponsorshipObligationId()),
                                                today))
                        .toList(),
                eventRows.stream()
                        .map(
                                row ->
                                        toEvent(
                                                row,
                                                rights.view()
                                                        || row.getSponsorshipObligationId()
                                                                != null))
                        .toList(),
                hasMore,
                eventRows.hasNext(),
                obligationPage,
                eventPage,
                rights.view(),
                rights.manage(),
                today);
    }

    public AssigneePage getAssignees(Long clubId, String userKey, int page, String query) {
        ClubAccess access = access(clubId, userKey);
        requireManage(rights(access));

        var feed =
                obligations.findAssignees(
                        clubId, text(query, 100, false).toLowerCase(Locale.ROOT), page(page));

        return new AssigneePage(
                feed.stream()
                        .map(row -> new Assignee(row.getClubProfileId(), row.getDisplayName()))
                        .toList(),
                feed.hasNext(),
                page);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "후원·협력 협약")
    public Agreement saveAgreement(
            Long clubId, Long agreementId, String userKey, AgreementRequest body) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        requireManage(rights);
        if (body == null) {
            throw validation("협약 정보를 입력해주세요.");
        }

        SponsorshipAgreement agreement =
                agreementId == null
                        ? SponsorshipAgreement.builder()
                                .clubId(clubId)
                                .statusCode("DRAFT")
                                .previousAgreementId(body.previousAgreementId())
                                .build()
                        : agreement(clubId, agreementId);

        if (agreementId == null) {
            if (body.expectedVersion() != null) {
                throw validation("새 협약에는 이전 버전을 입력하지 않습니다.");
            }
        } else {
            version(body.expectedVersion(), agreement.getVersion());

            requireState(agreement.getStatusCode(), Set.of("DRAFT"));
            if (!Objects.equals(body.previousAgreementId(), agreement.getPreviousAgreementId())) {
                throw validation("갱신 원본 협약 연결은 변경할 수 없습니다.");
            }
        }

        String partner = text(body.partnerName(), 100, true),
                title = text(body.title(), 120, true),
                summary = text(body.publicSummary(), 2000, true),
                terms = text(body.terms(), 2000, true);
        LocalDate start = date(body.startsOn()), end = date(body.endsOn());
        Scope scope = enumValue(Scope.class, body.scopeCode());

        if (start.isBefore(today()) || end.isBefore(start) || end.isAfter(start.plusDays(365))) {
            throw validation("협약은 오늘 또는 이후에 시작하고, 시작·종료일 포함 최대 366일이어야 합니다.");
        }
        if (body.exclusive() == null) {
            throw validation("분야 독점 여부를 선택해주세요.");
        }

        if (body.previousAgreementId() != null) {
            SponsorshipAgreement previous = agreement(clubId, body.previousAgreementId());

            requireState(previous.getStatusCode(), Set.of("ACTIVE", "CLOSED", "TERMINATED"));

            LocalDate earliest =
                    "TERMINATED".equals(previous.getStatusCode())
                            ? previous.getTerminatedOn()
                            : previous.getEndsOn().plusDays(1);

            if (earliest == null || start.isBefore(earliest)) {
                throw conflict("갱신 협약은 원본 협약의 종료 다음 날 또는 조기 종료일 이후부터 시작해야 합니다.");
            }
        }

        agreement.update(
                partner, title, summary, terms, start, end, scope.name(), body.exclusive());
        agreements.saveAndFlush(agreement);
        saveEvent(
                agreement,
                access,
                null,
                null,
                agreementId == null ? "CREATE" : "UPDATE",
                "",
                "DRAFT",
                "협약 정보를 저장했습니다.",
                null,
                null);
        activity();

        return toAgreement(
                agreement,
                rights,
                states(List.of(agreement.getSponsorshipAgreementId()), id(access))
                        .get(agreement.getSponsorshipAgreementId()),
                today());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "후원·협력 제공 항목")
    public Obligation saveObligation(
            Long clubId,
            Long agreementId,
            Long obligationId,
            String userKey,
            ObligationRequest body) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        requireManage(rights);

        SponsorshipAgreement agreement = agreement(clubId, agreementId);

        if (body == null) {
            throw validation("제공 항목을 입력해주세요.");
        }

        SponsorshipObligation row =
                obligationId == null
                        ? SponsorshipObligation.builder()
                                .clubId(clubId)
                                .sponsorshipAgreementId(agreementId)
                                .statusCode("OPEN")
                                .build()
                        : obligation(clubId, agreementId, obligationId);

        version(body.expectedVersion(), agreement.getVersion());

        requireState(agreement.getStatusCode(), Set.of("DRAFT"));
        requireState(row.getStatusCode(), Set.of("OPEN"));
        if (obligationId == null && obligations.countNotCancelled(agreementId) >= 100) {
            throw conflict("협약에는 취소되지 않은 제공 항목을 최대 100개 등록할 수 있습니다.");
        }

        Party party = enumValue(Party.class, body.partyCode());
        String title = text(body.title(), 120, true),
                description = text(body.description(), 2000, true);
        LocalDate due = date(body.dueOn());

        if (!within(agreement, due)) {
            throw validation("제공 기한은 협약 기간 안이어야 합니다.");
        }

        ClubProfile assignee = activeAssignee(clubId, body.assigneeProfileId());

        row.update(
                party.name(),
                title,
                description,
                due,
                assignee.getClubProfileId(),
                assignee.getDisplayName());
        obligations.saveAndFlush(row);
        agreement.advanceVersion();

        SponsorshipEvent event =
                saveEvent(
                        agreement,
                        access,
                        row,
                        null,
                        obligationId == null ? "ADD_OBLIGATION" : "UPDATE_OBLIGATION",
                        "",
                        "OPEN",
                        "제공 항목 정보를 저장했습니다.",
                        null,
                        null);

        activity();

        return toObligation(
                row,
                agreement,
                access,
                rights,
                Set.of(assignee.getClubProfileId()),
                null,
                null,
                today());
    }

    /**
     * 후원 협약의 활성화와 제공 항목의 증빙·이행·담당 변경을 처리한다.
     *
     * 처리 규칙: 재시도 키·버전을 검증하고 독점 기간 충돌과 최신 증빙을 확인하며 상태 변화와 증빙 원본 참조를 이력에 남긴다.
     *
     * 주의: 증빙 제출은 현재 담당자에게만 허용하고 미이행 항목이 남아 있으면 정상 종료를 막는다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "후원·협력 처리")
    public Event command(
            Long clubId, Long agreementId, String userKey, EventRequest body, boolean admin) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        if (admin) {
            requireView(rights);
        }

        if (body == null) {
            throw validation("처리 내용을 입력해주세요.");
        }

        Action action = enumValue(Action.class, body.actionCode());

        target(action, body);
        nonnegative(body.expectedVersion());

        String key = key(body.operationKey()),
                note =
                        text(
                                body.note(),
                                1000,
                                !Set.of(Action.ACTIVATE, Action.SUBMIT_PROOF, Action.VERIFY_PROOF)
                                        .contains(action));
        String evidence = text(body.evidenceText(), 2000, action == Action.SUBMIT_PROOF),
                url = text(body.evidenceUrl(), 2000, false);

        if (action != Action.SUBMIT_PROOF && (!evidence.isEmpty() || !url.isEmpty())) {
            throw validation("증빙 내용은 제출 작업에만 입력해주세요.");
        }

        if (!url.isEmpty()) {
            https(url);
        }

        SponsorshipAgreement agreement = agreement(clubId, agreementId);

        visible(agreement, rights);

        SponsorshipObligation obligation =
                body.obligationId() == null
                        ? null
                        : obligation(clubId, agreementId, body.obligationId());

        if (obligation != null) {
            visible(obligation, access, rights);
        }

        if (action == Action.SUBMIT_PROOF) {
            if (!id(access).equals(obligation.getAssigneeProfileId())) {
                throw forbidden("현재 제공 항목 담당자만 증빙을 제출할 수 있습니다.");
            }
        } else {
            requireManage(rights);
        }

        if (body.sourceEventId() != null) {
            events.findBySponsorshipEventIdAndSponsorshipObligationIdAndSponsorshipAgreementIdAndClubId(
                            body.sourceEventId(), body.obligationId(), agreementId, clubId)
                    .orElseThrow(() -> notFound("SponsorshipEvent", body.sourceEventId()));
        }

        String hash =
                hash(
                        id(access),
                        agreementId,
                        action.name(),
                        body.expectedVersion(),
                        body.obligationId(),
                        body.assigneeProfileId(),
                        body.sourceEventId(),
                        evidence,
                        url,
                        note);
        SponsorshipOperation previous =
                operations.findByClubIdAndOperationKey(clubId, key).orElse(null);

        if (previous != null) {
            if (!hash.equals(previous.getPayloadHash())) {
                throw conflict("이 작업 번호는 다른 내용 또는 행위자가 이미 사용했습니다.");
            }

            return toEvent(events.findById(previous.getSponsorshipEventId()).orElseThrow(), true);
        }

        version(body.expectedVersion(), agreement.getVersion());

        requireState(
                agreement.getStatusCode(),
                Set.of(Action.ACTIVATE, Action.CANCEL_AGREEMENT, Action.REMOVE_OBLIGATION)
                                .contains(action)
                        ? Set.of("DRAFT")
                        : Set.of("ACTIVE"));

        agreement.advanceVersion();

        LocalDate today = today();
        String before = obligation == null ? agreement.getStatusCode() : obligation.getStatusCode(),
                after;

        switch (action) {
            case ACTIVATE -> {
                AgreementState state = states(List.of(agreementId), id(access)).get(agreementId);

                if (today.isAfter(agreement.getStartsOn())) {
                    throw conflict("협약 시작일이 지났습니다. 초안 기간을 수정한 뒤 활성화해주세요.");
                }
                if (!canActivate(state)) {
                    throw conflict("양쪽 제공 항목, 최대 100개 한도, 기한, 활동 중인 담당자와 미처리 상태를 확인해주세요.");
                }
                if (agreements.countConflicts(
                                clubId,
                                agreementId,
                                agreement.getScopeCode(),
                                agreement.getStartsOn(),
                                agreement.getEndsOn(),
                                agreement.isExclusive())
                        > 0) {
                    throw conflict("같은 분야의 독점 조건과 협약 기간이 겹칩니다.");
                }

                agreement.changeStatus("ACTIVE");
                after = "ACTIVE";
            }
            case CANCEL_AGREEMENT, TERMINATE_AGREEMENT -> {
                boolean terminate = action == Action.TERMINATE_AGREEMENT;
                List<SponsorshipObligation> rows;

                while (!(rows = obligations.findUnresolved(agreementId, PageRequest.of(0, 30)))
                        .isEmpty()) {
                    for (SponsorshipObligation row : rows) {
                        String previousStatus = row.getStatusCode();

                        row.changeStatus(terminate ? "UNFULFILLED" : "CANCELLED");

                        notifyEvent(
                                saveEvent(
                                        agreement,
                                        access,
                                        row,
                                        null,
                                        terminate ? "MARK_UNFULFILLED" : "CANCEL_OBLIGATION",
                                        previousStatus,
                                        row.getStatusCode(),
                                        note,
                                        null,
                                        null));
                    }
                }

                after = terminate ? "TERMINATED" : "CANCELLED";

                if (terminate) {
                    agreement.terminate(today);
                } else {
                    agreement.changeStatus(after);
                }
            }
            case CLOSE_AGREEMENT -> {
                if (!today.isAfter(agreement.getEndsOn())) {
                    throw conflict("협약 종료일 다음 날부터 정상 종료할 수 있습니다. 조기 종료는 별도로 기록해주세요.");
                }
                if (states(List.of(agreementId), id(access)).get(agreementId).unresolved() > 0) {
                    throw conflict("제공 항목의 이행 여부를 모두 종결한 뒤 협약을 닫아주세요.");
                }

                agreement.changeStatus("CLOSED");
                after = "CLOSED";
            }
            case REMOVE_OBLIGATION -> {
                requireState(obligation.getStatusCode(), Set.of("OPEN"));

                obligation.changeStatus("CANCELLED");
                after = "CANCELLED";
            }
            case SUBMIT_PROOF -> {
                requireState(obligation.getStatusCode(), Set.of("OPEN", "RETURNED"));
                if (today.isBefore(agreement.getStartsOn())) {
                    throw conflict("협약 시작일부터 증빙을 제출할 수 있습니다.");
                }

                obligation.changeStatus("SUBMITTED");
                after = "SUBMITTED";
            }
            case VERIFY_PROOF, RETURN_PROOF -> {
                requireState(obligation.getStatusCode(), Set.of("SUBMITTED"));
                if (!body.sourceEventId()
                        .equals(
                                events.findLatestSubmission(
                                        obligation.getSponsorshipObligationId()))) {
                    throw conflict("최신 제출 증빙과 처리 대상이 다릅니다. 최신 제공 항목을 확인해주세요.");
                }

                after = action == Action.VERIFY_PROOF ? "VERIFIED" : "RETURNED";
                obligation.changeStatus(after);
            }
            case MARK_UNFULFILLED -> {
                requireState(obligation.getStatusCode(), UNRESOLVED);

                obligation.changeStatus("UNFULFILLED");
                after = "UNFULFILLED";
            }
            case REOPEN_OBLIGATION -> {
                requireState(obligation.getStatusCode(), Set.of("VERIFIED", "UNFULFILLED"));
                if (!body.sourceEventId()
                        .equals(
                                events.findLatestResolution(
                                        obligation.getSponsorshipObligationId()))) {
                    throw conflict("최신 이행 종결 이력과 재개 대상이 다릅니다. 최신 내역을 확인해주세요.");
                }

                obligation.changeStatus("OPEN");
                after = "OPEN";
            }
            case REASSIGN -> {
                requireState(obligation.getStatusCode(), UNRESOLVED);

                ClubProfile assignee = activeAssignee(clubId, body.assigneeProfileId());

                if (assignee.getClubProfileId().equals(obligation.getAssigneeProfileId())) {
                    throw conflict("현재 담당자와 다른 활동 회원을 선택해주세요.");
                }

                obligation.reassign(assignee.getClubProfileId(), assignee.getDisplayName());
                after = "OPEN";
            }
            default -> throw validation("지원하지 않는 후원·협력 처리입니다.");
        }

        SponsorshipEvent event =
                saveEvent(
                        agreement,
                        access,
                        obligation,
                        body.sourceEventId(),
                        action.name(),
                        before,
                        after,
                        note,
                        empty(evidence),
                        empty(url));

        operations.saveAndFlush(
                SponsorshipOperation.builder()
                        .clubId(clubId)
                        .operationKey(key)
                        .payloadHash(hash)
                        .actorClubProfileId(id(access))
                        .sponsorshipEventId(event.getSponsorshipEventId())
                        .build());

        if (action == Action.ACTIVATE) {
            notifyActivation(event);
        } else {
            notifyEvent(event);
        }

        activity();

        return toEvent(event, true);
    }

    private SponsorshipEvent saveEvent(
            SponsorshipAgreement agreement,
            ClubAccess actor,
            SponsorshipObligation obligation,
            Long sourceEventId,
            String action,
            String before,
            String after,
            String note,
            String evidence,
            String url) {
        SponsorshipEvent event =
                events.saveAndFlush(
                        SponsorshipEvent.builder()
                                .clubId(agreement.getClubId())
                                .sponsorshipAgreementId(agreement.getSponsorshipAgreementId())
                                .sponsorshipObligationId(
                                        obligation == null
                                                ? null
                                                : obligation.getSponsorshipObligationId())
                                .sourceEventId(sourceEventId)
                                .actionCode(action)
                                .fromStatusCode(before)
                                .toStatusCode(after)
                                .note(note)
                                .evidenceText(evidence)
                                .evidenceUrl(url)
                                .actorClubProfileId(id(actor))
                                .actorName(name(actor))
                                .assigneeProfileId(
                                        obligation == null
                                                ? null
                                                : obligation.getAssigneeProfileId())
                                .assigneeName(
                                        obligation == null ? "" : obligation.getAssigneeName())
                                .version(agreement.getVersion())
                                .build());

        entityManager.detach(event);

        return events.findById(event.getSponsorshipEventId()).orElseThrow();
    }

    private record AgreementState(
            long total,
            long verified,
            long unfulfilled,
            long invalid,
            long club,
            long partner,
            long open,
            long unresolved,
            boolean mine) {}

    private Map<Long, AgreementState> states(List<Long> ids, Long profileId) {
        if (ids.isEmpty()) {
            return Map.of();
        }

        var counts =
                obligations.countForAgreements(ids, profileId).stream()
                        .collect(
                                Collectors.toMap(
                                        SponsorshipObligationRepository.AgreementCounts
                                                ::getAgreementId,
                                        row -> row));

        return ids.stream()
                .collect(
                        Collectors.toMap(
                                value -> value,
                                value -> {
                                    var row = counts.get(value);

                                    return row == null
                                            ? new AgreementState(0, 0, 0, 0, 0, 0, 0, 0, false)
                                            : new AgreementState(
                                                    row.getTotalCount(),
                                                    row.getVerifiedCount(),
                                                    row.getUnfulfilledCount(),
                                                    row.getInvalidCount(),
                                                    row.getClubCount(),
                                                    row.getPartnerCount(),
                                                    row.getOpenCount(),
                                                    row.getUnresolvedCount(),
                                                    row.getOwnCount() > 0);
                                }));
    }

    private Map<Long, SponsorshipEvent> submissions(List<Long> ids) {
        return ids.isEmpty()
                ? Map.of()
                : events.findLatestSubmissions(ids).stream()
                        .collect(
                                Collectors.toMap(
                                        SponsorshipEvent::getSponsorshipObligationId, row -> row));
    }

    private Map<Long, Long> resolutions(List<Long> ids) {
        return ids.isEmpty()
                ? Map.of()
                : events.findLatestResolutions(ids).stream()
                        .collect(
                                Collectors.toMap(
                                        SponsorshipEventRepository.Resolution::getObligationId,
                                        SponsorshipEventRepository.Resolution::getEventId));
    }

    private Set<Long> activeProfiles(Long clubId, List<Long> ids) {
        return ids.isEmpty()
                ? Set.of()
                : Set.copyOf(
                        obligations.findActiveProfiles(clubId, ids.stream().distinct().toList()));
    }

    private Agreement toAgreement(
            SponsorshipAgreement row, Access rights, AgreementState state, LocalDate today) {
        List<String> actions = new ArrayList<>();

        if (rights.manage()) {
            if ("DRAFT".equals(row.getStatusCode())) {
                actions.add("UPDATE");

                if (state.total() < 100) {
                    actions.add("ADD_OBLIGATION");
                }

                if (!today.isAfter(row.getStartsOn()) && canActivate(state)) {
                    actions.add("ACTIVATE");
                }

                actions.add("CANCEL_AGREEMENT");
            }

            if ("ACTIVE".equals(row.getStatusCode())) {
                actions.add("TERMINATE_AGREEMENT");

                if (today.isAfter(row.getEndsOn()) && state.unresolved() == 0) {
                    actions.add("CLOSE_AGREEMENT");
                }
            }

            if (Set.of("ACTIVE", "CLOSED", "TERMINATED").contains(row.getStatusCode())) {
                actions.add("RENEW");
            }
        }

        return new Agreement(
                row.getSponsorshipAgreementId(),
                row.getPartnerName(),
                row.getTitle(),
                row.getPublicSummary(),
                rights.view() ? row.getTerms() : null,
                row.getStartsOn(),
                row.getEndsOn(),
                row.getScopeCode(),
                row.isExclusive(),
                row.getStatusCode(),
                row.getVersion(),
                row.getPreviousAgreementId(),
                row.getTerminatedOn(),
                state.total(),
                state.verified(),
                state.unfulfilled(),
                state.invalid(),
                state.mine(),
                actions);
    }

    private Obligation toObligation(
            SponsorshipObligation row,
            SponsorshipAgreement agreement,
            ClubAccess access,
            Access rights,
            Set<Long> active,
            SponsorshipEvent submission,
            Long resolutionId,
            LocalDate today) {
        boolean mine = id(access).equals(row.getAssigneeProfileId());
        List<String> actions = new ArrayList<>();

        if ("DRAFT".equals(agreement.getStatusCode())
                && "OPEN".equals(row.getStatusCode())
                && rights.manage()) {
            actions.add("UPDATE");
            actions.add("REMOVE_OBLIGATION");
        }

        if ("ACTIVE".equals(agreement.getStatusCode())) {
            if (mine
                    && !today.isBefore(agreement.getStartsOn())
                    && Set.of("OPEN", "RETURNED").contains(row.getStatusCode())) {
                actions.add("SUBMIT_PROOF");
            }

            if (rights.manage()) {
                if ("SUBMITTED".equals(row.getStatusCode()) && submission != null) {
                    actions.add("VERIFY_PROOF");
                    actions.add("RETURN_PROOF");
                }

                if (UNRESOLVED.contains(row.getStatusCode())) {
                    actions.add("MARK_UNFULFILLED");
                    actions.add("REASSIGN");
                }

                if (Set.of("VERIFIED", "UNFULFILLED").contains(row.getStatusCode())
                        && resolutionId != null) {
                    actions.add("REOPEN_OBLIGATION");
                }
            }
        }

        Proof proof =
                submission == null
                        ? null
                        : new Proof(
                                submission.getSponsorshipEventId(),
                                submission.getEvidenceText(),
                                submission.getEvidenceUrl(),
                                submission.getActorName(),
                                time(submission.getCreatedAt()));

        return new Obligation(
                row.getSponsorshipObligationId(),
                row.getPartyCode(),
                row.getTitle(),
                row.getDescription(),
                row.getDueOn(),
                row.getStatusCode(),
                row.getAssigneeProfileId(),
                row.getAssigneeName(),
                mine,
                active.contains(row.getAssigneeProfileId()),
                within(agreement, row.getDueOn()),
                proof,
                resolutionId,
                time(row.getCreatedAt()),
                time(row.getUpdatedAt()),
                actions);
    }

    private static boolean canActivate(AgreementState state) {
        return state.total() <= 100
                && state.club() > 0
                && state.partner() > 0
                && state.invalid() == 0
                && state.open() == state.total();
    }

    private Event toEvent(SponsorshipEvent row, boolean reveal) {
        return new Event(
                row.getSponsorshipEventId(),
                row.getSponsorshipAgreementId(),
                row.getSponsorshipObligationId(),
                row.getSourceEventId(),
                row.getActionCode(),
                row.getFromStatusCode(),
                row.getToStatusCode(),
                reveal ? row.getNote() : "",
                reveal ? row.getEvidenceText() : null,
                reveal ? row.getEvidenceUrl() : null,
                reveal ? row.getActorName() : "",
                reveal ? row.getActorMode() : null,
                reveal ? row.getAssigneeName() : "",
                row.getVersion(),
                time(row.getCreatedAt()));
    }

    private void notifyActivation(SponsorshipEvent event) {
        obligations
                .findCurrentAssignees(event.getSponsorshipAgreementId())
                .forEach(
                        person ->
                                notifications.notifyClubProfile(
                                        person,
                                        new NotificationCommand(
                                                event.getClubId(),
                                                "SPONSORSHIP_STATUS",
                                                "후원·협력 담당 알림",
                                                "협약이 활성화되었습니다. 담당 제공 항목과 기한을 확인해주세요.",
                                                "SPONSORSHIP_AGREEMENT",
                                                event.getSponsorshipAgreementId(),
                                                "/clubs/"
                                                        + event.getClubId()
                                                        + "/more/sponsorships?status=ALL&agreementId="
                                                        + event.getSponsorshipAgreementId(),
                                                "sponsorship-event:"
                                                        + event.getSponsorshipEventId())));
    }

    private void notifyEvent(SponsorshipEvent event) {
        if (event.getAssigneeProfileId() == null
                || "CANCEL_OBLIGATION".equals(event.getActionCode())
                || "REMOVE_OBLIGATION".equals(event.getActionCode())) {
            return;
        }

        notifications.notifyClubProfile(
                event.getAssigneeProfileId(),
                new NotificationCommand(
                        event.getClubId(),
                        "SPONSORSHIP_STATUS",
                        "후원·협력 처리 알림",
                        "담당 제공 항목의 상태가 변경되었습니다. 현재 업무와 이력을 확인해주세요.",
                        "SPONSORSHIP_AGREEMENT",
                        event.getSponsorshipAgreementId(),
                        "/clubs/"
                                + event.getClubId()
                                + "/more/sponsorships?status=ALL&agreementId="
                                + event.getSponsorshipAgreementId()
                                + "&obligationId="
                                + event.getSponsorshipObligationId(),
                        "sponsorship-event:" + event.getSponsorshipEventId()));
    }

    private ClubProfile activeAssignee(Long clubId, Long profileId) {
        positive(profileId);

        ClubProfile person =
                profiles.findById(profileId).orElseThrow(() -> notFound("ClubProfile", profileId));
        ClubMember member =
                members.findById(person.getClubMemberId())
                        .filter(row -> clubId.equals(row.getClubId()))
                        .orElseThrow(() -> notFound("ClubProfile", profileId));

        if (!"ACTIVE".equals(member.getMembershipStatus())) {
            throw conflict("현재 활동 중인 담당자를 선택해주세요.");
        }

        return person;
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
        boolean manage = permissions.hasPermission(access, ClubCapability.SPONSORSHIP_MANAGE);

        return new Access(
                manage || permissions.hasPermission(access, ClubCapability.SPONSORSHIP_VIEW),
                manage);
    }

    private ClubAccess writeAccess(Long clubId, String userKey) {
        clubs.findForUpdate(clubId)
                .filter(Club::isActive)
                .orElseThrow(() -> notFound("Club", clubId));

        return access(clubId, userKey);
    }

    private ClubAccess access(Long clubId, String userKey) {
        ClubAccess access = accessResolver.requireActiveMember(clubId, userKey);

        features.requireFeatureEnabled(clubId, "SPONSORSHIP", "후원·협력");

        return access;
    }

    private SponsorshipAgreement agreement(Long clubId, Long agreementId) {
        positive(agreementId);

        return agreements
                .findBySponsorshipAgreementIdAndClubId(agreementId, clubId)
                .orElseThrow(() -> notFound("SponsorshipAgreement", agreementId));
    }

    private SponsorshipObligation obligation(Long clubId, Long agreementId, Long obligationId) {
        positive(obligationId);

        return obligations
                .findBySponsorshipObligationIdAndSponsorshipAgreementIdAndClubId(
                        obligationId, agreementId, clubId)
                .orElseThrow(() -> notFound("SponsorshipObligation", obligationId));
    }

    private static void visible(SponsorshipAgreement row, Access rights) {
        if (!rights.view() && Set.of("DRAFT", "CANCELLED").contains(row.getStatusCode())) {
            throw notFound("SponsorshipAgreement", row.getSponsorshipAgreementId());
        }
    }

    private static void visible(SponsorshipObligation row, ClubAccess access, Access rights) {
        if (!rights.view() && !id(access).equals(row.getAssigneeProfileId())) {
            throw notFound("SponsorshipObligation", row.getSponsorshipObligationId());
        }
    }

    private static void requireView(Access rights) {
        if (!rights.view()) {
            throw forbidden("후원·협력 운영 이력을 조회할 권한이 없습니다.");
        }
    }

    private static void requireManage(Access rights) {
        if (!rights.manage()) {
            throw forbidden("후원·협력 운영 담당자만 처리할 수 있습니다.");
        }
    }

    private static void requireState(String state, Set<String> allowed) {
        if (!allowed.contains(state)) {
            throw conflict("현재 상태에서는 처리할 수 없습니다. 최신 이력을 확인해주세요.");
        }
    }

    private static boolean within(SponsorshipAgreement agreement, LocalDate due) {
        return !due.isBefore(agreement.getStartsOn()) && !due.isAfter(agreement.getEndsOn());
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, text(value, 30, true).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw validation("지원하는 분류와 처리 종류를 선택해주세요.");
        }
    }

    private static void target(Action action, EventRequest body) {
        Long obligation = body.obligationId(),
                assignee = body.assigneeProfileId(),
                source = body.sourceEventId();

        Stream.of(obligation, assignee, source)
                .filter(Objects::nonNull)
                .forEach(ClubSponsorshipService::positive);

        boolean valid =
                switch (action) {
                    case ACTIVATE, CANCEL_AGREEMENT, TERMINATE_AGREEMENT, CLOSE_AGREEMENT ->
                            obligation == null && assignee == null && source == null;
                    case REASSIGN -> obligation != null && assignee != null && source == null;
                    case VERIFY_PROOF, RETURN_PROOF, REOPEN_OBLIGATION ->
                            obligation != null && assignee == null && source != null;
                    default -> obligation != null && assignee == null && source == null;
                };

        if (!valid) {
            throw validation("이 작업에 필요한 대상만 정확히 선택해주세요.");
        }
    }

    private static void https(String value) {
        try {
            URI uri = new URI(value);

            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getHost().isBlank()
                    || uri.getRawUserInfo() != null) {
                throw validation("인증 정보가 포함되지 않은 HTTPS 증빙 링크를 입력해주세요.");
            }
        } catch (URISyntaxException exception) {
            throw validation("유효한 HTTPS 증빙 링크를 입력해주세요.");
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

    private static void positive(Long value) {
        if (value == null || value < 1) {
            throw validation("유효한 처리 대상을 선택해주세요.");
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
            throw conflict("다른 작업으로 협약이 변경되었습니다. 최신 정보를 불러온 뒤 확인해주세요.");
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

    private static String empty(String value) {
        return value.isEmpty() ? null : value;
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
        ClubActivityContextHolder.setDetails("후원·협력 협약과 제공 항목을 처리했습니다.", "후원·협력 처리를 완료하지 못했습니다.");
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
