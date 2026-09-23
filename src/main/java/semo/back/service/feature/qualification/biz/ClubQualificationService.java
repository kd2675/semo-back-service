package semo.back.service.feature.qualification.biz;

import java.net.URI;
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
import semo.back.service.feature.qualification.vo.QualificationContracts.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubQualificationService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter INPUT_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final Set<String> STATES =
            Set.of(
                    "DRAFT",
                    "SUBMITTED",
                    "RETURNED",
                    "APPROVED",
                    "WITHDRAWN",
                    "REVOKED",
                    "SUPERSEDED");
    private static final Set<String> EDITABLE = Set.of("DRAFT", "RETURNED");
    private static final Set<String> ONGOING = Set.of("DRAFT", "SUBMITTED", "RETURNED");

    private final ClubRepository clubs;
    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final QualificationTypeRepository types;
    private final QualificationCriterionRepository criteria;
    private final QualificationClaimRepository claims;
    private final QualificationEventRepository events;
    private final QualificationOperationRepository operations;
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

        page(page);

        String filter = filter(status, admin ? "SUBMITTED" : "ALL", STATES),
                search = text(query, 100, false).toLowerCase(Locale.ROOT);
        List<QualificationClaim> rows;
        boolean more;

        if (claimId != null) {
            QualificationClaim row = claim(clubId, claimId);

            if (!admin && !own(row, access)) {
                throw notFound("QualificationClaim", claimId);
            }

            rows = List.of(row);
            more = false;
        } else {
            var feed =
                    claims.findFeed(clubId, admin ? null : id(access), filter, search, page(page));

            rows = feed.getContent();
            more = feed.hasNext();
        }

        Projection projection = projection(clubId, rows);
        LocalDateTime now = now();

        return new Home(
                clubId,
                access.club().getName(),
                rights.view(),
                rights.manage(),
                now,
                rows.stream()
                        .map(row -> toClaim(row, access, rights, projection, now.toLocalDate()))
                        .toList(),
                more,
                admin
                        ? claims.countReviewPending(clubId, id(access))
                        : claims.countOwnPending(clubId, id(access), now.toLocalDate()),
                admin
                        ? claims.countReviewOverdue(clubId, id(access), now.minusDays(7))
                        : claims.countOwnOverdue(clubId, id(access), now.toLocalDate()));
    }

    public RecognitionPage getRecognitions(
            Long clubId, String userKey, boolean admin, int page, String query, String effect) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        LocalDate today = now().toLocalDate();
        var feed =
                claims.findRecognitionFeed(
                        clubId,
                        admin ? null : id(access),
                        filter(effect, "ALL", Set.of("VALID", "EXPIRING", "EXPIRED")),
                        text(query, 100, false).toLowerCase(Locale.ROOT),
                        today,
                        today.plusDays(30),
                        page(page));
        Projection projection = projection(clubId, feed.getContent());

        return new RecognitionPage(
                feed.stream().map(row -> toRecognition(row, access, projection, today)).toList(),
                feed.hasNext(),
                rights.view(),
                rights.manage(),
                today);
    }

    public TypePage getTypes(
            Long clubId, String userKey, boolean admin, int page, String query, String status) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        var feed =
                types.findFeed(
                        clubId,
                        filter(status, "ACTIVE", Set.of("ACTIVE", "PAUSED")),
                        text(query, 100, false).toLowerCase(Locale.ROOT),
                        page(page));
        Map<Long, QualificationCriterion> current = currentCriteria(feed.getContent());

        return new TypePage(
                feed.stream()
                        .map(row -> toType(row, current.get(row.getQualificationTypeId()), rights))
                        .toList(),
                feed.hasNext(),
                rights.view(),
                rights.manage(),
                now().toLocalDate());
    }

    public TypeDetail getTypeDetail(
            Long clubId, Long typeId, String userKey, boolean admin, int revisionPage) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        QualificationType type = type(clubId, typeId);
        QualificationCriterion current = current(type);
        QualificationClaim head = claims.findHead(clubId, typeId, id(access)).orElse(null),
                ongoing = claims.findOngoing(clubId, typeId, id(access)).orElse(null);
        List<QualificationClaim> rows = new ArrayList<>();

        if (head != null) {
            rows.add(head);
        }

        if (ongoing != null) {
            rows.add(ongoing);
        }

        Projection projection = projection(clubId, rows);
        LocalDate today = now().toLocalDate();
        ApplicationOption option = applicationOption(type, head, ongoing, today);
        var revisions =
                criteria.findByQualificationTypeIdOrderByRevisionNumberDesc(
                        typeId, page(revisionPage));

        return new TypeDetail(
                toType(type, current, rights),
                revisions.stream().map(this::toCriterion).toList(),
                revisions.hasNext(),
                revisionPage,
                head != null && "APPROVED".equals(head.getStatusCode())
                        ? toRecognition(head, access, projection, today)
                        : null,
                ongoing == null ? null : toClaim(ongoing, access, rights, projection, today),
                option.allowed(),
                option.kind(),
                option.previousId(),
                option.reason(),
                rights.view(),
                rights.manage(),
                today);
    }

    public Detail getDetail(
            Long clubId, Long claimId, String userKey, boolean admin, int eventPage) {
        ClubAccess access = access(clubId, userKey);
        Access rights = scopedRights(access, admin);
        QualificationClaim row = claim(clubId, claimId);

        visible(row, access, rights);

        List<QualificationClaim> rows = new ArrayList<>(List.of(row));
        QualificationClaim previous =
                row.getPreviousClaimId() == null ? null : claim(clubId, row.getPreviousClaimId());

        if (previous != null) {
            rows.add(previous);
        }

        Projection projection = projection(clubId, rows);
        QualificationType type = projection.types().get(row.getQualificationTypeId());
        QualificationCriterion current = projection.current().get(type.getQualificationTypeId());
        QualificationClaim head = projection.heads().get(pair(row));
        var history =
                events.findByQualificationClaimIdOrderByQualificationEventIdDesc(
                        claimId, page(eventPage));
        LocalDateTime now = now();

        return new Detail(
                toClaim(row, access, rights, projection, now.toLocalDate()),
                toType(type, current, rights),
                toCriterion(projection.criteria().get(row.getQualificationCriterionId())),
                toCriterion(current),
                previous == null
                        ? null
                        : toRecognition(previous, access, projection, now.toLocalDate()),
                head != null && "APPROVED".equals(head.getStatusCode())
                        ? toRecognition(head, access, projection, now.toLocalDate())
                        : null,
                history.stream().map(this::toEvent).toList(),
                history.hasNext(),
                eventPage,
                rights.view(),
                rights.manage(),
                now);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "활동 자격·수료")
    @RecordPersonalAchievements(value = {Metric.RECOGNITIONS})
    public Type saveType(Long clubId, Long typeId, String userKey, TypeRequest body) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        requireManage(rights);
        if (body == null) {
            throw validation("인정 기준을 입력해주세요.");
        }

        String title = text(body.title(), 120, true),
                description = text(body.description(), 2000, false),
                definition = text(body.criteriaText(), 4000, true);

        days(body.validityDays());

        if (body.acceptingApplications() == null) {
            throw validation("신청 접수 여부를 선택해주세요.");
        }

        QualificationType row =
                typeId == null
                        ? QualificationType.builder()
                                .clubId(clubId)
                                .currentRevisionNumber(1)
                                .build()
                        : type(clubId, typeId);
        QualificationCriterion previous = typeId == null ? null : current(row);
        String before = typeId == null ? "" : row.isAcceptingApplications() ? "ACTIVE" : "PAUSED";

        if (typeId == null) {
            if (body.expectedVersion() != null) {
                throw validation("새 기준에는 이전 버전을 입력하지 않습니다.");
            }
        } else {
            version(body.expectedVersion(), row.getVersion());
        }

        if (types.countTitleConflict(clubId, typeId, title) > 0) {
            throw conflict("같은 이름의 인정 기준이 있습니다. 구별되는 이름을 사용해주세요.");
        }

        boolean revised =
                previous == null
                        || !title.equals(previous.getTitle())
                        || !description.equals(previous.getDescription())
                        || !definition.equals(previous.getCriteriaText())
                        || !Objects.equals(body.validityDays(), previous.getValidityDays());

        if (!revised && row.isAcceptingApplications() == body.acceptingApplications()) {
            return toType(row, previous, rights);
        }

        int revision = row.getCurrentRevisionNumber();

        if (typeId != null) {
            row.incrementVersion();

            if (revised) {
                if (revision == Integer.MAX_VALUE) {
                    throw conflict("기준 개정 한도를 확인해주세요.");
                }

                revision++;
            }
        }

        row.update(title, description, body.acceptingApplications(), revision);
        types.saveAndFlush(row);

        QualificationCriterion selected =
                revised
                        ? criteria.saveAndFlush(
                                QualificationCriterion.builder()
                                        .clubId(clubId)
                                        .qualificationTypeId(row.getQualificationTypeId())
                                        .revisionNumber(revision)
                                        .title(title)
                                        .description(description)
                                        .criteriaText(definition)
                                        .validityDays(body.validityDays())
                                        .actorClubProfileId(id(access))
                                        .actorName(name(access))
                                        .build())
                        : previous;

        saveEvent(
                access,
                row,
                null,
                selected,
                null,
                typeId == null ? "CREATE_TYPE" : "UPDATE_TYPE",
                before,
                "모임의 활동 인정 기준을 저장했습니다.");
        activity();

        return toType(row, selected, rights);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "활동 자격·수료")
    @RecordPersonalAchievements(value = {Metric.RECOGNITIONS})
    public Claim saveClaim(
            Long clubId, Long claimId, String userKey, ClaimRequest body, boolean admin) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        if (admin) {
            requireView(rights);
        }

        if (body == null) {
            throw validation("수료·활동 증빙을 입력해주세요.");
        }

        QualificationClaim row = claimId == null ? null : claim(clubId, claimId);

        if (row != null) {
            visible(row, access, rights);

            requireOwn(row, access);
        }

        QualificationType type = type(clubId, body.typeId());
        QualificationCriterion criterion =
                criterion(clubId, type.getQualificationTypeId(), body.criterionId());

        if (criterion.getRevisionNumber() != type.getCurrentRevisionNumber()) {
            throw conflict("인정 기준이 변경되었습니다. 최신 기준을 읽고 확인한 뒤 다시 저장해주세요.");
        }

        LocalDate completed = date(body.completedOn());

        if (completed.isAfter(now().toLocalDate())) {
            throw validation("수료·활동 완료일은 오늘 또는 이전이어야 합니다.");
        }

        String proof = text(body.evidenceText(), 2000, true), url = url(body.evidenceUrl());

        if (body.previousClaimId() != null) {
            previous(clubId, body.previousClaimId(), type.getQualificationTypeId(), id(access));
        }

        if (row == null) {
            if (body.expectedVersion() != null) {
                throw validation("새 신청에는 이전 버전을 입력하지 않습니다.");
            }

            QualificationClaim
                    head =
                            claims.findHead(clubId, type.getQualificationTypeId(), id(access))
                                    .orElse(null),
                    ongoing =
                            claims.findOngoing(clubId, type.getQualificationTypeId(), id(access))
                                    .orElse(null);
            ApplicationOption option = applicationOption(type, head, ongoing, now().toLocalDate());

            if (!option.allowed()) {
                throw conflict(option.reason());
            }
            if (!Objects.equals(option.previousId(), body.previousClaimId())) {
                throw conflict("최신 인정 이력에서 갱신·재신청을 시작해주세요.");
            }

            row =
                    QualificationClaim.builder()
                            .clubId(clubId)
                            .qualificationTypeId(type.getQualificationTypeId())
                            .claimantClubProfileId(id(access))
                            .memberName(name(access))
                            .previousClaimId(body.previousClaimId())
                            .applicationKind(option.kind())
                            .statusCode("DRAFT")
                            .build();
        } else {
            version(body.expectedVersion(), row.getVersion());

            requireState(row, EDITABLE);
            if (!type.getQualificationTypeId().equals(row.getQualificationTypeId())
                    || !Objects.equals(body.previousClaimId(), row.getPreviousClaimId())) {
                throw validation("기존 신청의 기준 유형과 이전 인정은 변경할 수 없습니다. 새 신청으로 시작해주세요.");
            }

            row.incrementVersion();
        }

        String before = claimId == null ? "" : row.getStatusCode();

        row.updateProof(criterion.getQualificationCriterionId(), completed, proof, url);
        claims.saveAndFlush(row);
        saveEvent(
                access,
                type,
                row,
                criterion,
                null,
                claimId == null ? "CREATE_CLAIM" : "UPDATE_CLAIM",
                before,
                "수료·활동 증빙 초안을 저장했습니다.");
        activity();

        return toClaim(row, access, rights, projection(clubId, List.of(row)), now().toLocalDate());
    }

    /**
     * 자격 신청의 제출·인정·갱신·취소를 기준 버전과 연결한다.
     *
     * 처리 규칙: 제출 시 최신 기준을 확인하고 심사는 최신 제출 이력을 대상으로 하며 갱신 승인 시 이전 인정을 대체 상태로 보존한다.
     *
     * 주의: 갱신 인정을 취소해도 대체된 이전 인정이 자동 복구되지는 않는다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "활동 자격·수료")
    @RecordPersonalAchievements(value = {Metric.RECOGNITIONS})
    public Event command(
            Long clubId, Long claimId, String userKey, EventRequest body, boolean admin) {
        ClubAccess access = writeAccess(clubId, userKey);
        Access rights = rights(access);

        if (admin) {
            requireView(rights);
        }

        QualificationClaim row = claim(clubId, claimId);

        visible(row, access, rights);

        if (body == null) {
            throw validation("신청 처리 내용을 입력해주세요.");
        }

        Action action = action(body.actionCode());

        authorize(action, row, access, rights);
        target(action, body.sourceEventId());
        nonnegative(body.expectedVersion());

        if (body.sourceEventId() != null) {
            events.findByQualificationEventIdAndQualificationClaimIdAndClubId(
                            body.sourceEventId(), claimId, clubId)
                    .orElseThrow(() -> notFound("QualificationEvent", body.sourceEventId()));
        }

        String note = text(body.note(), 1000, action != Action.SUBMIT),
                key = key(body.operationKey()),
                signature =
                        hash(
                                id(access),
                                claimId,
                                action,
                                body.expectedVersion(),
                                body.sourceEventId(),
                                note);
        var prior = replay(clubId, key, access, signature);

        if (prior.isPresent()) {
            return toEvent(prior.get());
        }

        version(body.expectedVersion(), row.getVersion());

        QualificationType type = type(clubId, row.getQualificationTypeId());
        QualificationCriterion criterion =
                criterion(clubId, type.getQualificationTypeId(), row.getQualificationCriterionId());
        Sources sources = sources(List.of(row)).get(claimId);

        if (action == Action.APPROVE || action == Action.RETURN) {
            latest(sources.submission(), body.sourceEventId());
        } else if (action == Action.REVOKE) {
            latest(sources.approval(), body.sourceEventId());
        }

        String before = row.getStatusCode();
        LocalDateTime now = now();

        switch (action) {
            case SUBMIT -> {
                requireState(row, EDITABLE);
                requireAccepting(type);
                if (criterion.getRevisionNumber() != type.getCurrentRevisionNumber()) {
                    throw conflict("인정 기준이 변경되었습니다. 최신 기준을 확인하고 초안을 저장한 뒤 제출해주세요.");
                }
                if (row.getCompletedOn().isAfter(now.toLocalDate())) {
                    throw validation("완료일을 확인해주세요.");
                }

                text(row.getEvidenceText(), 2000, true);
                url(row.getEvidenceUrl());

                requireEligibleParent(row, now.toLocalDate());
                requireSoleOngoing(row);

                row.submit(now);
            }
            case WITHDRAW -> {
                requireState(row, ONGOING);

                row.transition("WITHDRAWN");
            }
            case APPROVE -> {
                requireState(row, Set.of("SUBMITTED"));
                requireAccepting(type);
                requireActiveClaimant(row);

                QualificationClaim parent = requireEligibleParent(row, now.toLocalDate());

                requireSoleOngoing(row);

                LocalDate end =
                        criterion.getValidityDays() == null
                                ? null
                                : now.toLocalDate().plusDays(criterion.getValidityDays() - 1L);

                if (end != null && end.getYear() > 2100) {
                    throw validation("계산된 인정 종료일은 2100년 이내여야 합니다.");
                }

                if ("RENEWAL".equals(row.getApplicationKind())) {
                    version(parent.getVersion(), parent.getVersion());

                    Long originalApproval =
                            sources(List.of(parent))
                                    .get(parent.getQualificationClaimId())
                                    .approval();

                    parent.incrementVersion();
                    parent.transition("SUPERSEDED");
                    claims.saveAndFlush(parent);
                    saveEvent(
                            access,
                            type,
                            parent,
                            criterion(
                                    clubId,
                                    type.getQualificationTypeId(),
                                    parent.getQualificationCriterionId()),
                            originalApproval,
                            "SUPERSEDE",
                            "APPROVED",
                            "갱신 승인이 새 인정으로 대체했습니다. 이전 인정은 자동 복구되지 않습니다.");
                }

                row.approve(now, end);
            }
            case RETURN -> {
                requireState(row, Set.of("SUBMITTED"));

                row.transition("RETURNED");
            }
            case REVOKE -> {
                requireState(row, Set.of("APPROVED"));

                row.transition("REVOKED");
            }
        }

        row.incrementVersion();
        claims.saveAndFlush(row);

        QualificationEvent event =
                saveEvent(
                        access,
                        type,
                        row,
                        criterion,
                        body.sourceEventId(),
                        action.name(),
                        before,
                        note);

        operations.saveAndFlush(
                QualificationOperation.builder()
                        .clubId(clubId)
                        .operationKey(key)
                        .payloadHash(signature)
                        .actorClubProfileId(id(access))
                        .qualificationEventId(event.getQualificationEventId())
                        .build());
        notifications.notifyClubProfile(
                row.getClaimantClubProfileId(),
                new NotificationCommand(
                        clubId,
                        "QUALIFICATION_STATUS",
                        "활동 자격·수료 처리 알림",
                        "모임 내 신청 또는 인정 상태가 변경되었습니다. 내 기록을 확인해주세요.",
                        "ACTIVITY_QUALIFICATION",
                        claimId,
                        "/clubs/" + clubId + "/more/qualifications?status=ALL&claimId=" + claimId,
                        "qualification-event:" + event.getQualificationEventId()));
        activity();

        return toEvent(event);
    }

    private QualificationEvent saveEvent(
            ClubAccess access,
            QualificationType type,
            QualificationClaim row,
            QualificationCriterion criterion,
            Long source,
            String action,
            String before,
            String note) {
        QualificationEvent event =
                events.saveAndFlush(
                        QualificationEvent.builder()
                                .clubId(type.getClubId())
                                .qualificationTypeId(type.getQualificationTypeId())
                                .qualificationClaimId(
                                        row == null ? null : row.getQualificationClaimId())
                                .qualificationCriterionId(criterion.getQualificationCriterionId())
                                .criterionRevisionNumber(criterion.getRevisionNumber())
                                .sourceEventId(source)
                                .actorClubProfileId(id(access))
                                .actorName(name(access))
                                .claimantClubProfileId(
                                        row == null ? null : row.getClaimantClubProfileId())
                                .memberName(row == null ? "" : row.getMemberName())
                                .actionCode(action)
                                .fromStatusCode(before)
                                .toStatusCode(
                                        row == null
                                                ? type.isAcceptingApplications()
                                                        ? "ACTIVE"
                                                        : "PAUSED"
                                                : row.getStatusCode())
                                .note(note)
                                .title(criterion.getTitle())
                                .description(criterion.getDescription())
                                .criteriaText(criterion.getCriteriaText())
                                .validityDays(criterion.getValidityDays())
                                .previousClaimId(row == null ? null : row.getPreviousClaimId())
                                .applicationKind(row == null ? null : row.getApplicationKind())
                                .completedOn(row == null ? null : row.getCompletedOn())
                                .evidenceText(row == null ? "" : row.getEvidenceText())
                                .evidenceUrl(row == null ? null : row.getEvidenceUrl())
                                .recognizedAt(row == null ? null : row.getRecognizedAt())
                                .validFrom(row == null ? null : row.getValidFrom())
                                .validUntil(row == null ? null : row.getValidUntil())
                                .version(row == null ? type.getVersion() : row.getVersion())
                                .build());

        entityManager.detach(event);

        return events.findByQualificationEventIdAndClubId(
                        event.getQualificationEventId(), type.getClubId())
                .orElseThrow();
    }

    private Optional<QualificationEvent> replay(
            Long clubId, String key, ClubAccess actor, String signature) {
        var previous = operations.findByClubIdAndOperationKey(clubId, key);

        if (previous.isEmpty()) {
            return Optional.empty();
        }

        if (!id(actor).equals(previous.get().getActorClubProfileId())
                || !signature.equals(previous.get().getPayloadHash())) {
            throw conflict("같은 작업 번호로 다른 내용을 처리할 수 없습니다.");
        }

        return Optional.of(
                events.findByQualificationEventIdAndClubId(
                                previous.get().getQualificationEventId(), clubId)
                        .orElseThrow());
    }

    private record Pair(Long typeId, Long profileId) {}

    private static Pair pair(QualificationClaim row) {
        return new Pair(row.getQualificationTypeId(), row.getClaimantClubProfileId());
    }

    private record Sources(Long submission, Long approval, String reviewNote) {}

    private Map<Long, Sources> sources(List<QualificationClaim> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }

        var all =
                events
                        .findLatestSources(
                                rows.stream()
                                        .map(QualificationClaim::getQualificationClaimId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.groupingBy(QualificationEvent::getQualificationClaimId));

        return rows.stream()
                .collect(
                        Collectors.toMap(
                                QualificationClaim::getQualificationClaimId,
                                row -> {
                                    List<QualificationEvent> history =
                                            all.getOrDefault(
                                                    row.getQualificationClaimId(), List.of());

                                    return new Sources(
                                            latestId(history, "SUBMIT"),
                                            latestId(history, "APPROVE"),
                                            history.stream()
                                                    .filter(
                                                            event ->
                                                                    Set.of(
                                                                                    "APPROVE",
                                                                                    "RETURN",
                                                                                    "REVOKE")
                                                                            .contains(
                                                                                    event
                                                                                            .getActionCode()))
                                                    .max(
                                                            Comparator.comparing(
                                                                    QualificationEvent
                                                                            ::getQualificationEventId))
                                                    .map(QualificationEvent::getNote)
                                                    .orElse(""));
                                },
                                (a, b) -> a));
    }

    private static Long latestId(List<QualificationEvent> rows, String action) {
        return rows.stream()
                .filter(row -> action.equals(row.getActionCode()))
                .map(QualificationEvent::getQualificationEventId)
                .max(Long::compare)
                .orElse(null);
    }

    private record Projection(
            Map<Long, QualificationType> types,
            Map<Long, QualificationCriterion> criteria,
            Map<Long, QualificationCriterion> current,
            Map<Pair, QualificationClaim> heads,
            Map<Pair, QualificationClaim> ongoing,
            Map<Long, Sources> sources,
            Set<Long> active) {}

    private Projection projection(Long clubId, List<QualificationClaim> rows) {
        if (rows.isEmpty()) {
            return new Projection(
                    Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Set.of());
        }

        List<Long> ids =
                rows.stream().map(QualificationClaim::getQualificationClaimId).distinct().toList();
        Map<Pair, QualificationClaim> heads =
                claims.findHeadsForRows(ids).stream()
                        .collect(Collectors.toMap(ClubQualificationService::pair, row -> row));
        Map<Pair, QualificationClaim> ongoing =
                claims.findOngoingForRows(ids).stream()
                        .collect(Collectors.toMap(ClubQualificationService::pair, row -> row));
        Map<Long, QualificationClaim> batch = new LinkedHashMap<>();

        rows.forEach(row -> batch.put(row.getQualificationClaimId(), row));
        heads.values().forEach(row -> batch.put(row.getQualificationClaimId(), row));
        ongoing.values().forEach(row -> batch.put(row.getQualificationClaimId(), row));

        List<QualificationType> allTypes =
                types.findAllById(
                        batch.values().stream()
                                .map(QualificationClaim::getQualificationTypeId)
                                .distinct()
                                .toList());
        Map<Long, QualificationCriterion> allCriteria =
                criteria
                        .findAllById(
                                batch.values().stream()
                                        .map(QualificationClaim::getQualificationCriterionId)
                                        .distinct()
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        QualificationCriterion::getQualificationCriterionId,
                                        row -> row));

        return new Projection(
                allTypes.stream()
                        .collect(
                                Collectors.toMap(
                                        QualificationType::getQualificationTypeId, row -> row)),
                allCriteria,
                currentCriteria(allTypes),
                heads,
                ongoing,
                sources(List.copyOf(batch.values())),
                Set.copyOf(
                        claims.findActiveProfiles(
                                clubId,
                                batch.values().stream()
                                        .map(QualificationClaim::getClaimantClubProfileId)
                                        .distinct()
                                        .toList())));
    }

    private Map<Long, QualificationCriterion> currentCriteria(List<QualificationType> rows) {
        return rows.isEmpty()
                ? Map.of()
                : criteria
                        .findCurrentForTypes(
                                rows.stream()
                                        .map(QualificationType::getQualificationTypeId)
                                        .toList())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        QualificationCriterion::getQualificationTypeId,
                                        row -> row));
    }

    private record ApplicationOption(
            boolean allowed, String kind, Long previousId, String reason) {}

    private static ApplicationOption applicationOption(
            QualificationType type,
            QualificationClaim head,
            QualificationClaim ongoing,
            LocalDate today) {
        String kind =
                head == null
                        ? "NEW"
                        : "REVOKED".equals(head.getStatusCode()) ? "REAPPLICATION" : "RENEWAL";
        Long previous = head == null ? null : head.getQualificationClaimId();

        if (ongoing != null) {
            return new ApplicationOption(
                    false, kind, previous, "진행 중인 신청이 있습니다. 해당 신청에서 수정·철회를 진행해주세요.");
        }

        if (!type.isAcceptingApplications()) {
            return new ApplicationOption(false, kind, previous, "현재 신청 접수가 중지된 기준입니다.");
        }

        if (head == null || "REVOKED".equals(head.getStatusCode())) {
            return new ApplicationOption(true, kind, previous, "");
        }

        if (!"APPROVED".equals(head.getStatusCode())) {
            return new ApplicationOption(false, kind, previous, "최신 인정 이력을 다시 확인해주세요.");
        }

        if (head.getValidUntil() == null) {
            return new ApplicationOption(
                    false, kind, previous, "영구 수료는 갱신이 필요하지 않습니다. 철회한 뒤에만 새로 신청할 수 있습니다.");
        }

        if (today.isBefore(head.getValidUntil().minusDays(30))) {
            return new ApplicationOption(false, kind, previous, "갱신은 인정 종료일 30일 전부터 신청할 수 있습니다.");
        }

        return new ApplicationOption(true, kind, previous, "");
    }

    private static boolean eligibleParent(
            QualificationClaim row, QualificationClaim head, LocalDate today) {
        if ("NEW".equals(row.getApplicationKind())) {
            return row.getPreviousClaimId() == null && head == null;
        }

        if (head == null
                || !Objects.equals(row.getPreviousClaimId(), head.getQualificationClaimId())) {
            return false;
        }

        if ("REAPPLICATION".equals(row.getApplicationKind())) {
            return "REVOKED".equals(head.getStatusCode());
        }

        return "RENEWAL".equals(row.getApplicationKind())
                && "APPROVED".equals(head.getStatusCode())
                && head.getValidUntil() != null
                && !today.isBefore(head.getValidUntil().minusDays(30));
    }

    private QualificationClaim requireEligibleParent(QualificationClaim row, LocalDate today) {
        QualificationClaim head =
                claims.findHead(
                                row.getClubId(),
                                row.getQualificationTypeId(),
                                row.getClaimantClubProfileId())
                        .orElse(null);

        if (!eligibleParent(row, head, today)) {
            throw conflict("이전 인정이 변경되거나 철회되었습니다. 기존 신청을 철회한 뒤 최신 이력에서 새로 신청해주세요.");
        }

        return head;
    }

    private void requireSoleOngoing(QualificationClaim row) {
        var ongoing =
                claims.findOngoing(
                        row.getClubId(),
                        row.getQualificationTypeId(),
                        row.getClaimantClubProfileId());

        if (ongoing.isPresent()
                && !ongoing.get().getQualificationClaimId().equals(row.getQualificationClaimId())) {
            throw conflict("같은 기준의 다른 진행 중인 신청이 있습니다.");
        }
    }

    private Claim toClaim(
            QualificationClaim row,
            ClubAccess actor,
            Access rights,
            Projection projection,
            LocalDate today) {
        QualificationType type = projection.types().get(row.getQualificationTypeId());
        QualificationCriterion criterion =
                projection.criteria().get(row.getQualificationCriterionId());
        Sources sources = projection.sources().get(row.getQualificationClaimId());
        boolean mine = own(row, actor),
                active = projection.active().contains(row.getClaimantClubProfileId()),
                changed = criterion.getRevisionNumber() != type.getCurrentRevisionNumber();
        List<String> actions = new ArrayList<>();

        if (EDITABLE.contains(row.getStatusCode()) && mine) {
            actions.add("UPDATE");

            if (type.isAcceptingApplications()
                    && !changed
                    && eligibleParent(row, projection.heads().get(pair(row)), today)) {
                actions.add("SUBMIT");
            }

            actions.add("WITHDRAW");
        }

        if ("SUBMITTED".equals(row.getStatusCode())) {
            if (mine) {
                actions.add("WITHDRAW");
            } else if (rights.manage()) {
                if (active
                        && type.isAcceptingApplications()
                        && eligibleParent(row, projection.heads().get(pair(row)), today)) {
                    actions.add("APPROVE");
                }

                actions.add("RETURN");
            }
        }

        if ("APPROVED".equals(row.getStatusCode()) && (mine || rights.manage())) {
            actions.add("REVOKE");
        }

        return new Claim(
                row.getQualificationClaimId(),
                row.getQualificationTypeId(),
                type.getTitle(),
                row.getQualificationCriterionId(),
                criterion.getRevisionNumber(),
                changed,
                row.getClaimantClubProfileId(),
                row.getMemberName(),
                mine,
                active,
                row.getApplicationKind(),
                row.getPreviousClaimId(),
                row.getCompletedOn(),
                row.getEvidenceText(),
                row.getEvidenceUrl(),
                row.getStatusCode(),
                effect(row, today),
                row.getVersion(),
                row.getSubmittedAt(),
                row.getRecognizedAt(),
                row.getValidFrom(),
                row.getValidUntil(),
                sources.submission(),
                sources.approval(),
                sources.reviewNote(),
                time(row.getCreatedAt()),
                time(row.getUpdatedAt()),
                actions);
    }

    private Recognition toRecognition(
            QualificationClaim row, ClubAccess actor, Projection projection, LocalDate today) {
        QualificationType type = projection.types().get(row.getQualificationTypeId());
        QualificationCriterion criterion =
                projection.criteria().get(row.getQualificationCriterionId());
        QualificationClaim head = projection.heads().get(pair(row));
        QualificationClaim ongoing =
                head != null
                                && head.getQualificationClaimId()
                                        .equals(row.getQualificationClaimId())
                                && "APPROVED".equals(row.getStatusCode())
                        ? projection.ongoing().get(pair(row))
                        : null;
        boolean mine = own(row, actor),
                eligible =
                        mine
                                && head != null
                                && head.getQualificationClaimId()
                                        .equals(row.getQualificationClaimId())
                                && "APPROVED".equals(row.getStatusCode())
                                && row.getValidUntil() != null
                                && applicationOption(type, head, ongoing, today).allowed();

        return new Recognition(
                row.getQualificationClaimId(),
                row.getQualificationTypeId(),
                type.getTitle(),
                criterion.getTitle(),
                row.getQualificationCriterionId(),
                criterion.getRevisionNumber(),
                row.getClaimantClubProfileId(),
                row.getMemberName(),
                mine,
                row.getApplicationKind(),
                row.getPreviousClaimId(),
                row.getRecognizedAt(),
                row.getValidFrom(),
                row.getValidUntil(),
                row.getStatusCode(),
                effect(row, today),
                eligible,
                ongoing == null ? null : ongoing.getQualificationClaimId(),
                ongoing == null ? null : ongoing.getStatusCode(),
                eligible ? List.of("DETAIL", "RENEW") : List.of("DETAIL"));
    }

    private Type toType(QualificationType row, QualificationCriterion current, Access rights) {
        return new Type(
                row.getQualificationTypeId(),
                row.getTitle(),
                row.getDescription(),
                row.isAcceptingApplications(),
                row.getVersion(),
                current.getQualificationCriterionId(),
                current.getRevisionNumber(),
                current.getCriteriaText(),
                current.getValidityDays(),
                rights.manage() ? List.of("UPDATE") : List.of());
    }

    private Criterion toCriterion(QualificationCriterion row) {
        return new Criterion(
                row.getQualificationCriterionId(),
                row.getQualificationTypeId(),
                row.getRevisionNumber(),
                row.getTitle(),
                row.getDescription(),
                row.getCriteriaText(),
                row.getValidityDays(),
                row.getActorName(),
                time(row.getCreatedAt()));
    }

    private Event toEvent(QualificationEvent row) {
        return new Event(
                row.getQualificationEventId(),
                row.getQualificationClaimId(),
                row.getQualificationTypeId(),
                row.getSourceEventId(),
                row.getActionCode(),
                row.getFromStatusCode(),
                row.getToStatusCode(),
                row.getNote(),
                row.getActorName(),
                row.getActorMode(),
                row.getMemberName(),
                row.getQualificationCriterionId(),
                row.getCriterionRevisionNumber(),
                row.getTitle(),
                row.getDescription(),
                row.getCriteriaText(),
                row.getValidityDays(),
                row.getPreviousClaimId(),
                row.getApplicationKind(),
                row.getCompletedOn(),
                row.getEvidenceText(),
                row.getEvidenceUrl(),
                row.getRecognizedAt(),
                row.getValidFrom(),
                row.getValidUntil(),
                row.getVersion(),
                time(row.getCreatedAt()));
    }

    private static String effect(QualificationClaim row, LocalDate today) {
        return !"APPROVED".equals(row.getStatusCode())
                ? "NONE"
                : row.getValidUntil() != null && row.getValidUntil().isBefore(today)
                        ? "EXPIRED"
                        : "VALID";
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
        boolean manage = permissions.hasPermission(access, ClubCapability.QUALIFICATION_MANAGE);

        return new Access(
                manage || permissions.hasPermission(access, ClubCapability.QUALIFICATION_VIEW),
                manage);
    }

    private ClubAccess access(Long clubId, String key) {
        positive(clubId);

        ClubAccess access = accessResolver.requireActiveMember(clubId, key);

        features.requireFeatureEnabled(clubId, "ACTIVITY_QUALIFICATION", "활동 자격·수료");

        return access;
    }

    private ClubAccess writeAccess(Long clubId, String key) {
        positive(clubId);
        clubs.findForUpdate(clubId)
                .filter(Club::isActive)
                .orElseThrow(() -> notFound("Club", clubId));

        return access(clubId, key);
    }

    private QualificationType type(Long clubId, Long id) {
        positive(id);

        return types.findByQualificationTypeIdAndClubId(id, clubId)
                .orElseThrow(() -> notFound("QualificationType", id));
    }

    private QualificationClaim claim(Long clubId, Long id) {
        positive(id);

        return claims.findByQualificationClaimIdAndClubId(id, clubId)
                .orElseThrow(() -> notFound("QualificationClaim", id));
    }

    private QualificationCriterion criterion(Long clubId, Long typeId, Long id) {
        positive(id);

        return criteria.findByQualificationCriterionIdAndQualificationTypeIdAndClubId(
                        id, typeId, clubId)
                .orElseThrow(() -> notFound("QualificationCriterion", id));
    }

    private QualificationCriterion current(QualificationType type) {
        return criteria.findByQualificationTypeIdAndRevisionNumber(
                        type.getQualificationTypeId(), type.getCurrentRevisionNumber())
                .orElseThrow(
                        () -> notFound("QualificationCriterion", type.getQualificationTypeId()));
    }

    private QualificationClaim previous(Long clubId, Long id, Long typeId, Long claimantId) {
        QualificationClaim row = claim(clubId, id);

        if (!typeId.equals(row.getQualificationTypeId())
                || !claimantId.equals(row.getClaimantClubProfileId())) {
            throw notFound("QualificationClaim", id);
        }

        return row;
    }

    private static void visible(QualificationClaim row, ClubAccess actor, Access rights) {
        if (!rights.view() && !own(row, actor)) {
            throw notFound("QualificationClaim", row.getQualificationClaimId());
        }
    }

    private static boolean own(QualificationClaim row, ClubAccess actor) {
        return id(actor).equals(row.getClaimantClubProfileId());
    }

    private static void requireOwn(QualificationClaim row, ClubAccess actor) {
        if (!own(row, actor)) {
            throw forbidden("본인의 신청만 수정·제출·철회할 수 있습니다.");
        }
    }

    private static void requireView(Access rights) {
        if (!rights.view()) {
            throw forbidden("활동 자격 운영 조회 권한이 필요합니다.");
        }
    }

    private static void requireManage(Access rights) {
        if (!rights.manage()) {
            throw forbidden("활동 자격 운영 권한이 필요합니다.");
        }
    }

    private static void authorize(
            Action action, QualificationClaim row, ClubAccess actor, Access rights) {
        switch (action) {
            case SUBMIT, WITHDRAW -> requireOwn(row, actor);
            case APPROVE, RETURN -> {
                requireManage(rights);
                if (own(row, actor)) {
                    throw forbidden("자신의 신청은 다른 담당자가 심사해야 합니다.");
                }
            }
            case REVOKE -> {
                if (!rights.manage()) {
                    requireOwn(row, actor);
                }
            }
        }
    }

    private void requireActiveClaimant(QualificationClaim row) {
        if (!claims.findActiveProfiles(row.getClubId(), List.of(row.getClaimantClubProfileId()))
                .contains(row.getClaimantClubProfileId())) {
            throw conflict("현재 활성 회원의 신청만 인정할 수 있습니다. 기존 신청은 반려할 수 있습니다.");
        }
    }

    private static void requireAccepting(QualificationType type) {
        if (!type.isAcceptingApplications()) {
            throw conflict("현재 이 기준은 신규 신청·승인 접수가 중지되어 있습니다.");
        }
    }

    private static void requireState(QualificationClaim row, Set<String> allowed) {
        if (!allowed.contains(row.getStatusCode())) {
            throw conflict("현재 상태에서는 처리할 수 없습니다. 최신 신청 이력을 확인해주세요.");
        }
    }

    private static void latest(Long expected, Long actual) {
        if (expected == null || !expected.equals(actual)) {
            throw conflict("심사·철회할 원본이 변경되었습니다. 최신 제출·인정 이력을 확인해주세요.");
        }
    }

    private static void target(Action action, Long source) {
        boolean required =
                action == Action.APPROVE || action == Action.RETURN || action == Action.REVOKE;

        if (required) {
            positive(source);
        } else if (source != null) {
            throw validation("이 작업에는 원본 처리 대상을 입력하지 않습니다.");
        }
    }

    private static Action action(String value) {
        try {
            return Action.valueOf(text(value, 30, true).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw validation("지원하지 않는 활동 자격 처리입니다.");
        }
    }

    private static String filter(String value, String fallback, Set<String> allowed) {
        String result = text(value, 30, false).toUpperCase(Locale.ROOT);

        if (result.isEmpty()) {
            result = fallback;
        }

        if (!"ALL".equals(result) && !allowed.contains(result)) {
            throw validation("조회 상태 필터를 확인해주세요.");
        }

        return result;
    }

    private static void days(Integer value) {
        if (value != null && (value < 1 || value > 3660)) {
            throw validation("인정 기간은 1~3660일이며 영구 수료는 기간 없이 지정합니다.");
        }
    }

    private static LocalDate date(String value) {
        try {
            if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}")) {
                throw validation("날짜는 연-월-일 형식으로 입력해주세요.");
            }

            LocalDate result = LocalDate.parse(value, INPUT_DATE);

            if (result.getYear() < 2000 || result.getYear() > 2100) {
                throw validation("날짜는 2000~2100년 범위여야 합니다.");
            }

            return result;
        } catch (DateTimeParseException exception) {
            throw validation("유효한 완료 날짜를 입력해주세요.");
        }
    }

    private static String url(String value) {
        String cleaned = text(value, 2000, false);

        if (cleaned.isEmpty()) {
            return null;
        }

        try {
            URI uri = URI.create(cleaned);

            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getHost().isBlank()
                    || uri.getUserInfo() != null) {
                throw validation("증빙 링크는 계정 정보 없는 HTTPS 주소여야 합니다.");
            }

            return cleaned;
        } catch (IllegalArgumentException exception) {
            throw validation("유효한 HTTPS 증빙 링크를 입력해주세요.");
        }
    }

    private static void positive(Long value) {
        if (value == null || value < 1) {
            throw validation("유효한 대상을 선택해주세요.");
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
            throw conflict("다른 작업으로 내용이 변경되었습니다. 최신 정보를 확인해주세요.");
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

    private static PageRequest page(int value) {
        if (value < 0 || value > 10000) {
            throw validation("페이지 범위를 확인해주세요.");
        }

        return PageRequest.of(value, 30);
    }

    private static String text(String value, int max, boolean required) {
        String cleaned = value == null ? "" : value.trim();

        if ((required && cleaned.isEmpty()) || cleaned.length() > max) {
            throw validation("필수 입력과 " + max + "자 이내 길이를 확인해주세요.");
        }

        return cleaned;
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
        ClubActivityContextHolder.setDetails("활동 자격·수료 기록을 처리했습니다.", "활동 자격 처리를 완료하지 못했습니다.");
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
