package semo.back.service.feature.tournament.biz;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.feature.profile.biz.RecordPersonalAchievements;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.entity.TournamentApplication;
import semo.back.service.database.pub.entity.TournamentRecord;
import semo.back.service.database.pub.entity.TournamentRosterMember;
import semo.back.service.database.pub.entity.TournamentScheduleSlot;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.TournamentApplicationRepository;
import semo.back.service.database.pub.repository.TournamentRecordRepository;
import semo.back.service.database.pub.repository.TournamentRosterMemberRepository;
import semo.back.service.database.pub.repository.TournamentScheduleSlotRepository;
import semo.back.service.feature.activity.biz.ClubActivityContextHolder;
import semo.back.service.feature.activity.biz.RecordClubActivity;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher;
import semo.back.service.feature.notification.biz.ClubNotificationPublisher.NotificationCommand;
import semo.back.service.feature.share.biz.ClubContentShareService;
import semo.back.service.feature.tournament.biz.policy.ClubTournamentPermissionService;
import semo.back.service.feature.tournament.biz.policy.ClubTournamentStatusPolicy;
import semo.back.service.feature.tournament.biz.support.ClubTournamentSupport;
import semo.back.service.feature.tournament.biz.support.ClubTournamentViewAssembler;
import semo.back.service.feature.tournament.vo.CancelTournamentRequest;
import semo.back.service.feature.tournament.vo.ClubAdminTournamentHomeResponse;
import semo.back.service.feature.tournament.vo.ClubTournamentHomeResponse;
import semo.back.service.feature.tournament.vo.ReviewTournamentApplicationRequest;
import semo.back.service.feature.tournament.vo.ReviewTournamentRecordRequest;
import semo.back.service.feature.tournament.vo.SubmitTournamentApplicationRequest;
import semo.back.service.feature.tournament.vo.TournamentDetailResponse;
import semo.back.service.feature.tournament.vo.TournamentSummaryResponse;
import semo.back.service.feature.tournament.vo.TournamentUpsertResponse;
import semo.back.service.feature.tournament.vo.UpdateTournamentApplicationOperationsRequest;
import semo.back.service.feature.tournament.vo.UpsertTournamentRequest;
import semo.back.service.feature.tournament.vo.UpsertTournamentScheduleSlotRequest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClubTournamentService {
    public static final String CONTENT_TOURNAMENT = "TOURNAMENT";

    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_APPLICATION_OPEN = "APPLICATION_OPEN";
    private static final String STATUS_ENTRY_CONFIRMED = "ENTRY_CONFIRMED";
    private static final String STATUS_ONGOING = "ONGOING";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final String STATUS_CANCELLED = "CANCELLED";

    private static final String APPROVAL_PENDING = "PENDING";
    private static final String APPROVAL_APPROVED = "APPROVED";
    private static final String APPROVAL_REJECTED = "REJECTED";

    private static final String APPLICATION_APPLIED = "APPLIED";
    private static final String APPLICATION_APPROVED = "APPROVED";
    private static final String APPLICATION_REJECTED = "REJECTED";
    private static final String APPLICATION_CANCELLED = "CANCELLED";
    private static final String APPLICATION_WAITLISTED = "WAITLISTED";

    private final TournamentRecordRepository tournamentRecordRepository;
    private final TournamentApplicationRepository tournamentApplicationRepository;
    private final TournamentRosterMemberRepository tournamentRosterMemberRepository;
    private final TournamentScheduleSlotRepository tournamentScheduleSlotRepository;
    private final ClubMemberRepository clubMemberRepository;
    private final ClubProfileRepository clubProfileRepository;
    private final ClubAccessResolver clubAccessResolver;
    private final ClubTournamentPermissionService clubTournamentPermissionService;
    private final ClubContentShareService clubContentShareService;
    private final ClubTournamentSupport clubTournamentSupport;
    private final ClubNotificationPublisher clubNotificationPublisher;
    private final TournamentFinanceLinkService tournamentFinanceLinkService;
    private final ClubTournamentStatusPolicy clubTournamentStatusPolicy;
    private final ClubTournamentViewAssembler clubTournamentViewAssembler;

    public ClubTournamentHomeResponse getTournamentHome(Long clubId, String userKey) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        List<TournamentRecord> tournaments =
                tournamentRecordRepository
                        .findByClubIdAndDeletedFalseOrderByPinnedDescStartDateAscTournamentRecordIdDesc(
                                clubId);
        List<TournamentSummaryResponse> summaries =
                clubTournamentViewAssembler.toSummaries(access, tournaments);

        List<TournamentSummaryResponse> approvedVisible =
                summaries.stream()
                        .filter(summary -> APPROVAL_APPROVED.equals(summary.approvalStatus()))
                        .toList();
        List<TournamentSummaryResponse> archived =
                approvedVisible.stream()
                        .filter(
                                summary ->
                                        clubTournamentStatusPolicy.isArchived(
                                                summary.tournamentStatus()))
                        .toList();
        List<TournamentSummaryResponse> visible =
                approvedVisible.stream()
                        .filter(
                                summary ->
                                        !clubTournamentStatusPolicy.isArchived(
                                                summary.tournamentStatus()))
                        .toList();
        List<TournamentSummaryResponse> myTournaments =
                summaries.stream()
                        .filter(summary -> summary.participating() || summary.mine())
                        .toList();
        TournamentSummaryResponse featured =
                visible.stream()
                        .filter(TournamentSummaryResponse::pinned)
                        .findFirst()
                        .orElseGet(() -> visible.stream().findFirst().orElse(null));

        return new ClubTournamentHomeResponse(
                access.club().getClubId(),
                access.club().getName(),
                access.isAdmin(),
                clubTournamentPermissionService.canCreateTournament(access),
                visible.size(),
                (int)
                        visible.stream()
                                .filter(
                                        summary ->
                                                STATUS_APPLICATION_OPEN.equals(
                                                        summary.tournamentStatus()))
                                .count(),
                (int)
                        visible.stream()
                                .filter(
                                        summary ->
                                                STATUS_ONGOING.equals(summary.tournamentStatus()))
                                .count(),
                myTournaments.size(),
                featured,
                visible,
                myTournaments,
                archived);
    }

    public ClubAdminTournamentHomeResponse getAdminTournamentHome(Long clubId, String userKey) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        boolean canReview = clubTournamentPermissionService.canReviewTournament(access);
        boolean canDelete = clubTournamentPermissionService.canDeleteTournament(access);

        requireTournamentAdminToolAccess(canReview, canDelete);

        List<TournamentRecord> tournaments =
                tournamentRecordRepository
                        .findByClubIdAndDeletedFalseOrderByPinnedDescStartDateAscTournamentRecordIdDesc(
                                clubId);
        List<TournamentSummaryResponse> summaries =
                clubTournamentViewAssembler.toSummaries(access, tournaments);

        return new ClubAdminTournamentHomeResponse(
                access.club().getClubId(),
                access.club().getName(),
                access.isAdmin(),
                canReview,
                canDelete,
                summaries.size(),
                (int)
                        summaries.stream()
                                .filter(
                                        summary ->
                                                APPROVAL_PENDING.equals(summary.approvalStatus()))
                                .count(),
                (int)
                        summaries.stream()
                                .filter(
                                        summary ->
                                                APPROVAL_APPROVED.equals(summary.approvalStatus()))
                                .count(),
                (int)
                        summaries.stream()
                                .filter(
                                        summary ->
                                                APPROVAL_REJECTED.equals(summary.approvalStatus()))
                                .count(),
                summaries);
    }

    public TournamentDetailResponse getTournamentDetail(
            Long clubId, Long tournamentRecordId, String userKey) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        TournamentRecord tournament = getTournament(clubId, tournamentRecordId);

        validateTournamentVisible(access, tournament);

        return clubTournamentViewAssembler.toDetail(access, tournament);
    }

    public List<TournamentSummaryResponse> getTournamentSummariesForDisplay(
            ClubAccessResolver.ClubAccess access, List<TournamentRecord> tournaments) {
        return clubTournamentViewAssembler.toSummaries(access, tournaments);
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    @RecordPersonalAchievements(
            value = {Metric.TOURNAMENTS, Metric.TOURNAMENT_PODIUMS, Metric.TOURNAMENT_WINS})
    public TournamentUpsertResponse createTournament(
            Long clubId, String userKey, UpsertTournamentRequest request) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);

        if (!clubTournamentPermissionService.canCreateTournament(access)) {
            throw new SemoException.ForbiddenException("대회를 생성할 권한이 없습니다.");
        }

        ClubTournamentSupport.TournamentDraft draft =
                clubTournamentSupport.toTournamentDraft(request, access);

        ClubActivityContextHolder.setDetails(
                "대회 '" + draft.title() + "'을 생성했습니다.", "대회 '" + draft.title() + "' 생성에 실패했습니다.");

        TournamentRecord saved =
                tournamentRecordRepository.save(
                        TournamentRecord.builder()
                                .clubId(clubId)
                                .authorClubProfileId(access.clubProfile().getClubProfileId())
                                .creatorMode(
                                        semo.back.service.feature.activity.biz.ClubUsageContext
                                                .currentMode())
                                .title(draft.title())
                                .summaryText(draft.summaryText())
                                .detailText(draft.detailText())
                                .tournamentStatus(
                                        clubTournamentStatusPolicy.resolveStatus(
                                                draft.applicationStartAt(),
                                                draft.applicationEndAt(),
                                                draft.startDate(),
                                                draft.endDate(),
                                                null))
                                .approvalStatus(APPROVAL_PENDING)
                                .reviewedByClubProfileId(null)
                                .reviewedAt(null)
                                .rejectionReason(null)
                                .applicationStartAt(draft.applicationStartAt())
                                .applicationEndAt(draft.applicationEndAt())
                                .startDate(draft.startDate())
                                .endDate(draft.endDate())
                                .locationLabel(draft.locationLabel())
                                .matchFormat(draft.matchFormat())
                                .teamMemberLimit(draft.teamMemberLimit())
                                .participantLimit(draft.participantLimit())
                                .feeRequired(draft.feeRequired())
                                .feeAmount(draft.feeAmount())
                                .feeCurrencyCode(draft.feeCurrencyCode())
                                .sharedToBoard(draft.postToBoard())
                                .sharedToCalendar(draft.postToCalendar())
                                .pinned(draft.pinned())
                                .cancelledAt(null)
                                .cancelReason(null)
                                .deleted(false)
                                .build());

        syncTournamentShares(saved);

        return clubTournamentViewAssembler.toUpsertResponse(saved);
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    @RecordPersonalAchievements(
            value = {Metric.TOURNAMENTS, Metric.TOURNAMENT_PODIUMS, Metric.TOURNAMENT_WINS})
    public TournamentUpsertResponse updateTournament(
            Long clubId, Long tournamentRecordId, String userKey, UpsertTournamentRequest request) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        TournamentRecord current = getTournamentForUpdate(clubId, tournamentRecordId);

        if (current.getCancelledAt() != null
                || STATUS_COMPLETED.equals(clubTournamentStatusPolicy.resolveStatus(current))) {
            throw new SemoException.ValidationException("취소되었거나 종료된 대회는 수정할 수 없습니다.");
        }

        ClubTournamentPermissionService.TournamentActionPermission permission =
                clubTournamentPermissionService.getActionPermission(
                        access, current.getAuthorClubProfileId());

        if (!permission.canEdit()) {
            throw new SemoException.ForbiddenException("대회를 수정할 권한이 없습니다.");
        }

        ClubTournamentSupport.TournamentDraft draft =
                clubTournamentSupport.toTournamentDraft(request, access);

        ClubActivityContextHolder.setDetails(
                "대회 '" + current.getTitle() + "'을 수정했습니다.",
                "대회 '" + current.getTitle() + "' 수정에 실패했습니다.");

        boolean resubmitRequired =
                APPROVAL_REJECTED.equals(current.getApprovalStatus())
                        || (APPROVAL_APPROVED.equals(current.getApprovalStatus())
                                && hasMaterialChanges(current, draft));

        TournamentRecord saved =
                tournamentRecordRepository.save(
                        TournamentRecord.builder()
                                .tournamentRecordId(current.getTournamentRecordId())
                                .clubId(current.getClubId())
                                .authorClubProfileId(current.getAuthorClubProfileId())
                                .creatorMode(current.getCreatorMode())
                                .title(draft.title())
                                .summaryText(draft.summaryText())
                                .detailText(draft.detailText())
                                .tournamentStatus(
                                        clubTournamentStatusPolicy.resolveStatus(
                                                draft.applicationStartAt(),
                                                draft.applicationEndAt(),
                                                draft.startDate(),
                                                draft.endDate(),
                                                current.getCancelledAt()))
                                .approvalStatus(
                                        resubmitRequired
                                                ? APPROVAL_PENDING
                                                : current.getApprovalStatus())
                                .reviewedByClubProfileId(
                                        resubmitRequired
                                                ? null
                                                : current.getReviewedByClubProfileId())
                                .reviewedAt(resubmitRequired ? null : current.getReviewedAt())
                                .rejectionReason(
                                        resubmitRequired ? null : current.getRejectionReason())
                                .applicationStartAt(draft.applicationStartAt())
                                .applicationEndAt(draft.applicationEndAt())
                                .startDate(draft.startDate())
                                .endDate(draft.endDate())
                                .locationLabel(draft.locationLabel())
                                .matchFormat(draft.matchFormat())
                                .teamMemberLimit(draft.teamMemberLimit())
                                .participantLimit(draft.participantLimit())
                                .feeRequired(draft.feeRequired())
                                .feeAmount(draft.feeAmount())
                                .feeCurrencyCode(draft.feeCurrencyCode())
                                .sharedToBoard(draft.postToBoard())
                                .sharedToCalendar(draft.postToCalendar())
                                .pinned(draft.pinned())
                                .cancelledAt(current.getCancelledAt())
                                .cancelReason(current.getCancelReason())
                                .deleted(false)
                                .build());

        syncTournamentShares(saved);

        return clubTournamentViewAssembler.toUpsertResponse(saved);
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    @RecordPersonalAchievements(
            value = {Metric.TOURNAMENTS, Metric.TOURNAMENT_PODIUMS, Metric.TOURNAMENT_WINS})
    public TournamentDetailResponse reviewTournament(
            Long clubId,
            Long tournamentRecordId,
            String userKey,
            ReviewTournamentRecordRequest request) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);

        if (!clubTournamentPermissionService.canReviewTournament(access)) {
            throw new SemoException.ForbiddenException("대회 승인 검토 권한이 없습니다.");
        }

        TournamentRecord current = getTournamentForUpdate(clubId, tournamentRecordId);

        if (!APPROVAL_PENDING.equals(current.getApprovalStatus())) {
            throw new SemoException.ValidationException("승인 대기 중인 대회만 검토할 수 있습니다.");
        }

        String approvalStatus =
                clubTournamentSupport.normalizeTournamentApprovalStatus(request.approvalStatus());
        String rejectionReason = clubTournamentSupport.trimToNull(request.rejectionReason());

        if (APPROVAL_REJECTED.equals(approvalStatus) && rejectionReason == null) {
            throw new SemoException.ValidationException("대회 거절 사유를 입력해야 합니다.");
        }

        ClubActivityContextHolder.setDetails(
                "대회 '" + current.getTitle() + "'을 " + approvalStatus + " 처리했습니다.",
                "대회 '" + current.getTitle() + "' 승인 검토에 실패했습니다.");

        TournamentRecord saved =
                tournamentRecordRepository.save(
                        TournamentRecord.builder()
                                .tournamentRecordId(current.getTournamentRecordId())
                                .clubId(current.getClubId())
                                .authorClubProfileId(current.getAuthorClubProfileId())
                                .creatorMode(current.getCreatorMode())
                                .title(current.getTitle())
                                .summaryText(current.getSummaryText())
                                .detailText(current.getDetailText())
                                .tournamentStatus(current.getTournamentStatus())
                                .approvalStatus(approvalStatus)
                                .reviewedByClubProfileId(access.clubProfile().getClubProfileId())
                                .reviewedAt(LocalDateTime.now())
                                .rejectionReason(
                                        APPROVAL_REJECTED.equals(approvalStatus)
                                                ? rejectionReason
                                                : null)
                                .applicationStartAt(current.getApplicationStartAt())
                                .applicationEndAt(current.getApplicationEndAt())
                                .startDate(current.getStartDate())
                                .endDate(current.getEndDate())
                                .locationLabel(current.getLocationLabel())
                                .matchFormat(current.getMatchFormat())
                                .teamMemberLimit(current.getTeamMemberLimit())
                                .participantLimit(current.getParticipantLimit())
                                .feeRequired(current.isFeeRequired())
                                .feeAmount(current.getFeeAmount())
                                .feeCurrencyCode(current.getFeeCurrencyCode())
                                .sharedToBoard(current.isSharedToBoard())
                                .sharedToCalendar(current.isSharedToCalendar())
                                .pinned(current.isPinned())
                                .cancelledAt(current.getCancelledAt())
                                .cancelReason(current.getCancelReason())
                                .deleted(current.isDeleted())
                                .build());

        syncTournamentShares(saved);

        boolean approved = APPROVAL_APPROVED.equals(approvalStatus);
        String notificationMessage =
                "'" + saved.getTitle() + "' 대회가 " + (approved ? "승인" : "반려") + "되었습니다.";

        if (!approved && rejectionReason != null) {
            notificationMessage += " · 사유: " + rejectionReason;
        }

        clubNotificationPublisher.notifyClubProfile(
                saved.getAuthorClubProfileId(),
                new NotificationCommand(
                        clubId,
                        "TOURNAMENT_REVIEW",
                        "대회 승인 검토가 완료되었습니다",
                        notificationMessage,
                        "TOURNAMENT",
                        saved.getTournamentRecordId(),
                        "/clubs/" + clubId + "/more/tournaments/" + saved.getTournamentRecordId(),
                        "tournament:" + saved.getTournamentRecordId() + ":" + approvalStatus));

        return clubTournamentViewAssembler.toDetail(access, saved);
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    @RecordPersonalAchievements(
            value = {Metric.TOURNAMENTS, Metric.TOURNAMENT_PODIUMS, Metric.TOURNAMENT_WINS})
    public TournamentDetailResponse cancelTournament(
            Long clubId, Long tournamentRecordId, String userKey, CancelTournamentRequest request) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        TournamentRecord current = getTournamentForUpdate(clubId, tournamentRecordId);
        ClubTournamentPermissionService.TournamentActionPermission permission =
                clubTournamentPermissionService.getActionPermission(
                        access, current.getAuthorClubProfileId());

        if (!permission.canCancel()) {
            throw new SemoException.ForbiddenException("대회를 취소할 권한이 없습니다.");
        }
        if (current.getCancelledAt() != null) {
            throw new SemoException.ConflictException("이미 취소된 대회입니다.");
        }
        if (STATUS_COMPLETED.equals(clubTournamentStatusPolicy.resolveStatus(current))) {
            throw new SemoException.ValidationException("이미 종료된 대회는 취소할 수 없습니다.");
        }

        String cancelReason =
                clubTournamentSupport.trimToNull(request == null ? null : request.cancelReason());

        if (cancelReason == null) {
            throw new SemoException.ValidationException("대회 취소 사유를 입력해야 합니다.");
        }

        ClubActivityContextHolder.setDetails(
                "대회 '" + current.getTitle() + "'을 조기 취소했습니다.",
                "대회 '" + current.getTitle() + "' 취소에 실패했습니다.");

        TournamentRecord saved =
                tournamentRecordRepository.save(
                        TournamentRecord.builder()
                                .tournamentRecordId(current.getTournamentRecordId())
                                .clubId(current.getClubId())
                                .authorClubProfileId(current.getAuthorClubProfileId())
                                .creatorMode(current.getCreatorMode())
                                .title(current.getTitle())
                                .summaryText(current.getSummaryText())
                                .detailText(current.getDetailText())
                                .tournamentStatus(STATUS_CANCELLED)
                                .approvalStatus(current.getApprovalStatus())
                                .reviewedByClubProfileId(current.getReviewedByClubProfileId())
                                .reviewedAt(current.getReviewedAt())
                                .rejectionReason(current.getRejectionReason())
                                .applicationStartAt(current.getApplicationStartAt())
                                .applicationEndAt(current.getApplicationEndAt())
                                .startDate(current.getStartDate())
                                .endDate(current.getEndDate())
                                .locationLabel(current.getLocationLabel())
                                .matchFormat(current.getMatchFormat())
                                .teamMemberLimit(current.getTeamMemberLimit())
                                .participantLimit(current.getParticipantLimit())
                                .feeRequired(current.isFeeRequired())
                                .feeAmount(current.getFeeAmount())
                                .feeCurrencyCode(current.getFeeCurrencyCode())
                                .sharedToBoard(current.isSharedToBoard())
                                .sharedToCalendar(current.isSharedToCalendar())
                                .pinned(current.isPinned())
                                .cancelledAt(LocalDateTime.now())
                                .cancelReason(cancelReason)
                                .deleted(false)
                                .build());

        syncTournamentShares(saved);

        List<TournamentApplication> applications =
                tournamentApplicationRepository
                        .findByTournamentRecordIdOrderByCreateDateAscTournamentApplicationIdAsc(
                                tournamentRecordId);

        applications.forEach(tournamentFinanceLinkService::waivePendingTournamentFee);
        applications.stream()
                .filter(
                        application ->
                                clubTournamentStatusPolicy.isActiveApplicationStatus(
                                        application.getApplicationStatus()))
                .forEach(
                        application ->
                                clubNotificationPublisher.notifyClubProfile(
                                        application.getClubProfileId(),
                                        new NotificationCommand(
                                                clubId,
                                                "TOURNAMENT_CANCELLED",
                                                "대회가 취소되었습니다",
                                                "'"
                                                        + saved.getTitle()
                                                        + "' 대회가 취소되었습니다. · 사유: "
                                                        + cancelReason,
                                                "TOURNAMENT",
                                                saved.getTournamentRecordId(),
                                                "/clubs/"
                                                        + clubId
                                                        + "/more/tournaments/"
                                                        + saved.getTournamentRecordId(),
                                                "tournament:"
                                                        + saved.getTournamentRecordId()
                                                        + ":cancelled:"
                                                        + application
                                                                .getTournamentApplicationId())));

        return clubTournamentViewAssembler.toDetail(access, saved);
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    @RecordPersonalAchievements(
            value = {Metric.TOURNAMENTS, Metric.TOURNAMENT_PODIUMS, Metric.TOURNAMENT_WINS})
    public void deleteTournament(Long clubId, Long tournamentRecordId, String userKey) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);

        if (!clubTournamentPermissionService.canDeleteTournament(access)) {
            throw new SemoException.ForbiddenException("대회를 삭제할 권한이 없습니다.");
        }

        TournamentRecord current = getTournament(clubId, tournamentRecordId);

        ClubActivityContextHolder.setDetails(
                "대회 '" + current.getTitle() + "'을 삭제했습니다.",
                "대회 '" + current.getTitle() + "' 삭제에 실패했습니다.");

        clubContentShareService.removeAllShares(clubId, CONTENT_TOURNAMENT, tournamentRecordId);
        tournamentRecordRepository.save(
                TournamentRecord.builder()
                        .tournamentRecordId(current.getTournamentRecordId())
                        .clubId(current.getClubId())
                        .authorClubProfileId(current.getAuthorClubProfileId())
                        .creatorMode(current.getCreatorMode())
                        .title(current.getTitle())
                        .summaryText(current.getSummaryText())
                        .detailText(current.getDetailText())
                        .tournamentStatus(current.getTournamentStatus())
                        .approvalStatus(current.getApprovalStatus())
                        .reviewedByClubProfileId(current.getReviewedByClubProfileId())
                        .reviewedAt(current.getReviewedAt())
                        .rejectionReason(current.getRejectionReason())
                        .applicationStartAt(current.getApplicationStartAt())
                        .applicationEndAt(current.getApplicationEndAt())
                        .startDate(current.getStartDate())
                        .endDate(current.getEndDate())
                        .locationLabel(current.getLocationLabel())
                        .matchFormat(current.getMatchFormat())
                        .teamMemberLimit(current.getTeamMemberLimit())
                        .participantLimit(current.getParticipantLimit())
                        .feeRequired(current.isFeeRequired())
                        .feeAmount(current.getFeeAmount())
                        .feeCurrencyCode(current.getFeeCurrencyCode())
                        .sharedToBoard(false)
                        .sharedToCalendar(false)
                        .pinned(false)
                        .cancelledAt(current.getCancelledAt())
                        .cancelReason(current.getCancelReason())
                        .deleted(true)
                        .build());
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    @RecordPersonalAchievements(
            value = {Metric.TOURNAMENTS, Metric.TOURNAMENT_PODIUMS, Metric.TOURNAMENT_WINS})
    public TournamentDetailResponse applyToTournament(
            Long clubId,
            Long tournamentRecordId,
            String userKey,
            SubmitTournamentApplicationRequest request) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        TournamentRecord tournament = getTournamentForUpdate(clubId, tournamentRecordId);

        validateTournamentVisible(access, tournament);
        if (!clubTournamentStatusPolicy.isApproved(tournament)) {
            throw new SemoException.ValidationException("아직 승인되지 않은 대회입니다.");
        }
        if (!clubTournamentStatusPolicy.isApplicationOpen(tournament)) {
            throw new SemoException.ValidationException("현재 참가 신청을 받을 수 없습니다.");
        }

        List<TournamentApplication> applications =
                tournamentApplicationRepository
                        .findByTournamentRecordIdOrderByCreateDateAscTournamentApplicationIdAsc(
                                tournamentRecordId);
        TournamentApplication current =
                tournamentApplicationRepository
                        .findByTournamentRecordIdAndClubProfileId(
                                tournamentRecordId, access.clubProfile().getClubProfileId())
                        .orElse(null);

        if (current != null
                && clubTournamentStatusPolicy.isActiveApplicationStatus(
                        current.getApplicationStatus())) {
            throw new SemoException.ValidationException("이미 참가 신청한 대회입니다.");
        }

        RosterDraft rosterDraft =
                validateRosterDraft(access, tournament, current, applications, request);
        boolean capacityFull = isCapacityFull(tournament, applications, current);
        String applicationStatus = capacityFull ? APPLICATION_WAITLISTED : APPLICATION_APPLIED;
        Integer waitlistPosition = capacityFull ? nextWaitlistPosition(applications) : null;
        String activityLabel = capacityFull ? "대기 명단에 등록했습니다." : "참가 신청했습니다.";

        ClubActivityContextHolder.setDetails(
                "대회 '" + tournament.getTitle() + "' " + activityLabel,
                "대회 '" + tournament.getTitle() + "' 참가 신청에 실패했습니다.");

        String applicationNote =
                clubTournamentSupport.trimToNull(
                        request == null ? null : request.applicationNote());
        TournamentApplication saved;

        if (current == null) {
            saved =
                    tournamentApplicationRepository.save(
                            TournamentApplication.builder()
                                    .tournamentRecordId(tournamentRecordId)
                                    .clubProfileId(access.clubProfile().getClubProfileId())
                                    .applicationStatus(applicationStatus)
                                    .applicationNote(applicationNote)
                                    .teamName(rosterDraft.teamName())
                                    .waitlistPosition(waitlistPosition)
                                    .reviewedByClubProfileId(null)
                                    .reviewedAt(null)
                                    .build());
        } else {
            current.markApplied(
                    applicationStatus, applicationNote, rosterDraft.teamName(), waitlistPosition);
            saved = tournamentApplicationRepository.save(current);
        }

        replaceRoster(saved, rosterDraft.clubProfileIds());

        return clubTournamentViewAssembler.toDetail(access, tournament);
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    @RecordPersonalAchievements(
            value = {Metric.TOURNAMENTS, Metric.TOURNAMENT_PODIUMS, Metric.TOURNAMENT_WINS})
    public TournamentDetailResponse cancelMyApplication(
            Long clubId, Long tournamentRecordId, String userKey) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        TournamentRecord tournament = getTournamentForUpdate(clubId, tournamentRecordId);

        validateTournamentVisible(access, tournament);

        TournamentApplication current =
                tournamentApplicationRepository
                        .findByTournamentRecordIdAndClubProfileId(
                                tournamentRecordId, access.clubProfile().getClubProfileId())
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "TournamentApplication",
                                                "tournamentRecordId",
                                                tournamentRecordId));

        if (!clubTournamentStatusPolicy.isActiveApplicationStatus(current.getApplicationStatus())) {
            throw new SemoException.ValidationException("취소할 수 있는 참가 신청이 없습니다.");
        }

        ClubActivityContextHolder.setDetails(
                "대회 '" + tournament.getTitle() + "' 참가 신청을 취소했습니다.",
                "대회 '" + tournament.getTitle() + "' 참가 신청 취소에 실패했습니다.");

        current.review(
                APPLICATION_CANCELLED,
                access.clubProfile().getClubProfileId(),
                LocalDateTime.now());
        tournamentApplicationRepository.save(current);
        tournamentFinanceLinkService.waivePendingTournamentFee(current);
        promoteWaitlist(tournament, access.clubProfile().getClubProfileId());

        return clubTournamentViewAssembler.toDetail(access, tournament);
    }

    /**
     * 대회 참가 신청을 검토하고 승인 시 참가비 원장을 연결한다.
     *
     * 처리 규칙: 대회·신청 잠금 아래 검토 권한과 상태를 확인하며 승인 요청도 정원이 차면 대기로 전환한다.
     *
     * 주의: 반려 시 미납 참가비를 면제하고 남은 자리의 대기 신청을 다시 검토 대상으로 올린다.
     */
    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    @RecordPersonalAchievements(
            value = {Metric.TOURNAMENTS, Metric.TOURNAMENT_PODIUMS, Metric.TOURNAMENT_WINS})
    public TournamentDetailResponse reviewApplication(
            Long clubId,
            Long tournamentRecordId,
            Long tournamentApplicationId,
            String userKey,
            ReviewTournamentApplicationRequest request) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        TournamentRecord tournament = getTournamentForUpdate(clubId, tournamentRecordId);

        validateTournamentVisible(access, tournament);
        if (!canManageApplications(access, tournament)) {
            throw new SemoException.ForbiddenException("참가 신청을 검토할 권한이 없습니다.");
        }
        if (!clubTournamentStatusPolicy.isApproved(tournament)) {
            throw new SemoException.ValidationException("승인된 대회만 참가 신청을 검토할 수 있습니다.");
        }

        TournamentApplication current =
                tournamentApplicationRepository
                        .findForUpdate(tournamentRecordId, tournamentApplicationId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "TournamentApplication",
                                                "tournamentApplicationId",
                                                tournamentApplicationId));
        String nextStatus =
                clubTournamentSupport.normalizeApplicationReviewStatus(request.applicationStatus());

        if (!Set.of(APPLICATION_APPLIED, APPLICATION_WAITLISTED)
                .contains(current.getApplicationStatus())) {
            throw new SemoException.ValidationException("검토 대기 중인 참가 신청만 처리할 수 있습니다.");
        }

        if (APPLICATION_APPROVED.equals(nextStatus)) {
            List<TournamentApplication> applications =
                    tournamentApplicationRepository
                            .findByTournamentRecordIdOrderByCreateDateAscTournamentApplicationIdAsc(
                                    tournamentRecordId);

            if (isCapacityFull(tournament, applications, current)) {
                nextStatus = APPLICATION_WAITLISTED;
            }
        }

        ClubActivityContextHolder.setDetails(
                "대회 '" + tournament.getTitle() + "' 참가 신청을 " + nextStatus + " 처리했습니다.",
                "대회 '" + tournament.getTitle() + "' 참가 신청 검토에 실패했습니다.");

        current.review(nextStatus, access.clubProfile().getClubProfileId(), LocalDateTime.now());

        if (APPLICATION_WAITLISTED.equals(nextStatus)) {
            current.updateWaitlistPosition(
                    nextWaitlistPosition(
                            tournamentApplicationRepository
                                    .findByTournamentRecordIdOrderByCreateDateAscTournamentApplicationIdAsc(
                                            tournamentRecordId)));
        }

        tournamentApplicationRepository.save(current);

        if (APPLICATION_APPROVED.equals(nextStatus)) {
            Long financePaymentId =
                    tournamentFinanceLinkService.ensureTournamentFeePayment(
                            tournament, current, access.clubProfile().getClubProfileId());

            current.linkFinancePayment(financePaymentId);
            tournamentApplicationRepository.save(current);
        } else if (APPLICATION_REJECTED.equals(nextStatus)) {
            tournamentFinanceLinkService.waivePendingTournamentFee(current);
            promoteWaitlist(tournament, access.clubProfile().getClubProfileId());
        }

        String reviewNote = clubTournamentSupport.trimToNull(request.reviewNote());
        String resultLabel =
                switch (nextStatus) {
                    case APPLICATION_APPROVED -> "승인";
                    case APPLICATION_WAITLISTED -> "대기 전환";
                    default -> "반려";
                };
        String notificationMessage =
                "'" + tournament.getTitle() + "' 참가 신청이 " + resultLabel + "되었습니다.";

        if (reviewNote != null) {
            notificationMessage += " · " + reviewNote;
        }

        clubNotificationPublisher.notifyClubProfile(
                current.getClubProfileId(),
                new NotificationCommand(
                        clubId,
                        "TOURNAMENT_APPLICATION_REVIEW",
                        "대회 참가 신청 결과가 도착했습니다",
                        notificationMessage,
                        "TOURNAMENT_APPLICATION",
                        current.getTournamentApplicationId(),
                        "/clubs/" + clubId + "/more/tournaments/" + tournamentRecordId,
                        "tournament-application:"
                                + current.getTournamentApplicationId()
                                + ":"
                                + nextStatus));

        return clubTournamentViewAssembler.toDetail(access, tournament);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    public TournamentDetailResponse createScheduleSlot(
            Long clubId,
            Long tournamentRecordId,
            String userKey,
            UpsertTournamentScheduleSlotRequest request) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        TournamentRecord tournament = getTournament(clubId, tournamentRecordId);

        requireApplicationManager(access, tournament);

        ScheduleSlotDraft draft = validateScheduleSlot(tournament, request);

        ClubActivityContextHolder.setDetails(
                "대회 '" + tournament.getTitle() + "'에 '" + draft.title() + "' 일정을 추가했습니다.",
                "대회 일정 추가에 실패했습니다.");

        tournamentScheduleSlotRepository.save(
                TournamentScheduleSlot.builder()
                        .tournamentRecordId(tournamentRecordId)
                        .title(draft.title())
                        .courtLabel(draft.courtLabel())
                        .startAt(draft.startAt())
                        .endAt(draft.endAt())
                        .note(draft.note())
                        .createdByClubProfileId(access.clubProfile().getClubProfileId())
                        .build());

        return clubTournamentViewAssembler.toDetail(access, tournament);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    public TournamentDetailResponse updateScheduleSlot(
            Long clubId,
            Long tournamentRecordId,
            Long scheduleSlotId,
            String userKey,
            UpsertTournamentScheduleSlotRequest request) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        TournamentRecord tournament = getTournament(clubId, tournamentRecordId);

        requireApplicationManager(access, tournament);

        TournamentScheduleSlot current =
                tournamentScheduleSlotRepository
                        .findForUpdate(tournamentRecordId, scheduleSlotId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "TournamentScheduleSlot",
                                                "tournamentScheduleSlotId",
                                                scheduleSlotId));
        ScheduleSlotDraft draft = validateScheduleSlot(tournament, request);

        ClubActivityContextHolder.setDetails(
                "대회 '" + tournament.getTitle() + "'의 '" + current.getTitle() + "' 일정을 수정했습니다.",
                "대회 일정 수정에 실패했습니다.");

        current.update(
                draft.title(), draft.courtLabel(), draft.startAt(), draft.endAt(), draft.note());
        tournamentScheduleSlotRepository.save(current);

        return clubTournamentViewAssembler.toDetail(access, tournament);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    public TournamentDetailResponse deleteScheduleSlot(
            Long clubId, Long tournamentRecordId, Long scheduleSlotId, String userKey) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        TournamentRecord tournament = getTournament(clubId, tournamentRecordId);

        requireApplicationManager(access, tournament);

        TournamentScheduleSlot current =
                tournamentScheduleSlotRepository
                        .findForUpdate(tournamentRecordId, scheduleSlotId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "TournamentScheduleSlot",
                                                "tournamentScheduleSlotId",
                                                scheduleSlotId));

        ClubActivityContextHolder.setDetails(
                "대회 '" + tournament.getTitle() + "'의 '" + current.getTitle() + "' 일정을 삭제했습니다.",
                "대회 일정 삭제에 실패했습니다.");

        tournamentScheduleSlotRepository.delete(current);

        return clubTournamentViewAssembler.toDetail(access, tournament);
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED,
            transactionManager = "pubTransactionManager",
            propagation = Propagation.REQUIRES_NEW)
    @RecordClubActivity(subject = "대회관리")
    @RecordPersonalAchievements(
            value = {Metric.TOURNAMENTS, Metric.TOURNAMENT_PODIUMS, Metric.TOURNAMENT_WINS})
    public TournamentDetailResponse updateApplicationOperations(
            Long clubId,
            Long tournamentRecordId,
            Long tournamentApplicationId,
            String userKey,
            UpdateTournamentApplicationOperationsRequest request) {
        requireTournamentFeature(clubId);

        ClubAccessResolver.ClubAccess access =
                clubAccessResolver.requireActiveMember(clubId, userKey);
        TournamentRecord tournament = getTournament(clubId, tournamentRecordId);

        requireApplicationManager(access, tournament);

        TournamentApplication current =
                tournamentApplicationRepository
                        .findForUpdate(tournamentRecordId, tournamentApplicationId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "TournamentApplication",
                                                "tournamentApplicationId",
                                                tournamentApplicationId));

        if (!APPLICATION_APPROVED.equals(current.getApplicationStatus())) {
            throw new SemoException.ValidationException("승인된 참가자만 체크인과 결과를 기록할 수 있습니다.");
        }
        if (request == null) {
            throw new SemoException.ValidationException("참가자 운영 정보가 비어 있습니다.");
        }

        LocalDateTime checkedInAt = current.getCheckedInAt();
        Long checkedInByClubProfileId = current.getCheckedInByClubProfileId();

        if (Boolean.TRUE.equals(request.checkedIn()) && checkedInAt == null) {
            checkedInAt = LocalDateTime.now();
            checkedInByClubProfileId = access.clubProfile().getClubProfileId();
        } else if (Boolean.FALSE.equals(request.checkedIn())) {
            checkedInAt = null;
            checkedInByClubProfileId = null;
        }

        ClubActivityContextHolder.setDetails(
                "대회 '" + tournament.getTitle() + "' 참가자의 체크인·결과를 저장했습니다.",
                "대회 참가자 운영 정보 저장에 실패했습니다.");

        current.updateOperations(
                checkedInAt,
                checkedInByClubProfileId,
                request.placement(),
                clubTournamentSupport.trimToNull(request.resultNote()));
        tournamentApplicationRepository.save(current);

        return clubTournamentViewAssembler.toDetail(access, tournament);
    }

    private RosterDraft validateRosterDraft(
            ClubAccessResolver.ClubAccess access,
            TournamentRecord tournament,
            TournamentApplication current,
            List<TournamentApplication> applications,
            SubmitTournamentApplicationRequest request) {
        Long applicantClubProfileId = access.clubProfile().getClubProfileId();
        List<Long> requestedIds =
                request == null || request.rosterClubProfileIds() == null
                        ? new ArrayList<>()
                        : new ArrayList<>(request.rosterClubProfileIds());

        requestedIds.removeIf(Objects::isNull);
        requestedIds.add(0, applicantClubProfileId);

        List<Long> clubProfileIds = requestedIds.stream().distinct().toList();
        String teamName =
                clubTournamentSupport.trimToNull(request == null ? null : request.teamName());

        switch (tournament.getMatchFormat()) {
            case "SINGLE" -> {
                if (clubProfileIds.size() != 1) {
                    throw new SemoException.ValidationException("개인전에는 신청자 본인만 등록할 수 있습니다.");
                }

                teamName = null;
            }
            case "DOUBLE" -> {
                if (clubProfileIds.size() != 2) {
                    throw new SemoException.ValidationException("복식은 신청자를 포함해 정확히 2명을 선택해야 합니다.");
                }
                if (teamName == null) {
                    throw new SemoException.ValidationException("복식 팀 이름을 입력해야 합니다.");
                }
            }
            case "TEAM" -> {
                int limit =
                        tournament.getTeamMemberLimit() == null
                                ? 3
                                : tournament.getTeamMemberLimit();

                if (clubProfileIds.size() < 3 || clubProfileIds.size() > limit) {
                    throw new SemoException.ValidationException(
                            "단체전은 신청자를 포함해 3명 이상 " + limit + "명 이하로 구성해야 합니다.");
                }
                if (teamName == null) {
                    throw new SemoException.ValidationException("단체전 팀 이름을 입력해야 합니다.");
                }
            }
            default -> throw new SemoException.ValidationException("지원하지 않는 경기 형식입니다.");
        }

        List<ClubProfile> selectedProfiles = clubProfileRepository.findAllById(clubProfileIds);
        Set<Long> activeClubMemberIds =
                clubMemberRepository
                        .findByClubIdAndMembershipStatusOrderByJoinedAtAscClubMemberIdAsc(
                                access.club().getClubId(), "ACTIVE")
                        .stream()
                        .map(ClubMember::getClubMemberId)
                        .collect(Collectors.toSet());
        boolean invalidMember =
                selectedProfiles.size() != clubProfileIds.size()
                        || selectedProfiles.stream()
                                .anyMatch(
                                        profile ->
                                                !activeClubMemberIds.contains(
                                                        profile.getClubMemberId()));

        if (invalidMember) {
            throw new SemoException.ValidationException("현재 클럽의 활성 멤버만 로스터에 등록할 수 있습니다.");
        }

        Set<Long> conflictingProfileIds =
                findConflictingRosterProfileIds(current, applications, clubProfileIds);

        if (!conflictingProfileIds.isEmpty()) {
            String names =
                    selectedProfiles.stream()
                            .filter(
                                    profile ->
                                            conflictingProfileIds.contains(
                                                    profile.getClubProfileId()))
                            .map(ClubProfile::getDisplayName)
                            .sorted()
                            .collect(Collectors.joining(", "));

            throw new SemoException.ValidationException("이미 다른 참가 신청에 포함된 멤버가 있습니다: " + names);
        }

        return new RosterDraft(teamName, clubProfileIds);
    }

    private Set<Long> findConflictingRosterProfileIds(
            TournamentApplication current,
            List<TournamentApplication> applications,
            List<Long> requestedProfileIds) {
        List<TournamentApplication> otherActiveApplications =
                applications.stream()
                        .filter(
                                application ->
                                        current == null
                                                || !application
                                                        .getTournamentApplicationId()
                                                        .equals(
                                                                current
                                                                        .getTournamentApplicationId()))
                        .filter(
                                application ->
                                        clubTournamentStatusPolicy.isActiveApplicationStatus(
                                                application.getApplicationStatus()))
                        .toList();
        Set<Long> occupiedProfileIds =
                otherActiveApplications.stream()
                        .map(TournamentApplication::getClubProfileId)
                        .collect(Collectors.toSet());
        List<Long> otherApplicationIds =
                otherActiveApplications.stream()
                        .map(TournamentApplication::getTournamentApplicationId)
                        .toList();

        if (!otherApplicationIds.isEmpty()) {
            tournamentRosterMemberRepository
                    .findByTournamentApplicationIdInOrderBySortOrderAscTournamentRosterMemberIdAsc(
                            otherApplicationIds)
                    .forEach(member -> occupiedProfileIds.add(member.getClubProfileId()));
        }

        return requestedProfileIds.stream()
                .filter(occupiedProfileIds::contains)
                .collect(Collectors.toSet());
    }

    private void replaceRoster(TournamentApplication application, List<Long> clubProfileIds) {
        tournamentRosterMemberRepository.deleteByTournamentApplicationId(
                application.getTournamentApplicationId());

        List<TournamentRosterMember> rosterMembers = new ArrayList<>();

        for (int index = 0; index < clubProfileIds.size(); index++) {
            rosterMembers.add(
                    TournamentRosterMember.builder()
                            .tournamentApplicationId(application.getTournamentApplicationId())
                            .clubProfileId(clubProfileIds.get(index))
                            .rosterRoleCode(index == 0 ? "CAPTAIN" : "MEMBER")
                            .sortOrder(index)
                            .build());
        }

        tournamentRosterMemberRepository.saveAll(rosterMembers);
    }

    private boolean isCapacityFull(
            TournamentRecord tournament,
            List<TournamentApplication> applications,
            TournamentApplication excluded) {
        if (tournament.getParticipantLimit() == null) {
            return false;
        }

        long occupiedCount =
                applications.stream()
                        .filter(
                                application ->
                                        excluded == null
                                                || !application
                                                        .getTournamentApplicationId()
                                                        .equals(
                                                                excluded
                                                                        .getTournamentApplicationId()))
                        .filter(
                                application ->
                                        Set.of(APPLICATION_APPLIED, APPLICATION_APPROVED)
                                                .contains(application.getApplicationStatus()))
                        .count();

        return occupiedCount >= tournament.getParticipantLimit();
    }

    private int nextWaitlistPosition(List<TournamentApplication> applications) {
        return applications.stream()
                        .filter(
                                application ->
                                        APPLICATION_WAITLISTED.equals(
                                                application.getApplicationStatus()))
                        .map(TournamentApplication::getWaitlistPosition)
                        .filter(Objects::nonNull)
                        .max(Integer::compareTo)
                        .orElse(0)
                + 1;
    }

    /**
     * 대회의 빈자리에 맞춰 대기 신청을 검토 가능한 접수 상태로 전환한다.
     *
     * 처리 규칙: 접수·승인 신청을 점유 인원으로 계산하고 대기 순번·신청 ID 순서로 승급한 뒤 남은 대기 순번을 정리한다.
     *
     * 주의: 일정 참석의 자동 확정과 달리 대회는 APPLIED로 이동하므로 참가 승인 검토가 여전히 필요하다.
     */
    private void promoteWaitlist(TournamentRecord tournament, Long actorClubProfileId) {
        List<TournamentApplication> applications =
                tournamentApplicationRepository
                        .findByTournamentRecordIdOrderByCreateDateAscTournamentApplicationIdAsc(
                                tournament.getTournamentRecordId());
        long occupiedCount =
                applications.stream()
                        .filter(
                                application ->
                                        Set.of(APPLICATION_APPLIED, APPLICATION_APPROVED)
                                                .contains(application.getApplicationStatus()))
                        .count();
        long availableCount =
                tournament.getParticipantLimit() == null
                        ? Long.MAX_VALUE
                        : Math.max(0, tournament.getParticipantLimit() - occupiedCount);
        List<TournamentApplication> waitlisted =
                applications.stream()
                        .filter(
                                application ->
                                        APPLICATION_WAITLISTED.equals(
                                                application.getApplicationStatus()))
                        .sorted(
                                (left, right) -> {
                                    int leftPosition =
                                            left.getWaitlistPosition() == null
                                                    ? Integer.MAX_VALUE
                                                    : left.getWaitlistPosition();
                                    int rightPosition =
                                            right.getWaitlistPosition() == null
                                                    ? Integer.MAX_VALUE
                                                    : right.getWaitlistPosition();
                                    int positionComparison =
                                            Integer.compare(leftPosition, rightPosition);

                                    if (positionComparison != 0) {
                                        return positionComparison;
                                    }

                                    return Long.compare(
                                            left.getTournamentApplicationId(),
                                            right.getTournamentApplicationId());
                                })
                        .toList();
        int nextPosition = 1;

        for (TournamentApplication application : waitlisted) {
            if (availableCount > 0) {
                application.markApplied(
                        APPLICATION_APPLIED,
                        application.getApplicationNote(),
                        application.getTeamName(),
                        null);
                tournamentApplicationRepository.save(application);
                clubNotificationPublisher.notifyClubProfile(
                        application.getClubProfileId(),
                        new NotificationCommand(
                                tournament.getClubId(),
                                "TOURNAMENT_WAITLIST_PROMOTED",
                                "대회 참가 신청이 접수되었습니다",
                                "'"
                                        + tournament.getTitle()
                                        + "' 대기 순번이 해제되어 참가 신청 검토 대상으로 전환되었습니다.",
                                "TOURNAMENT_APPLICATION",
                                application.getTournamentApplicationId(),
                                "/clubs/"
                                        + tournament.getClubId()
                                        + "/more/tournaments/"
                                        + tournament.getTournamentRecordId(),
                                "tournament-waitlist-promoted:"
                                        + application.getTournamentApplicationId()
                                        + ":"
                                        + actorClubProfileId));
                availableCount--;
            } else {
                application.updateWaitlistPosition(nextPosition++);
                tournamentApplicationRepository.save(application);
            }
        }
    }

    private void requireApplicationManager(
            ClubAccessResolver.ClubAccess access, TournamentRecord tournament) {
        validateTournamentVisible(access, tournament);
        if (!canManageApplications(access, tournament)) {
            throw new SemoException.ForbiddenException("대회 참가자와 일정을 운영할 권한이 없습니다.");
        }
    }

    private ScheduleSlotDraft validateScheduleSlot(
            TournamentRecord tournament, UpsertTournamentScheduleSlotRequest request) {
        if (request == null) {
            throw new SemoException.ValidationException("대회 일정 요청이 비어 있습니다.");
        }

        String title = clubTournamentSupport.trimToNull(request.title());

        if (title == null) {
            throw new SemoException.ValidationException("대회 일정 제목을 입력해야 합니다.");
        }

        LocalDateTime startAt = clubTournamentSupport.parseDateTime(request.startAt());
        LocalDateTime endAt = clubTournamentSupport.parseDateTime(request.endAt());

        if (!endAt.isAfter(startAt)) {
            throw new SemoException.ValidationException("대회 일정 종료 시각은 시작 시각 이후여야 합니다.");
        }

        LocalDateTime tournamentStartAt = tournament.getStartDate().atStartOfDay();
        LocalDateTime tournamentEndAt = tournament.getEndDate().plusDays(1).atStartOfDay();

        if (startAt.isBefore(tournamentStartAt) || endAt.isAfter(tournamentEndAt)) {
            throw new SemoException.ValidationException("대회 일정은 대회 기간 안에서만 등록할 수 있습니다.");
        }

        return new ScheduleSlotDraft(
                title,
                clubTournamentSupport.trimToNull(request.courtLabel()),
                startAt,
                endAt,
                clubTournamentSupport.trimToNull(request.note()));
    }

    private void syncTournamentShares(TournamentRecord tournament) {
        boolean visible =
                clubTournamentStatusPolicy.isApproved(tournament) && !tournament.isDeleted();

        clubContentShareService.syncBoardShare(
                tournament.getClubId(),
                CONTENT_TOURNAMENT,
                tournament.getTournamentRecordId(),
                visible && tournament.isSharedToBoard());
        clubContentShareService.syncCalendarShare(
                tournament.getClubId(),
                CONTENT_TOURNAMENT,
                tournament.getTournamentRecordId(),
                visible && tournament.isSharedToCalendar());
    }

    private TournamentRecord getTournament(Long clubId, Long tournamentRecordId) {
        return tournamentRecordRepository
                .findByTournamentRecordIdAndClubIdAndDeletedFalse(tournamentRecordId, clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "TournamentRecord",
                                        "tournamentRecordId",
                                        tournamentRecordId));
    }

    private TournamentRecord getTournamentForUpdate(Long clubId, Long tournamentRecordId) {
        return tournamentRecordRepository
                .findForUpdate(tournamentRecordId, clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "TournamentRecord",
                                        "tournamentRecordId",
                                        tournamentRecordId));
    }

    private boolean hasMaterialChanges(
            TournamentRecord current, ClubTournamentSupport.TournamentDraft draft) {
        return !Objects.equals(current.getTitle(), draft.title())
                || !Objects.equals(current.getSummaryText(), draft.summaryText())
                || !Objects.equals(current.getDetailText(), draft.detailText())
                || !Objects.equals(current.getApplicationStartAt(), draft.applicationStartAt())
                || !Objects.equals(current.getApplicationEndAt(), draft.applicationEndAt())
                || !Objects.equals(current.getStartDate(), draft.startDate())
                || !Objects.equals(current.getEndDate(), draft.endDate())
                || !Objects.equals(current.getLocationLabel(), draft.locationLabel())
                || !Objects.equals(current.getMatchFormat(), draft.matchFormat())
                || !Objects.equals(current.getTeamMemberLimit(), draft.teamMemberLimit())
                || !Objects.equals(current.getParticipantLimit(), draft.participantLimit())
                || current.isFeeRequired() != draft.feeRequired()
                || !Objects.equals(current.getFeeAmount(), draft.feeAmount())
                || !Objects.equals(current.getFeeCurrencyCode(), draft.feeCurrencyCode());
    }

    private void requireTournamentFeature(Long clubId) {
        if (!clubTournamentPermissionService.isTournamentEnabled(clubId)) {
            throw new SemoException.ValidationException("대회 기능이 활성화되지 않았습니다.");
        }
    }

    private void requireTournamentAdminToolAccess(boolean canReview, boolean canDelete) {
        if (!canReview && !canDelete) {
            throw new SemoException.ForbiddenException("대회 운영 도구에 접근할 권한이 없습니다.");
        }
    }

    private void validateTournamentVisible(
            ClubAccessResolver.ClubAccess access, TournamentRecord tournament) {
        if (!clubTournamentStatusPolicy.canView(access, tournament)) {
            throw new SemoException.ForbiddenException("해당 대회를 조회할 수 없습니다.");
        }
    }

    private boolean canManageApplications(
            ClubAccessResolver.ClubAccess access, TournamentRecord tournament) {
        return access.isAdmin()
                || access.clubProfile()
                        .getClubProfileId()
                        .equals(tournament.getAuthorClubProfileId());
    }

    private record RosterDraft(String teamName, List<Long> clubProfileIds) {}

    private record ScheduleSlotDraft(
            String title,
            String courtLabel,
            LocalDateTime startAt,
            LocalDateTime endAt,
            String note) {}
}
