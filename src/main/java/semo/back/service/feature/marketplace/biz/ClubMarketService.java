package semo.back.service.feature.marketplace.biz;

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
import semo.back.service.feature.marketplace.vo.MarketDtos.*;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubMarketService {
    private static final Set<String> CATEGORIES =
            Set.of("SPORTS", "BOOKS", "MUSIC", "OUTDOOR", "LIVING", "OTHER");
    public static final String DEFAULT_RULES =
            "회원 개인 소유 물품만 등록해주세요. 상태와 하자, 구성품, 희망 가격을 정확히 적어주세요. 거래 금지 품목·위조품과 타인의 개인정보는 게시할 수 없습니다. 한 게시물은 물품 한 개 또는 나누지 않는 한 묶음으로 등록하고, 거래 장소와 연락 방법은 신청 이후 당사자끼리 확인해주세요.";

    private final ClubAccessResolver accessResolver;
    private final MarketAccessPolicy accessPolicy;
    private final MarketItemRepository items;
    private final MarketItemVersionRepository versions;
    private final MarketApplicationRepository applications;
    private final MarketAuditRepository audits;
    private final MarketReportRepository reports;
    private final MarketPolicyRepository policies;
    private final ClubRepository clubs;
    private final ClubProfileRepository profiles;
    private final ClubMemberRepository members;
    private final ClubNotificationPublisher notifications;

    public Home list(
            Long clubId,
            String key,
            boolean admin,
            String view,
            String status,
            String type,
            String category,
            String query,
            int page) {
        var actor = access(clubId, key, admin, false);

        choice(
                view,
                admin
                        ? Set.of("ALL", "HIDDEN", "SELLING", "APPLIED")
                        : Set.of("ALL", "SELLING", "APPLIED"),
                "목록");
        choice(status, Set.of("ALL", "OPEN", "RESERVED", "COMPLETED", "WITHDRAWN"), "물품 상태");
        choice(type, Set.of("ALL", "FREE", "SALE"), "거래 방식");

        if (!"ALL".equals(category)) {
            choice(category, CATEGORIES, "물품 분류");
        }

        var rows =
                items.list(
                        clubId,
                        id(actor),
                        admin,
                        view,
                        status,
                        type,
                        category,
                        text(query, 100, false),
                        page(page));
        var names = names(rows.stream().map(MarketItem::getSellerProfileId).toList());

        return new Home(
                new Page<>(
                        rows.stream()
                                .map(
                                        i ->
                                                itemView(
                                                        i,
                                                        actor,
                                                        admin,
                                                        names.get(i.getSellerProfileId())))
                                .toList(),
                        page,
                        rows.hasNext()),
                policy(clubId),
                admin && accessPolicy.manage(actor));
    }

    public Detail detail(Long clubId, Long itemId, String key, boolean admin) {
        var actor = access(clubId, key, admin, false);

        return detail(item(clubId, itemId), actor, admin);
    }

    public Page<Application> applications(
            Long clubId, Long itemId, String key, boolean admin, int page) {
        var actor = access(clubId, key, admin, false);
        var item = item(clubId, itemId);

        accessPolicy.visible(actor, item, admin);

        if (!admin && !accessPolicy.own(actor, item)) {
            throw forbidden();
        }

        var rows = applications.findByItemIdOrderByApplicationIdDesc(itemId, page(page));
        var names = names(rows.stream().map(MarketApplication::getApplicantProfileId).toList());

        return new Page<>(
                rows.stream()
                        .map(a -> applicationView(a, actor, names.get(a.getApplicantProfileId())))
                        .toList(),
                page,
                rows.hasNext());
    }

    public Page<Version> versions(Long clubId, Long itemId, String key, boolean admin, int page) {
        var actor = access(clubId, key, admin, false);

        accessPolicy.visible(actor, item(clubId, itemId), admin);

        var rows = versions.findByItemIdOrderByContentVersionDesc(itemId, page(page));

        return new Page<>(
                rows.stream()
                        .map(
                                v ->
                                        new Version(
                                                v.getVersionId(),
                                                v.getContentVersion(),
                                                v.getTitle(),
                                                v.getDescription(),
                                                v.getCategory(),
                                                v.getTradeType(),
                                                v.getPrice(),
                                                v.getConditionLabel(),
                                                v.getArea(),
                                                v.getReason(),
                                                v.getCreateDate()))
                        .toList(),
                page,
                rows.hasNext());
    }

    public Page<Audit> history(Long clubId, Long itemId, String key, boolean admin, int page) {
        var actor = access(clubId, key, admin, false);
        var item = item(clubId, itemId);
        var mine = applications.findByItemIdAndApplicantProfileId(itemId, id(actor));

        if (!admin && !accessPolicy.own(actor, item) && mine.isEmpty()) {
            throw forbidden();
        }

        var rows =
                audits.history(
                        itemId,
                        admin || accessPolicy.own(actor, item),
                        mine.map(MarketApplication::getApplicationId).orElse(-1L),
                        page(page));

        return new Page<>(
                rows.stream()
                        .map(
                                a ->
                                        new Audit(
                                                a.getAuditId(),
                                                a.getActorName(),
                                                a.getAction(),
                                                a.getDetail(),
                                                a.getContentVersion(),
                                                a.getCreateDate()))
                        .toList(),
                page,
                rows.hasNext());
    }

    /**
     * 회원 소유 물품을 등록하고 최초 조건을 불변 버전으로 보존한다.
     *
     * 처리 규칙: 모임 잠금 아래 등록 허용 기준과 요청 식별자를 확인하며 같은 요청은 같은 원본을 반환한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 장터")
    public Detail create(Long clubId, String key, Input in) {
        clubs.findForUpdate(clubId).orElseThrow(() -> missing(clubId));

        var actor = access(clubId, key, false, false);
        validate(in);
        uuid(in.requestKey());

        var old = items.findByClubIdAndRequestKey(clubId, in.requestKey()).orElse(null);

        if (old != null) {
            if (!accessPolicy.own(actor, old) || !same(old, in)) {
                throw conflict("다른 등록에 사용한 요청입니다.");
            }

            return detail(old, actor, false);
        }

        if (!policy(clubId).postingEnabled()) {
            throw conflict("운영자가 새 물품 등록을 잠시 중단했습니다.");
        }

        var item =
                MarketItem.builder()
                        .clubId(clubId)
                        .sellerProfileId(id(actor))
                        .requestKey(in.requestKey())
                        .status("OPEN")
                        .hidden(false)
                        .moderationReason("")
                        .revision(1L)
                        .contentVersion(1L)
                        .build();

        fill(item, in);
        items.saveAndFlush(item);
        snapshot(item, "최초 등록");
        audit(item, null, actor, "CREATED", "물품을 등록했습니다.");

        return detail(item, actor, false);
    }

    /**
     * 변경된 물품 조건을 새 버전으로 발행하고 대기 신청자의 재확인을 요청한다.
     *
     * 처리 규칙: 예약 이후 조건 변경은 차단하며 신청 당시 버전과 이전 확인 이력은 수정하지 않는다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 장터")
    public Detail update(Long clubId, Long itemId, String key, Input in) {
        var actor = access(clubId, key, false, false);
        var item = lock(clubId, itemId);

        owner(actor, item);

        validate(in);
        revision(item.getRevision(), in.revision());

        open(item);

        String reason = text(in.reason(), 1000, true);

        if (same(item, in)) {
            return detail(item, actor, false);
        }

        fill(item, in);
        item.setContentVersion(item.getContentVersion() + 1);
        touch(item);
        snapshot(item, reason);

        for (var a :
                applications.findByItemIdAndStatusIn(
                        itemId, List.of("PENDING", "NEEDS_CONFIRMATION"))) {
            a.setStatus("NEEDS_CONFIRMATION");
            a.setRevision(a.getRevision() + 1);

            notify(
                    item,
                    a.getApplicantProfileId(),
                    "물품 조건이 변경되었습니다. 새 조건을 확인해주세요.",
                    "terms:" + item.getContentVersion() + ":" + a.getApplicationId());
        }

        audit(item, null, actor, "UPDATED", reason);

        return detail(item, actor, false);
    }

    /**
     * 공개된 최신 조건을 확인한 회원의 신청을 비공개로 접수한다.
     *
     * 처리 규칙: 본인 물품 신청과 중복 신청을 차단하고 연락처는 해당 신청 관계에서만 제공한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 장터")
    public Detail apply(Long clubId, Long itemId, String key, Apply in) {
        var actor = access(clubId, key, false, false);
        var item = lock(clubId, itemId);

        if (in == null) {
            throw invalid("신청 내용을 확인해주세요.");
        }
        uuid(in.requestKey());

        String message = text(in.message(), 1000, true),
                contact = text(in.contactHint(), 200, true);
        var old = applications.findByItemIdAndApplicantProfileId(itemId, id(actor)).orElse(null);

        if (old != null) {
            if (old.getRequestKey().equals(in.requestKey())
                    && old.getMessage().equals(message)
                    && old.getContactHint().equals(contact)) {
                return detail(item, actor, false);
            }

            throw conflict("이미 신청한 기록이 있습니다. 기존 신청에서 재신청하거나 상태를 확인해주세요.");
        }

        open(item);

        revision(item.getRevision(), in.itemRevision());

        active(item.getSellerProfileId(), clubId);

        if (accessPolicy.own(actor, item)) {
            throw invalid("본인 물품에는 신청할 수 없습니다.");
        }
        if (applications.countByItemId(itemId) >= 200) {
            throw conflict("이 물품은 신청 한도에 도달했습니다.");
        }

        var a =
                applications.saveAndFlush(
                        MarketApplication.builder()
                                .clubId(clubId)
                                .itemId(itemId)
                                .applicantProfileId(id(actor))
                                .requestKey(in.requestKey())
                                .message(message)
                                .contactHint(contact)
                                .status("PENDING")
                                .acceptedVersion(item.getContentVersion())
                                .reservationNote("")
                                .revision(1L)
                                .build());

        audit(item, a, actor, "APPLIED", "조건 " + item.getContentVersion() + "판으로 신청했습니다.");

        notify(
                item,
                item.getSellerProfileId(),
                "물품에 새 신청이 도착했습니다.",
                "apply:" + a.getApplicationId());

        return detail(item, actor, false);
    }

    /**
     * 신청·예약·전달 확인을 당사자별 허용 전이에 따라 처리한다.
     *
     * 처리 규칙: 물품 행 잠금으로 예약자를 한 명으로 제한하고 등록자의 전달과 신청자의 수령 확인을 구분한다.
     * 취소·반려와 완료 시 남은 신청 정리도 같은 트랜잭션에서 이력·알림과 함께 저장한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 장터")
    public Detail applicationAction(
            Long clubId, Long itemId, Long applicationId, String key, String action, Command in) {
        var actor = access(clubId, key, false, false);
        var item = lock(clubId, itemId);
        var a =
                applications
                        .findByApplicationIdAndItemId(applicationId, itemId)
                        .orElseThrow(() -> missing(applicationId));

        if (in == null) {
            throw invalid("처리 내용을 확인해주세요.");
        }
        revision(a.getRevision(), in.revision());

        boolean seller = accessPolicy.own(actor, item),
                applicant = a.getApplicantProfileId().equals(id(actor));

        if (!seller && !applicant) {
            throw forbidden();
        }

        String reason = text(in.reason(), 1000, false), next;

        switch (action) {
            case "reconfirm", "reapply" -> {
                if (!applicant) {
                    throw forbidden();
                }

                open(item);
                active(item.getSellerProfileId(), clubId);

                revision(item.getRevision(), in.itemRevision());
                if ("reconfirm".equals(action)
                        ? !"NEEDS_CONFIRMATION".equals(a.getStatus())
                        : !Set.of("CANCELLED", "REJECTED", "NOT_SELECTED")
                                .contains(a.getStatus())) {
                    throw conflict("현재 신청 상태에서는 처리할 수 없습니다.");
                }

                a.setAcceptedVersion(item.getContentVersion());
                a.setReservationNote("");
                next = "PENDING";
                reason = "조건 " + item.getContentVersion() + "판을 확인했습니다.";
            }
            case "reserve" -> {
                if (!seller) {
                    throw forbidden();
                }

                open(item);

                revision(item.getRevision(), in.itemRevision());

                active(a.getApplicantProfileId(), clubId);

                if (!"PENDING".equals(a.getStatus())
                        || !a.getAcceptedVersion().equals(item.getContentVersion())) {
                    throw conflict("신청자가 최신 조건을 다시 확인해야 예약할 수 있습니다.");
                }

                a.setReservationNote(text(in.reason(), 1000, true));
                next = "RESERVED";
                item.setStatus("RESERVED");
                item.setReservedApplicationId(a.getApplicationId());
                touch(item);
            }
            case "cancel", "reject" -> {
                if ("reject".equals(action) && !seller) {
                    throw forbidden();
                }
                if ("cancel".equals(action) && !applicant && !seller) {
                    throw forbidden();
                }
                if (!Set.of("PENDING", "NEEDS_CONFIRMATION", "RESERVED").contains(a.getStatus())) {
                    throw conflict("전달 확인 중이거나 종료된 신청입니다. 전달 요청을 회수하거나 신고로 문의해주세요.");
                }

                reason = text(in.reason(), 1000, true);
                next = "reject".equals(action) ? "REJECTED" : "CANCELLED";

                if ("RESERVED".equals(a.getStatus())) {
                    selected(item, a);
                    item.setReservedApplicationId(null);
                    item.setStatus("OPEN");
                    touch(item);
                }
            }
            case "handover" -> {
                if (!seller) {
                    throw forbidden();
                }

                selected(item, a);

                if (!"RESERVED".equals(a.getStatus())) {
                    throw conflict("예약된 신청만 전달 처리할 수 있습니다.");
                }

                next = "AWAITING_RECEIPT";
                reason = "등록자가 전달을 처리했습니다. 신청자의 수령 확인을 기다립니다.";
            }
            case "undo-handover" -> {
                if (!seller) {
                    throw forbidden();
                }

                selected(item, a);

                if (!"AWAITING_RECEIPT".equals(a.getStatus())) {
                    throw conflict("수령 확인 대기 중인 요청만 회수할 수 있습니다.");
                }

                reason = text(in.reason(), 1000, true);
                next = "RESERVED";
            }
            case "receive" -> {
                if (!applicant) {
                    throw forbidden();
                }

                selected(item, a);

                if (!"AWAITING_RECEIPT".equals(a.getStatus())) {
                    throw conflict("등록자의 전달 처리 후 수령 확인할 수 있습니다.");
                }

                next = "COMPLETED";
                reason = "신청자가 수령을 확인했습니다.";
                item.setStatus("COMPLETED");
                touch(item);
                closePending(item, actor, "다른 회원에게 전달이 완료되었습니다.");
            }
            default -> throw invalid("처리 항목을 확인해주세요.");
        }

        a.setStatus(next);
        a.setRevision(a.getRevision() + 1);
        audit(item, a, actor, action.toUpperCase(Locale.ROOT).replace('-', '_'), reason);

        notify(
                item,
                seller ? a.getApplicantProfileId() : item.getSellerProfileId(),
                "신청·예약 상태가 변경되었습니다. 처리 내용을 확인해주세요.",
                "application:" + a.getApplicationId() + ":" + a.getRevision());

        return detail(item, actor, false);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 장터")
    public Detail itemAction(Long clubId, Long itemId, String key, String action, Command in) {
        var actor = access(clubId, key, false, false);
        var item = lock(clubId, itemId);

        owner(actor, item);

        if (in == null) {
            throw invalid("처리 내용을 확인해주세요.");
        }
        revision(item.getRevision(), in.revision());

        String reason = text(in.reason(), 1000, true);

        switch (action) {
            case "withdraw" -> {
                if (!"OPEN".equals(item.getStatus())) {
                    throw conflict("예약을 취소한 뒤 게시를 중단해주세요.");
                }

                item.setStatus("WITHDRAWN");
                closePending(item, actor, "등록자가 게시를 중단했습니다.");
            }
            case "reopen" -> {
                if (!"WITHDRAWN".equals(item.getStatus()) || item.isHidden()) {
                    throw conflict("게시 중단 상태에서만 다시 열 수 있습니다.");
                }
                if (!policy(clubId).postingEnabled()) {
                    throw conflict("새 등록과 다시 열기가 중단되었습니다.");
                }

                item.setStatus("OPEN");
            }
            default -> throw invalid("처리 항목을 확인해주세요.");
        }

        touch(item);
        audit(item, null, actor, action.toUpperCase(Locale.ROOT), reason);

        return detail(item, actor, false);
    }

    public Page<Report> reports(Long clubId, String key, boolean admin, String status, int page) {
        var actor = access(clubId, key, admin, false);

        choice(status, Set.of("OPEN", "RESOLVED"), "신고 상태");

        var rows =
                admin
                        ? reports.findByClubIdAndStatusOrderByReportIdAsc(
                                clubId, status, page(page))
                        : reports.findByClubIdAndReporterProfileIdOrderByReportIdDesc(
                                clubId, id(actor), page(page));

        return new Page<>(rows.stream().map(this::reportView).toList(), page, rows.hasNext());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 장터")
    public Report report(Long clubId, Long itemId, String key, ReportInput in) {
        var actor = access(clubId, key, false, false);
        var item = lock(clubId, itemId);

        accessPolicy.visible(actor, item, false);

        if (in == null) {
            throw invalid("신고 내용을 입력해주세요.");
        }
        uuid(in.requestKey());

        choice(
                in.category(),
                Set.of("PROHIBITED", "INACCURATE", "NO_SHOW", "ABUSE", "OTHER"),
                "신고 사유");

        String reason = text(in.reason(), 1500, true);
        var old =
                reports.findByClubIdAndReporterProfileIdAndRequestKey(
                                clubId, id(actor), in.requestKey())
                        .orElse(null);

        if (old != null) {
            if (!old.getItemId().equals(itemId)
                    || !old.getReason().equals(reason)
                    || !old.getCategory().equals(in.category())) {
                throw conflict("다른 신고에 사용한 요청입니다.");
            }

            return reportView(old);
        }

        if (reports.existsByItemIdAndReporterProfileIdAndStatus(itemId, id(actor), "OPEN")) {
            throw conflict("이미 검토 중인 신고가 있습니다. 내 신고에서 확인해주세요.");
        }

        var report =
                reports.saveAndFlush(
                        MarketReport.builder()
                                .clubId(clubId)
                                .itemId(itemId)
                                .reporterProfileId(id(actor))
                                .requestKey(in.requestKey())
                                .category(in.category())
                                .reason(reason)
                                .status("OPEN")
                                .resolution("")
                                .reviewerName("")
                                .revision(1L)
                                .build());

        for (var m :
                members.findByClubIdAndMembershipStatusOrderByJoinedAtAscClubMemberIdAsc(
                        clubId, "ACTIVE")) {
            if (Set.of("OWNER", "ADMIN").contains(m.getRoleCode())) {
                notifications.notifyProfile(
                        m.getProfileId(),
                        new NotificationCommand(
                                clubId,
                                "MARKET_REPORT",
                                "장터 신고 접수",
                                "게시물 신고를 검토해주세요.",
                                "MARKET_ITEM",
                                itemId,
                                "/clubs/" + clubId + "/admin/more/marketplace?view=REPORTS",
                                "market-report:" + report.getReportId() + ":" + m.getProfileId()));
            }
        }

        source(item);

        return reportView(report);
    }

    /**
     * 신고 결과와 게시물 공개 제한을 함께 기록한다.
     *
     * 처리 규칙: 숨김은 거래 상태를 덮어쓰지 않고 당사자의 취소·수령 확인과 이전 기록을 보존한다.
     */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 장터")
    public Report review(Long clubId, Long reportId, String key, Review in) {
        var actor = access(clubId, key, true, true);
        Long itemId =
                reports.itemIdForReview(reportId, clubId).orElseThrow(() -> missing(reportId));
        var item = lock(clubId, itemId);
        var report =
                reports.findByReportIdAndClubId(reportId, clubId)
                        .orElseThrow(() -> missing(reportId));

        if (in == null) {
            throw invalid("신고 처리 내용을 입력해주세요.");
        }
        revision(report.getRevision(), in.revision());
        if (!"OPEN".equals(report.getStatus())) {
            throw conflict("이미 검토한 신고입니다.");
        }

        choice(in.decision(), Set.of("KEEP", "HIDE"), "검토 결과");

        String reason = text(in.reason(), 1000, true);

        if ("HIDE".equals(in.decision())) {
            item.setHidden(true);
            item.setModerationReason(text(reason, 1000, true));
            touch(item);
            audit(item, null, actor, "HIDDEN", "운영자가 게시물을 숨김 처리했습니다.");
        }

        report.setStatus("RESOLVED");
        report.setResolution(reason);
        report.setReviewerName(actor.clubProfile().getDisplayName());
        report.setRevision(report.getRevision() + 1);
        notifications.notifyClubProfile(
                report.getReporterProfileId(),
                new NotificationCommand(
                        clubId,
                        "MARKET_UPDATE",
                        "장터 신고 검토 완료",
                        "내 신고에서 결과를 확인해주세요.",
                        "MARKET_ITEM",
                        itemId,
                        "/clubs/" + clubId + "/more/marketplace?view=REPORTS",
                        "market-report-result:" + reportId));

        notify(
                item,
                item.getSellerProfileId(),
                "게시물 신고 검토가 완료되었습니다. 공개 상태를 확인해주세요.",
                "report-owner:" + reportId);

        source(item);

        return reportView(report);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 장터")
    public Detail moderate(Long clubId, Long itemId, String key, boolean hidden, Command in) {
        var actor = access(clubId, key, true, true);
        var item = lock(clubId, itemId);

        if (in == null) {
            throw invalid("처리 사유를 입력해주세요.");
        }
        revision(item.getRevision(), in.revision());

        String reason = text(in.reason(), 1000, true);

        if (item.isHidden() == hidden) {
            throw conflict("이미 같은 공개 상태입니다.");
        }

        item.setHidden(hidden);
        item.setModerationReason(reason);
        touch(item);
        audit(item, null, actor, hidden ? "HIDDEN" : "RESTORED", reason);

        notify(
                item,
                item.getSellerProfileId(),
                hidden ? "운영자가 게시물을 숨겼습니다. 사유를 확인해주세요." : "게시물 공개가 복원되었습니다.",
                "moderate:" + item.getRevision());

        return detail(item, actor, true);
    }

    public Policy policy(Long clubId) {
        return policies.findById(clubId)
                .map(p -> new Policy(p.getRules(), p.isPostingEnabled(), p.getRevision()))
                .orElse(new Policy(DEFAULT_RULES, true, 0L));
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "회원 장터")
    public Policy updatePolicy(Long clubId, String key, Policy in) {
        clubs.findForUpdate(clubId).orElseThrow(() -> missing(clubId));
        access(clubId, key, true, true);

        if (in == null) {
            throw invalid("게시 기준을 입력해주세요.");
        }

        var p =
                policies.findById(clubId)
                        .orElse(
                                MarketPolicy.builder()
                                        .clubId(clubId)
                                        .rules(DEFAULT_RULES)
                                        .postingEnabled(true)
                                        .revision(0L)
                                        .build());

        revision(p.getRevision(), in.revision());

        p.setRules(text(in.rules(), 3000, true));
        p.setPostingEnabled(in.postingEnabled());
        p.setRevision(p.getRevision() + 1);
        policies.saveAndFlush(p);

        return policy(clubId);
    }

    private Detail detail(MarketItem item, ClubAccess actor, boolean admin) {
        accessPolicy.visible(actor, item, admin);

        var mine =
                applications
                        .findByItemIdAndApplicantProfileId(item.getItemId(), id(actor))
                        .orElse(null);

        return new Detail(
                itemView(item, actor, admin, name(item.getSellerProfileId())),
                mine == null
                        ? null
                        : applicationView(mine, actor, actor.clubProfile().getDisplayName()),
                admin || accessPolicy.own(actor, item),
                admin && accessPolicy.manage(actor),
                !admin && accessPolicy.editablePhotos(actor, item));
    }

    private Item itemView(MarketItem i, ClubAccess a, boolean admin, String seller) {
        return new Item(
                i.getItemId(),
                i.getTitle(),
                i.getDescription(),
                i.getCategory(),
                i.getTradeType(),
                i.getPrice(),
                i.getConditionLabel(),
                i.getArea(),
                seller == null ? "이전 회원" : seller,
                i.getStatus(),
                i.isHidden(),
                admin || accessPolicy.own(a, i) ? i.getModerationReason() : "",
                i.getContentVersion(),
                i.getRevision(),
                accessPolicy.own(a, i),
                i.getCreateDate());
    }

    private Application applicationView(MarketApplication a, ClubAccess actor, String name) {
        return new Application(
                a.getApplicationId(),
                a.getItemId(),
                name == null ? "이전 회원" : name,
                a.getMessage(),
                a.getContactHint(),
                a.getStatus(),
                a.getAcceptedVersion(),
                a.getReservationNote(),
                a.getRevision(),
                a.getApplicantProfileId().equals(id(actor)),
                a.getCreateDate());
    }

    private Report reportView(MarketReport r) {
        return new Report(
                r.getReportId(),
                r.getItemId(),
                r.getCategory(),
                r.getReason(),
                r.getStatus(),
                r.getResolution(),
                r.getReviewerName(),
                r.getRevision(),
                r.getCreateDate());
    }

    private ClubAccess access(Long clubId, String key, boolean admin, boolean manage) {
        var a = accessResolver.requireActiveMember(clubId, key);

        accessPolicy.enabled(a);

        if (admin && !accessPolicy.operate(a) || manage && !accessPolicy.manage(a)) {
            throw forbidden();
        }

        return a;
    }

    private void active(Long profileId, Long clubId) {
        var profile =
                profiles.findById(profileId).orElseThrow(() -> conflict("상대 회원의 활동 상태를 확인해주세요."));
        var member =
                members.findById(profile.getClubMemberId())
                        .orElseThrow(() -> conflict("상대 회원의 활동 상태를 확인해주세요."));

        if (!clubId.equals(member.getClubId()) || !"ACTIVE".equals(member.getMembershipStatus())) {
            throw conflict("활동 중인 회원과만 새 신청·예약을 할 수 있습니다.");
        }
    }

    private void owner(ClubAccess a, MarketItem i) {
        if (!accessPolicy.own(a, i)) {
            throw forbidden();
        }
    }

    private Long id(ClubAccess a) {
        return a.clubProfile().getClubProfileId();
    }

    private MarketItem item(Long clubId, Long id) {
        return items.findByItemIdAndClubId(id, clubId).orElseThrow(() -> missing(id));
    }

    private MarketItem lock(Long clubId, Long id) {
        return items.lock(id, clubId).orElseThrow(() -> missing(id));
    }

    private void open(MarketItem i) {
        if (i.isHidden() || !"OPEN".equals(i.getStatus())) {
            throw conflict("현재 신청·예약·수정을 할 수 없는 물품입니다.");
        }
    }

    private void selected(MarketItem i, MarketApplication a) {
        if (!"RESERVED".equals(i.getStatus())
                || !Objects.equals(i.getReservedApplicationId(), a.getApplicationId())) {
            throw conflict("현재 예약된 신청이 아닙니다.");
        }
    }

    private void touch(MarketItem i) {
        i.setRevision(i.getRevision() + 1);
    }

    private void revision(Long actual, Long input) {
        if (!Objects.equals(actual, input)) {
            throw conflict("다른 변경이 반영되었습니다. 최신 내용을 다시 확인해주세요.");
        }
    }

    private void uuid(String key) {
        try {
            if (key == null || key.length() != 36) {
                throw new IllegalArgumentException();
            }

            UUID.fromString(key);
        } catch (IllegalArgumentException e) {
            throw invalid("요청 식별자를 확인해주세요.");
        }
    }

    private void choice(String value, Set<String> allowed, String label) {
        if (value == null || !allowed.contains(value)) {
            throw invalid(label + "을 확인해주세요.");
        }
    }

    private String text(String value, int max, boolean required) {
        String v = value == null ? "" : value.trim();

        if (v.length() > max || required && v.isEmpty()) {
            throw invalid("필수 내용과 글자 수(" + max + "자)를 확인해주세요.");
        }

        return v;
    }

    private void validate(Input in) {
        if (in == null) {
            throw invalid("물품 정보를 입력해주세요.");
        }

        text(in.title(), 160, true);
        text(in.description(), 3000, true);
        text(in.conditionLabel(), 200, true);
        text(in.area(), 200, true);
        choice(in.category(), CATEGORIES, "분류");
        choice(in.tradeType(), Set.of("FREE", "SALE"), "거래 방식");

        if (in.price() == null
                || in.price() < 0
                || in.price() > 1_000_000_000L
                || "FREE".equals(in.tradeType()) && in.price() != 0
                || "SALE".equals(in.tradeType()) && in.price() == 0) {
            throw invalid("나눔은 0원, 판매는 1원부터 10억 원까지 입력해주세요.");
        }
    }

    private void fill(MarketItem i, Input in) {
        i.setTitle(in.title().trim());
        i.setDescription(in.description().trim());
        i.setCategory(in.category());
        i.setTradeType(in.tradeType());
        i.setPrice(in.price());
        i.setConditionLabel(in.conditionLabel().trim());
        i.setArea(in.area().trim());
    }

    private boolean same(MarketItem i, Input in) {
        return i.getTitle().equals(in.title().trim())
                && i.getDescription().equals(in.description().trim())
                && i.getCategory().equals(in.category())
                && i.getTradeType().equals(in.tradeType())
                && i.getPrice().equals(in.price())
                && i.getConditionLabel().equals(in.conditionLabel().trim())
                && i.getArea().equals(in.area().trim());
    }

    private void snapshot(MarketItem i, String reason) {
        versions.save(
                MarketItemVersion.builder()
                        .itemId(i.getItemId())
                        .contentVersion(i.getContentVersion())
                        .title(i.getTitle())
                        .description(i.getDescription())
                        .category(i.getCategory())
                        .tradeType(i.getTradeType())
                        .price(i.getPrice())
                        .conditionLabel(i.getConditionLabel())
                        .area(i.getArea())
                        .reason(reason)
                        .build());
    }

    private void audit(
            MarketItem i, MarketApplication a, ClubAccess actor, String action, String detail) {
        audits.save(
                MarketAudit.builder()
                        .itemId(i.getItemId())
                        .applicationId(a == null ? null : a.getApplicationId())
                        .actorProfileId(id(actor))
                        .actorName(actor.clubProfile().getDisplayName())
                        .action(action)
                        .detail(detail)
                        .contentVersion(i.getContentVersion())
                        .build());
        source(i);
    }

    private void source(MarketItem i) {
        ClubActivityContextHolder.setSource("MARKET_ITEM", i.getItemId(), null);
    }

    private void closePending(MarketItem i, ClubAccess actor, String reason) {
        for (var a :
                applications.findByItemIdAndStatusIn(
                        i.getItemId(), List.of("PENDING", "NEEDS_CONFIRMATION"))) {
            a.setStatus("NOT_SELECTED");
            a.setRevision(a.getRevision() + 1);
            audit(i, a, actor, "CLOSED", reason);

            notify(
                    i,
                    a.getApplicantProfileId(),
                    reason,
                    "closed:" + a.getApplicationId() + ":" + a.getRevision());
        }
    }

    private Map<Long, String> names(List<Long> ids) {
        return profiles.findAllById(ids.stream().distinct().toList()).stream()
                .collect(
                        Collectors.toMap(
                                ClubProfile::getClubProfileId, ClubProfile::getDisplayName));
    }

    private String name(Long id) {
        return profiles.findById(id).map(ClubProfile::getDisplayName).orElse("이전 회원");
    }

    private void notify(MarketItem i, Long recipient, String message, String key) {
        notifications.notifyClubProfile(
                recipient,
                new NotificationCommand(
                        i.getClubId(),
                        "MARKET_UPDATE",
                        "회원 장터 안내",
                        message,
                        "MARKET_ITEM",
                        i.getItemId(),
                        "/clubs/" + i.getClubId() + "/more/marketplace/" + i.getItemId(),
                        "market:" + i.getItemId() + ":" + key + ":" + recipient));
    }

    private PageRequest page(int n) {
        if (n < 0 || n > 10000) {
            throw invalid("페이지를 확인해주세요.");
        }

        return PageRequest.of(n, 20);
    }

    private SemoException.ValidationException invalid(String m) {
        return new SemoException.ValidationException(m);
    }

    private SemoException.ConflictException conflict(String m) {
        return new SemoException.ConflictException(m);
    }

    private SemoException.ForbiddenException forbidden() {
        return new SemoException.ForbiddenException("이 장터 요청을 처리할 권한이 없습니다.");
    }

    private SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("장터 기록", "id", id);
    }
}
