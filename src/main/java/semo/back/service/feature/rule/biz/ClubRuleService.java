package semo.back.service.feature.rule.biz;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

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
import semo.back.service.feature.position.biz.*;
import semo.back.service.feature.rule.vo.RuleDtos;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubRuleService {
    public static final String FEATURE_KEY = "CLUB_RULES";
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;
    private final ClubRepository clubs;
    private final ClubRuleRepository rules;
    private final ClubRuleVersionRepository versions;
    private final ClubRuleAcknowledgementRepository acknowledgements;
    private final ClubNotificationPublisher notifications;

    public RuleDtos.Page list(
            Long clubId, String userKey, boolean operator, String status, String query, int page) {
        ClubAccess access = access(clubId, userKey, operator, false);

        if (!Set.of("ALL", "ACTIVE", "ARCHIVED").contains(status)) {
            throw invalid("목록 상태가 올바르지 않습니다.");
        }
        if (query == null || query.length() > 100) {
            throw invalid("검색어는 100자 이내로 입력해주세요.");
        }

        String search = query.trim().toLowerCase(Locale.ROOT);

        search =
                search.isEmpty()
                        ? ""
                        : "%"
                                + search.replace("!", "!!").replace("%", "!%").replace("_", "!_")
                                + "%";

        var result = rules.search(clubId, operator, status, search, page(page));
        var highlights =
                result.isEmpty()
                        ? List.<ClubRuleVersion>of()
                        : versions.highlights(result.map(ClubRule::getRuleId).toList(), today());
        var byRule = highlights.stream().collect(Collectors.groupingBy(ClubRuleVersion::getRuleId));
        var confirmed =
                highlights.isEmpty()
                        ? Set.<Long>of()
                        : acknowledgements
                                .findByRuleVersionIdInAndClubProfileId(
                                        highlights.stream()
                                                .map(ClubRuleVersion::getRuleVersionId)
                                                .toList(),
                                        access.clubProfile().getClubProfileId())
                                .stream()
                                .map(ClubRuleAcknowledgement::getRuleVersionId)
                                .collect(Collectors.toSet());

        return new RuleDtos.Page(
                result.map(
                                r -> {
                                    var rows = byRule.getOrDefault(r.getRuleId(), List.of());
                                    var current = current(rows);
                                    var next = scheduled(rows);
                                    var visible =
                                            current != null
                                                    ? current
                                                    : next != null
                                                            ? next
                                                            : rows.stream()
                                                                    .findFirst()
                                                                    .orElse(null);

                                    return new RuleDtos.Summary(
                                            r.getRuleId(),
                                            operator ? r.getDraftTitle() : visible.getTitle(),
                                            r.getArchivedAt() != null,
                                            operator && r.isDraftPending(),
                                            current == null ? null : current.getVersionNumber(),
                                            current == null ? null : current.getEffectiveDate(),
                                            next == null ? null : next.getVersionNumber(),
                                            next == null ? null : next.getEffectiveDate(),
                                            r.getArchivedAt() == null
                                                    && current != null
                                                    && current.isAcknowledgementRequired()
                                                    && !confirmed.contains(
                                                            current.getRuleVersionId()));
                                })
                        .toList(),
                page,
                result.hasNext(),
                operator && manage(access));
    }

    /**
     * 게시판에서 지정한 회칙 발행본을 회원 열람 화면으로 연결한다.
     *
     * 처리 규칙: 발행본의 모임 소속을 확인한 뒤 해당 버전 번호로 상세를 구성하여 다른 모임의 발행 ID로 조회하지 못하게 한다.
     */
    public RuleDtos.Detail publication(Long clubId, String userKey, Long publicationId) {
        var access = access(clubId, userKey, false, false);
        var publication =
                versions.findById(publicationId)
                        .filter(v -> v.getClubId().equals(clubId))
                        .orElseThrow(() -> missing(publicationId));

        return detail(
                rule(clubId, publication.getRuleId()),
                access,
                false,
                publication.getVersionNumber(),
                0);
    }

    public RuleDtos.Detail detail(
            Long clubId,
            String userKey,
            Long id,
            boolean operator,
            Integer number,
            int historyPage) {
        ClubAccess access = access(clubId, userKey, operator, false);

        return detail(rule(clubId, id), access, operator, number, historyPage);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 회칙", successDetail = "회칙 초안을 작성했습니다.")
    public RuleDtos.Detail create(Long clubId, String userKey, RuleDtos.DraftRequest input) {
        ClubAccess access = access(clubId, userKey, true, true);
        var draft = validate(input);

        try {
            UUID.fromString(input.requestKey());
        } catch (RuntimeException error) {
            throw invalid("작성 요청 번호가 올바르지 않습니다.");
        }

        clubs.findForUpdate(clubId).orElseThrow(() -> missing(clubId));

        var existing = rules.findByClubIdAndRequestKey(clubId, input.requestKey());

        if (existing.isPresent()) {
            return detail(existing.get(), access, true, null, 0);
        }

        ClubRule rule =
                rules.saveAndFlush(
                        ClubRule.builder()
                                .clubId(clubId)
                                .requestKey(input.requestKey())
                                .draftTitle(draft.title())
                                .draftContent(draft.content())
                                .draftReason(draft.changeReason())
                                .draftEffectiveDate(draft.effectiveDate())
                                .draftAcknowledgementRequired(draft.acknowledgementRequired())
                                .draftPending(true)
                                .updatedByClubProfileId(access.clubProfile().getClubProfileId())
                                .build());

        source(rule, null);

        return detail(rule, access, true, null, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 회칙", successDetail = "회칙 개정 초안을 저장했습니다.")
    public RuleDtos.Detail edit(Long clubId, String userKey, Long id, RuleDtos.DraftRequest input) {
        var access = access(clubId, userKey, true, true);
        var draft = validate(input);
        var rule = locked(clubId, id);

        revision(rule, draft.revision());

        editable(rule);
        rule.edit(
                draft.title(),
                draft.content(),
                draft.changeReason(),
                draft.effectiveDate(),
                draft.acknowledgementRequired(),
                access.clubProfile().getClubProfileId());
        rule.touch(access.clubProfile().getClubProfileId());
        rules.flush();
        source(rule, null);

        return detail(rule, access, true, null, 0);
    }

    /**
     * 회칙 초안을 시행일이 있는 새 발행본으로 확정한다.
     *
     * 처리 규칙: 행 잠금과 revision 검사 뒤 당시 제목·본문·개정 사유·발행자 이름을 저장하며 기존 시행 예정 개정본이 있으면 추가 발행을 막는다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 회칙", successDetail = "회칙 발행본과 시행일을 확정했습니다.")
    public RuleDtos.Detail publish(
            Long clubId, String userKey, Long id, RuleDtos.ActionRequest input) {
        var access = access(clubId, userKey, true, true);
        var rule = locked(clubId, id);

        revision(rule, input == null ? null : input.revision());

        editable(rule);

        if (!rule.isDraftPending()) {
            throw conflict("새로 발행할 초안이 없습니다.");
        }
        if (rule.getDraftEffectiveDate().isBefore(today())) {
            throw invalid("시행일을 오늘 이후로 변경해주세요.");
        }
        if (scheduled(versions.highlights(List.of(id), today())) != null) {
            throw conflict("시행 예정 개정본이 있습니다. 먼저 취소하거나 시행 후 개정해주세요.");
        }

        var version =
                versions.saveAndFlush(
                        ClubRuleVersion.builder()
                                .clubId(clubId)
                                .ruleId(id)
                                .versionNumber(rule.getLastVersion() + 1)
                                .title(rule.getDraftTitle())
                                .content(rule.getDraftContent())
                                .changeReason(rule.getDraftReason())
                                .effectiveDate(rule.getDraftEffectiveDate())
                                .acknowledgementRequired(rule.isDraftAcknowledgementRequired())
                                .publishedByClubProfileId(access.clubProfile().getClubProfileId())
                                .publisherName(access.clubProfile().getDisplayName())
                                .build());

        rule.publish(access.clubProfile().getClubProfileId());
        rules.flush();
        source(rule, version.getVersionNumber());

        notifyMembers(
                rule,
                version,
                "PUBLISHED",
                "모임 회칙이 발행되었습니다",
                version.getTitle() + " · " + version.getEffectiveDate() + " 시행");

        return detail(rule, access, true, version.getVersionNumber(), 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 회칙", successDetail = "시행 예정 회칙을 사유와 함께 취소했습니다.")
    public RuleDtos.Detail cancel(
            Long clubId, String userKey, Long id, int number, RuleDtos.ActionRequest input) {
        var access = access(clubId, userKey, true, true);
        var rule = locked(clubId, id);

        revision(rule, input == null ? null : input.revision());

        editable(rule);

        String reason = required(input.reason(), 1000, "취소 사유");
        var version = version(clubId, id, number);

        if (version.getCancelledAt() != null || !version.getEffectiveDate().isAfter(today())) {
            throw conflict("시행 전인 개정본만 취소할 수 있습니다.");
        }

        version.cancel(reason, access.clubProfile().getClubProfileId(), now());
        rule.touch(access.clubProfile().getClubProfileId());
        rules.flush();
        source(rule, number);

        notifyMembers(rule, version, "CANCELLED", "회칙 시행 예고가 취소되었습니다", reason);

        return detail(rule, access, true, number, 0);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 회칙", successDetail = "회칙 적용을 사유와 함께 종료했습니다.")
    public RuleDtos.Detail archive(
            Long clubId, String userKey, Long id, RuleDtos.ActionRequest input) {
        var access = access(clubId, userKey, true, true);
        var rule = locked(clubId, id);

        revision(rule, input == null ? null : input.revision());

        editable(rule);
        rule.archive(
                required(input.reason(), 1000, "종료 사유"),
                access.clubProfile().getClubProfileId(),
                now());
        rules.flush();
        source(rule, rule.getLastVersion() == 0 ? null : rule.getLastVersion());

        if (rule.getLastVersion() > 0) {
            notifyMembers(
                    rule,
                    version(clubId, id, rule.getLastVersion()),
                    "ARCHIVED",
                    "모임 회칙 적용이 종료되었습니다",
                    rule.getArchiveReason());
        }

        return detail(rule, access, true, null, 0);
    }

    /**
     * 현재 시행 중인 회칙 발행본에 대한 회원의 확인을 기록한다.
     *
     * 처리 규칙: 확인이 필요한 최신 시행본인지 잠금 아래 재검사하고 버전·회원별 확인을 중복 저장하지 않는다.
     *
     * 주의: 확인 당시 회원 이름을 보존하며 다른 발행본의 확인으로 대체하지 않는다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "모임 회칙 확인", successDetail = "시행 중인 회칙 발행본을 확인했습니다.")
    public RuleDtos.Detail acknowledge(Long clubId, String userKey, Long id, int number) {
        var access = access(clubId, userKey, false, false);
        var rule = locked(clubId, id);

        editable(rule);

        var current = current(versions.highlights(List.of(id), today()));

        if (current == null
                || current.getVersionNumber() != number
                || !current.isAcknowledgementRequired()) {
            throw conflict("확인할 현재 회칙이 변경되었습니다. 최신 발행본을 확인해주세요.");
        }

        Long profileId = access.clubProfile().getClubProfileId();

        if (acknowledgements
                .findByRuleVersionIdAndClubProfileId(current.getRuleVersionId(), profileId)
                .isEmpty()) {
            acknowledgements.saveAndFlush(
                    ClubRuleAcknowledgement.builder()
                            .clubId(clubId)
                            .ruleVersionId(current.getRuleVersionId())
                            .clubProfileId(profileId)
                            .memberName(access.clubProfile().getDisplayName())
                            .acknowledgedAt(now())
                            .build());
        }

        return detail(rule, access, false, number, 0);
    }

    public RuleDtos.Acknowledgements acknowledgements(
            Long clubId,
            String userKey,
            Long id,
            int number,
            boolean historical,
            boolean pendingOnly,
            int page) {
        access(clubId, userKey, true, false);
        rule(clubId, id);

        var version = version(clubId, id, number);
        var result =
                historical
                        ? acknowledgements
                                .findByRuleVersionIdAndClubIdOrderByAcknowledgedAtDesc(
                                        version.getRuleVersionId(), clubId, page(page))
                                .map(
                                        a ->
                                                new RuleDtos.Member(
                                                        a.getClubProfileId(),
                                                        a.getMemberName(),
                                                        a.getAcknowledgedAt(),
                                                        a.getMemberName()))
                        : acknowledgements
                                .members(
                                        clubId, version.getRuleVersionId(), pendingOnly, page(page))
                                .map(
                                        a ->
                                                new RuleDtos.Member(
                                                        a.getProfileId(),
                                                        a.getDisplayName(),
                                                        a.getAcknowledgedAt(),
                                                        a.getAcknowledgedName()));

        return new RuleDtos.Acknowledgements(
                result.toList(),
                acknowledgements.countMembers(clubId),
                acknowledgements.countActive(clubId, version.getRuleVersionId()),
                page,
                result.hasNext(),
                historical);
    }

    private RuleDtos.Detail detail(
            ClubRule rule, ClubAccess access, boolean operator, Integer number, int historyPage) {
        if (!operator && rule.getLastVersion() == 0) {
            throw missing(rule.getRuleId());
        }

        var rows = versions.highlights(List.of(rule.getRuleId()), today());
        var current = current(rows);
        var next = scheduled(rows);
        var history =
                versions.findByRuleIdAndClubIdOrderByVersionNumberDesc(
                        rule.getRuleId(), rule.getClubId(), page(historyPage));
        var selected =
                number != null
                        ? version(rule.getClubId(), rule.getRuleId(), number)
                        : current != null
                                ? current
                                : next != null ? next : history.stream().findFirst().orElse(null);
        var visible = new ArrayList<>(rows);

        visible.addAll(history.toList());

        if (selected != null) {
            visible.add(selected);
        }

        var confirmed =
                visible.isEmpty()
                        ? Map.<Long, ClubRuleAcknowledgement>of()
                        : acknowledgements
                                .findByRuleVersionIdInAndClubProfileId(
                                        visible.stream()
                                                .map(ClubRuleVersion::getRuleVersionId)
                                                .distinct()
                                                .toList(),
                                        access.clubProfile().getClubProfileId())
                                .stream()
                                .collect(
                                        Collectors.toMap(
                                                ClubRuleAcknowledgement::getRuleVersionId, a -> a));

        return new RuleDtos.Detail(
                rule.getRuleId(),
                operator ? rule.getRevision() : null,
                operator
                        ? new RuleDtos.DraftRequest(
                                rule.getDraftTitle(),
                                rule.getDraftContent(),
                                rule.getDraftReason(),
                                rule.getDraftEffectiveDate(),
                                rule.isDraftAcknowledgementRequired(),
                                rule.getRevision(),
                                null)
                        : null,
                operator && rule.isDraftPending(),
                rule.getArchivedAt(),
                rule.getArchiveReason(),
                view(current, rule, current, confirmed),
                view(next, rule, current, confirmed),
                view(selected, rule, current, confirmed),
                history.stream()
                        .map(
                                v -> {
                                    var summary = view(v, rule, current, confirmed);

                                    return new RuleDtos.VersionSummary(
                                            summary.versionNumber(),
                                            summary.title(),
                                            summary.effectiveDate(),
                                            summary.status());
                                })
                        .toList(),
                historyPage,
                history.hasNext(),
                operator && manage(access));
    }

    private RuleDtos.Version view(
            ClubRuleVersion v,
            ClubRule r,
            ClubRuleVersion current,
            Map<Long, ClubRuleAcknowledgement> confirmed) {
        if (v == null) {
            return null;
        }

        String status =
                v.getCancelledAt() != null
                        ? "CANCELLED"
                        : r.getArchivedAt() != null
                                ? "ARCHIVED"
                                : v.getEffectiveDate().isAfter(today())
                                        ? "SCHEDULED"
                                        : current != null
                                                        && current.getRuleVersionId()
                                                                .equals(v.getRuleVersionId())
                                                ? "CURRENT"
                                                : "SUPERSEDED";

        return new RuleDtos.Version(
                v.getVersionNumber(),
                v.getTitle(),
                v.getContent(),
                v.getChangeReason(),
                v.getEffectiveDate(),
                v.isAcknowledgementRequired(),
                status,
                v.getPublisherName(),
                v.getCreatedAt(),
                v.getCancelledAt(),
                v.getCancelReason(),
                confirmed.containsKey(v.getRuleVersionId())
                        ? confirmed.get(v.getRuleVersionId()).getAcknowledgedAt()
                        : null);
    }

    private ClubRuleVersion current(List<ClubRuleVersion> rows) {
        return rows.stream()
                .filter(v -> v.getCancelledAt() == null && !v.getEffectiveDate().isAfter(today()))
                .max(Comparator.comparingInt(ClubRuleVersion::getVersionNumber))
                .orElse(null);
    }

    private ClubRuleVersion scheduled(List<ClubRuleVersion> rows) {
        return rows.stream()
                .filter(v -> v.getCancelledAt() == null && v.getEffectiveDate().isAfter(today()))
                .max(Comparator.comparingInt(ClubRuleVersion::getVersionNumber))
                .orElse(null);
    }

    private ClubAccess access(Long clubId, String userKey, boolean operator, boolean write) {
        var access = accessResolver.requireActiveMember(clubId, userKey);

        if (!features.isFeatureEnabled(clubId, FEATURE_KEY)) {
            throw new SemoException.ForbiddenException("모임 회칙 기능이 활성화되지 않았습니다.");
        }
        if ((operator
                        && !(manage(access)
                                || permissions.hasPermission(access, ClubCapability.RULE_VIEW)))
                || (write && !manage(access))) {
            throw new SemoException.ForbiddenException("모임 회칙 운영 권한이 없습니다.");
        }

        return access;
    }

    private boolean manage(ClubAccess a) {
        return permissions.hasPermission(a, ClubCapability.RULE_MANAGE);
    }

    private ClubRule rule(Long clubId, Long id) {
        return rules.findByRuleIdAndClubId(id, clubId).orElseThrow(() -> missing(id));
    }

    private ClubRule locked(Long clubId, Long id) {
        return rules.lock(clubId, id).orElseThrow(() -> missing(id));
    }

    private ClubRuleVersion version(Long clubId, Long id, int number) {
        return versions.findByRuleIdAndClubIdAndVersionNumber(id, clubId, number)
                .orElseThrow(() -> missing(id));
    }

    private void revision(ClubRule r, Long revision) {
        if (revision == null || !Objects.equals(r.getRevision(), revision)) {
            throw conflict("회칙이 변경되었습니다. 최신 내용을 확인한 뒤 다시 시도해주세요.");
        }
    }

    private void editable(ClubRule r) {
        if (r.getArchivedAt() != null) {
            throw conflict("종료한 회칙은 변경하거나 확인할 수 없습니다.");
        }
    }

    private RuleDtos.DraftRequest validate(RuleDtos.DraftRequest input) {
        if (input == null
                || input.effectiveDate() == null
                || input.acknowledgementRequired() == null) {
            throw invalid("시행일과 확인 요청 여부를 입력해주세요.");
        }
        if (input.effectiveDate().getYear() < 2000 || input.effectiveDate().getYear() > 2100) {
            throw invalid("시행일은 2000~2100년 범위로 입력해주세요.");
        }

        return new RuleDtos.DraftRequest(
                required(input.title(), 200, "제목"),
                required(input.content(), 20000, "본문"),
                required(input.changeReason(), 1000, "제정·개정 이유"),
                input.effectiveDate(),
                input.acknowledgementRequired(),
                input.revision(),
                input.requestKey());
    }

    private String required(String s, int max, String field) {
        if (s == null || s.isBlank() || s.trim().length() > max) {
            throw invalid(field + "은 1~" + max + "자로 입력해주세요.");
        }

        return s.trim();
    }

    private PageRequest page(int n) {
        if (n < 0 || n > 10000) {
            throw invalid("페이지 번호가 올바르지 않습니다.");
        }

        return PageRequest.of(n, 20);
    }

    private LocalDate today() {
        return LocalDate.now(KOREA);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(KOREA);
    }

    private SemoException.ValidationException invalid(String s) {
        return new SemoException.ValidationException(s);
    }

    private SemoException.ConflictException conflict(String s) {
        return new SemoException.ConflictException(s);
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("모임 회칙", "ruleId", id);
    }

    private void source(ClubRule r, Integer v) {
        ClubActivityContextHolder.setSource("RULE", r.getRuleId(), v);
    }

    private void notifyMembers(
            ClubRule r, ClubRuleVersion v, String event, String title, String message) {
        for (var member : accessResolver.getActiveMemberSnapshots(r.getClubId())) {
            notifications.notifyProfile(
                    member.profileUser().getProfileId(),
                    new NotificationCommand(
                            r.getClubId(),
                            "RULE_" + event,
                            title,
                            message,
                            "RULE",
                            r.getRuleId(),
                            "/clubs/"
                                    + r.getClubId()
                                    + "/more/rules/"
                                    + r.getRuleId()
                                    + "?version="
                                    + v.getVersionNumber(),
                            "rule:" + r.getRuleId() + ":" + v.getVersionNumber() + ":" + event));
        }
    }
}
