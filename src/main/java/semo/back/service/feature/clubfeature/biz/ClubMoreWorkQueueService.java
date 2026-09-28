package semo.back.service.feature.clubfeature.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import semo.back.service.database.pub.repository.BracketRecordRepository;
import semo.back.service.database.pub.repository.ClubEventParticipantRepository;
import semo.back.service.database.pub.repository.ClubFeedbackRepository;
import semo.back.service.database.pub.repository.ClubJoinRequestRepository;
import semo.back.service.database.pub.repository.ClubHandoverNoteRepository;
import semo.back.service.database.pub.repository.ClubTermCarryoverItemRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteRepository;
import semo.back.service.database.pub.repository.DecisionRecordRepository;
import semo.back.service.database.pub.repository.FinancePaymentRepository;
import semo.back.service.database.pub.repository.FinanceRequestRepository;
import semo.back.service.database.pub.repository.TodoItemApplicationRepository;
import semo.back.service.database.pub.repository.TodoItemRepository;
import semo.back.service.database.pub.repository.TournamentApplicationRepository;
import semo.back.service.database.pub.repository.TournamentRecordRepository;
import semo.back.service.database.pub.repository.EquipmentLoanRepository;
import semo.back.service.database.pub.repository.ConsumableRequestRepository;
import semo.back.service.database.pub.repository.MaintenanceFacilityRepository;
import semo.back.service.database.pub.repository.MaintenanceTicketRepository;
import semo.back.service.database.pub.repository.DutyAssignmentRepository;
import semo.back.service.database.pub.repository.DutyRequestRepository;
import semo.back.service.database.pub.repository.DutyShiftRepository;
import semo.back.service.database.pub.repository.CarpoolRideRepository;
import semo.back.service.database.pub.repository.CarpoolRequestRepository;
import semo.back.service.database.pub.repository.MentoringEnrollmentRepository;
import semo.back.service.database.pub.repository.MentoringMatchRepository;
import semo.back.service.database.pub.repository.BenefitIssuanceRepository;
import semo.back.service.database.pub.repository.SponsorshipAgreementRepository;
import semo.back.service.database.pub.repository.VolunteerTimeClaimRepository;
import semo.back.service.database.pub.repository.LockerAllocationRepository;
import semo.back.service.database.pub.repository.QualificationClaimRepository;
import semo.back.service.database.pub.repository.SponsorshipObligationRepository;
import semo.back.service.database.pub.repository.SpaceReservationRepository;
import semo.back.service.database.pub.repository.DocumentRecordRepository;
import semo.back.service.database.pub.repository.LostFoundClaimRepository;
import semo.back.service.database.pub.repository.GroupBuyCampaignRepository;
import semo.back.service.database.pub.repository.GroupBuyOrderRepository;
import semo.back.service.feature.clubfeature.vo.ClubFeatureResponse;
import semo.back.service.feature.finance.vo.ClubAdminFinanceSummaryAggregate;

@lombok.extern.slf4j.Slf4j
@Service
@RequiredArgsConstructor
public class ClubMoreWorkQueueService {
    private final semo.back.service.database.pub.repository.ManittoCampaignRepository
            manittoCampaigns;
    private final semo.back.service.database.pub.repository.HelpRequestRepository helpRequests;
    private final semo.back.service.database.pub.repository.MarketApplicationRepository
            marketApplications;
    private final semo.back.service.database.pub.repository.MarketReportRepository marketReports;

    private static final String FINANCE_REQUEST_STATUS_SUBMITTED = "SUBMITTED";
    private static final Set<String> FEEDBACK_IN_PROGRESS_STATUSES =
            Set.of("RECEIVED", "IN_REVIEW");

    private final semo.back.service.database.pub.repository.ExchangeParticipationRepository
            exchangeParticipants;
    private final semo.back.service.database.pub.repository.GuestApplicationRepository
            guestApplications;
    private final semo.back.service.database.pub.repository.AlbumPhotoRepository albumPhotos;
    private final TodoItemRepository todoItemRepository;
    private final TodoItemApplicationRepository todoItemApplicationRepository;
    private final FinancePaymentRepository financePaymentRepository;
    private final FinanceRequestRepository financeRequestRepository;
    private final ClubFeedbackRepository clubFeedbackRepository;
    private final ClubJoinRequestRepository clubJoinRequestRepository;
    private final ClubHandoverNoteRepository clubHandoverNoteRepository;
    private final ClubTermCarryoverItemRepository clubTermCarryoverItemRepository;
    private final TournamentRecordRepository tournamentRecordRepository;
    private final TournamentApplicationRepository tournamentApplicationRepository;
    private final BracketRecordRepository bracketRecordRepository;
    private final ClubScheduleEventRepository clubScheduleEventRepository;
    private final ClubEventParticipantRepository clubEventParticipantRepository;
    private final ClubScheduleVoteRepository clubScheduleVoteRepository;
    private final DecisionRecordRepository decisionRecordRepository;

    private final EquipmentLoanRepository equipmentLoanRepository;
    private final ConsumableRequestRepository consumableRequestRepository;
    private final MaintenanceFacilityRepository maintenanceFacilityRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final DutyAssignmentRepository dutyAssignmentRepository;
    private final DutyRequestRepository dutyRequestRepository;
    private final DutyShiftRepository dutyShiftRepository;
    private final CarpoolRideRepository carpoolRideRepository;
    private final CarpoolRequestRepository carpoolRequestRepository;
    private final MentoringEnrollmentRepository mentoringEnrollmentRepository;
    private final MentoringMatchRepository mentoringMatchRepository;
    private final BenefitIssuanceRepository benefitIssuanceRepository;
    private final SponsorshipAgreementRepository sponsorshipAgreementRepository;
    private final VolunteerTimeClaimRepository volunteerTimeClaimRepository;
    private final LockerAllocationRepository lockerAllocationRepository;
    private final QualificationClaimRepository qualificationClaimRepository;
    private final SponsorshipObligationRepository sponsorshipObligationRepository;
    private final SpaceReservationRepository spaceReservationRepository;
    private final DocumentRecordRepository documentRecordRepository;
    private final semo.back.service.database.pub.repository.RaffleCampaignRepository raffles;
    private final semo.back.service.database.pub.repository.QaQuestionRepository qaQuestions;
    private final semo.back.service.database.pub.repository.SurveyFormRepository surveyForms;
    private final semo.back.service.database.pub.repository.ClubRuleRepository ruleRepository;
    private final semo.back.service.database.pub.repository.ClubRuleVersionRepository
            ruleVersionRepository;
    private final LostFoundClaimRepository lostFoundClaimRepository;
    private final GroupBuyCampaignRepository groupBuyCampaignRepository;
    private final GroupBuyOrderRepository groupBuyOrderRepository;

    private org.springframework.transaction.support.TransactionTemplate summaryTransaction;

    @org.springframework.beans.factory.annotation.Autowired
    public void configureSummaryTransaction(
            @org.springframework.beans.factory.annotation.Qualifier("pubTransactionManager")
                    org.springframework.transaction.PlatformTransactionManager manager) {
        summaryTransaction =
                new org.springframework.transaction.support.TransactionTemplate(manager);
        summaryTransaction.setReadOnly(true);
        summaryTransaction.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // Only each feature owns a read transaction. An outer transaction would retain
    // a connection while REQUIRES_NEW waits for another one from the same pool.
    public Map<String, FeatureQueueCounts> getQueueCounts(
            Long clubId,
            Long clubProfileId,
            List<ClubFeatureResponse> features,
            Set<String> adminToolFeatureKeys) {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        LocalDate today = now.toLocalDate();
        Map<String, FeatureQueueCounts> counts = new LinkedHashMap<>();

        for (ClubFeatureResponse feature : features) {
            if (!feature.enabled()) {
                continue;
            }

            boolean adminAccessible = adminToolFeatureKeys.contains(feature.featureKey());

            try {
                counts.put(
                        feature.featureKey(),
                        summaryTransaction.execute(
                                transaction ->
                                        switch (feature.featureKey()) {
                                            case "TODO" ->
                                                    todoCounts(
                                                            clubId,
                                                            clubProfileId,
                                                            now,
                                                            adminAccessible);
                                            case "FINANCE" ->
                                                    financeCounts(
                                                            clubId,
                                                            clubProfileId,
                                                            now,
                                                            adminAccessible);
                                            case "FEEDBACK" ->
                                                    feedbackCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "JOIN_REQUEST" ->
                                                    adminOnlyCounts(
                                                            adminAccessible
                                                                    ? clubJoinRequestRepository
                                                                            .countByClubIdAndRequestStatus(
                                                                                    clubId,
                                                                                    "PENDING")
                                                                    : 0);
                                            case "TOURNAMENT_RECORD" ->
                                                    tournamentCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "BRACKET" ->
                                                    bracketCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "SCHEDULE_MANAGE" ->
                                                    userOnlyCounts(
                                                            clubScheduleEventRepository
                                                                    .countPendingParticipationResponses(
                                                                            clubId,
                                                                            clubProfileId,
                                                                            today.atStartOfDay()));
                                            case "POLL" ->
                                                    userOnlyCounts(
                                                            clubScheduleVoteRepository
                                                                    .countPendingSelections(
                                                                            clubId,
                                                                            clubProfileId,
                                                                            today,
                                                                            now.toLocalTime()));
                                            case "ATTENDANCE" ->
                                                    adminOnlyCounts(
                                                            adminAccessible
                                                                    ? clubEventParticipantRepository
                                                                            .countStartedEventAttendancePending(
                                                                                    clubId, now)
                                                                    : 0);
                                            case "HANDOVER" ->
                                                    adminOnlyCounts(
                                                            adminAccessible
                                                                    ? clubHandoverNoteRepository
                                                                                    .countByClubIdAndDeletedFalseAndStatusCodeIn(
                                                                                            clubId,
                                                                                            List.of(
                                                                                                    "DRAFT",
                                                                                                    "READY"))
                                                                            + clubTermCarryoverItemRepository
                                                                                    .countByClubIdAndStatusCode(
                                                                                            clubId,
                                                                                            "OPEN")
                                                                    : 0);
                                            case "CONSUMABLE_STOCK" ->
                                                    FeatureQueueCounts.of(
                                                            consumableRequestRepository
                                                                    .countPending(
                                                                            clubId, clubProfileId),
                                                            0,
                                                            adminAccessible
                                                                    ? consumableRequestRepository
                                                                            .countPending(
                                                                                    clubId, null)
                                                                    : 0,
                                                            0);
                                            case "FACILITY_MAINTENANCE" ->
                                                    maintenanceCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "SHIFT_DUTY" ->
                                                    dutyCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "CARPOOL" ->
                                                    carpoolCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "MENTORING" ->
                                                    mentoringCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "MEMBERSHIP_BENEFIT" ->
                                                    benefitCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "SPONSORSHIP" ->
                                                    sponsorshipCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "VOLUNTEER_HOURS" ->
                                                    volunteerHoursCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "LOCKER_ALLOCATION" ->
                                                    lockerCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "ACTIVITY_QUALIFICATION" ->
                                                    qualificationCounts(
                                                            clubId, clubProfileId, adminAccessible);
                                            case "EQUIPMENT_RENTAL" ->
                                                    equipmentCounts(
                                                            clubId,
                                                            clubProfileId,
                                                            now,
                                                            adminAccessible);
                                            case "SPACE_RESERVATION" ->
                                                    reservationCounts(
                                                            clubId,
                                                            clubProfileId,
                                                            now,
                                                            adminAccessible);
                                            case "FREE_RAFFLE" ->
                                                    FeatureQueueCounts.of(
                                                            raffles.pending(clubId, clubProfileId),
                                                            0,
                                                            adminAccessible
                                                                    ? raffles
                                                                            .countByClubIdAndDeletedFalseAndStatusCodeIn(
                                                                                    clubId,
                                                                                    java.util.List
                                                                                            .of(
                                                                                                    "DRAFT",
                                                                                                    "CLOSED"))
                                                                    : 0,
                                                            0);
                                            case "MANITTO" ->
                                                    FeatureQueueCounts.of(
                                                            manittoCampaigns.countPending(
                                                                    clubId, clubProfileId, false),
                                                            0,
                                                            adminAccessible
                                                                    ? manittoCampaigns.countPending(
                                                                            clubId,
                                                                            clubProfileId,
                                                                            true)
                                                                    : 0,
                                                            0);
                                            case "HELP_REQUEST" ->
                                                    FeatureQueueCounts.of(
                                                            helpRequests.countPending(
                                                                    clubId, clubProfileId, false),
                                                            0,
                                                            adminAccessible
                                                                    ? helpRequests.countPending(
                                                                            clubId,
                                                                            clubProfileId,
                                                                            true)
                                                                    : 0,
                                                            0);
                                            case "MEMBER_QA" ->
                                                    FeatureQueueCounts.of(
                                                            qaQuestions
                                                                    .countByClubIdAndDeletedFalseAndHiddenFalseAndStatusCode(
                                                                            clubId, "OPEN"),
                                                            0,
                                                            adminAccessible
                                                                    ? qaQuestions
                                                                            .countByClubIdAndDeletedFalseAndHiddenFalseAndStatusCode(
                                                                                    clubId, "OPEN")
                                                                    : 0,
                                                            0);
                                            case "SURVEY" ->
                                                    FeatureQueueCounts.of(
                                                            surveyForms.countPending(
                                                                    clubId, clubProfileId),
                                                            0,
                                                            adminAccessible
                                                                    ? surveyForms
                                                                            .countByClubIdAndDeletedFalseAndStatusCode(
                                                                                    clubId, "DRAFT")
                                                                    : 0,
                                                            0);
                                            case "CLUB_RULES" ->
                                                    FeatureQueueCounts.of(
                                                            ruleVersionRepository.countPending(
                                                                    clubId,
                                                                    clubProfileId,
                                                                    LocalDate.now(
                                                                            ZoneId.of(
                                                                                    "Asia/Seoul"))),
                                                            0,
                                                            adminAccessible
                                                                    ? ruleRepository
                                                                            .countByClubIdAndArchivedAtIsNullAndDraftPendingTrue(
                                                                                    clubId)
                                                                    : 0,
                                                            0);
                                            case "MEMBER_MARKET" ->
                                                    FeatureQueueCounts.of(
                                                            marketApplications.attention(
                                                                    clubId, clubProfileId),
                                                            0,
                                                            adminAccessible
                                                                    ? marketReports
                                                                            .countByClubIdAndStatus(
                                                                                    clubId, "OPEN")
                                                                    : 0,
                                                            0);
                                            case "CLUB_EXCHANGE" ->
                                                    adminOnlyCounts(
                                                            adminAccessible
                                                                    ? exchangeParticipants.pending(
                                                                            clubId, now)
                                                                    : 0);
                                            case "GUEST_VISIT" ->
                                                    adminOnlyCounts(
                                                            adminAccessible
                                                                    ? guestApplications.pending(
                                                                            clubId, "PENDING", now)
                                                                    : 0);
                                            case "ACTIVITY_ALBUM" ->
                                                    adminOnlyCounts(
                                                            adminAccessible
                                                                    ? albumPhotos.pending(clubId)
                                                                    : 0);
                                            case "DOCUMENT_LIBRARY" ->
                                                    adminOnlyCounts(
                                                            adminAccessible
                                                                    ? documentRecordRepository
                                                                            .countByClubIdAndDraftPendingTrueAndStatusCodeNot(
                                                                                    clubId,
                                                                                    "ARCHIVED")
                                                                    : 0);
                                            case "GROUP_BUY" ->
                                                    groupBuyCounts(
                                                            clubId,
                                                            clubProfileId,
                                                            now,
                                                            adminAccessible);
                                            case "LOST_FOUND" ->
                                                    FeatureQueueCounts.of(
                                                            lostFoundClaimRepository
                                                                    .countByClubIdAndClaimantClubProfileIdAndStatusCode(
                                                                            clubId,
                                                                            clubProfileId,
                                                                            "APPROVED"),
                                                            0,
                                                            adminAccessible
                                                                    ? lostFoundClaimRepository
                                                                            .countByClubIdAndStatusCodeIn(
                                                                                    clubId,
                                                                                    List.of(
                                                                                            "PENDING",
                                                                                            "APPROVED"))
                                                                    : 0,
                                                            0);
                                            case "DECISION_LOG" ->
                                                    decisionCounts(clubId, today, adminAccessible);
                                            default -> FeatureQueueCounts.empty();
                                        }));
            } catch (RuntimeException exception) {
                log.warn(
                        "Feature summary unavailable. clubId={}, feature={}",
                        clubId,
                        feature.featureKey(),
                        exception);
                counts.put(feature.featureKey(), FeatureQueueCounts.unavailable());
            }
        }

        return Map.copyOf(counts);
    }

    private FeatureQueueCounts qualificationCounts(
            Long clubId, Long profileId, boolean adminAccessible) {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul")).withSecond(0).withNano(0);
        LocalDate today = now.toLocalDate();
        long ownPending = qualificationClaimRepository.countOwnPending(clubId, profileId, today);
        long ownOverdue = qualificationClaimRepository.countOwnOverdue(clubId, profileId, today);

        if (!adminAccessible) {
            return FeatureQueueCounts.of(ownPending, ownOverdue, 0, 0);
        }

        return FeatureQueueCounts.of(
                ownPending,
                ownOverdue,
                qualificationClaimRepository.countReviewPending(clubId, profileId),
                qualificationClaimRepository.countReviewOverdue(
                        clubId, profileId, now.minusDays(7)));
    }

    private FeatureQueueCounts lockerCounts(Long clubId, Long profileId, boolean adminAccessible) {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul")).withSecond(0).withNano(0);
        LocalDate today = now.toLocalDate();
        long ownPending = lockerAllocationRepository.countOwnPending(clubId, profileId, now, today);
        long ownOverdue = lockerAllocationRepository.countOwnOverdue(clubId, profileId, today);

        if (!adminAccessible) {
            return FeatureQueueCounts.of(ownPending, ownOverdue, 0, 0);
        }

        return FeatureQueueCounts.of(
                ownPending,
                ownOverdue,
                lockerAllocationRepository.countAdminPending(clubId, now, today),
                lockerAllocationRepository.countAdminOverdue(clubId, now, today));
    }

    private FeatureQueueCounts volunteerHoursCounts(
            Long clubId, Long profileId, boolean adminAccessible) {
        long ownPending = volunteerTimeClaimRepository.countOwnPending(clubId, profileId);

        if (!adminAccessible) {
            return FeatureQueueCounts.of(ownPending, 0, 0, 0);
        }

        LocalDateTime cutoff =
                LocalDateTime.now(ZoneId.of("Asia/Seoul")).withSecond(0).withNano(0).minusDays(7);

        return FeatureQueueCounts.of(
                ownPending,
                0,
                volunteerTimeClaimRepository.countReviewPending(clubId, profileId),
                volunteerTimeClaimRepository.countReviewOverdue(clubId, profileId, cutoff));
    }

    private FeatureQueueCounts sponsorshipCounts(
            Long clubId, Long profileId, boolean adminAccessible) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        long ownPending =
                sponsorshipObligationRepository.countAssignedPending(clubId, profileId, today);
        long ownOverdue =
                sponsorshipObligationRepository.countAssignedOverdue(clubId, profileId, today);

        if (!adminAccessible) {
            return FeatureQueueCounts.of(ownPending, ownOverdue, 0, 0);
        }

        long adminPending =
                sponsorshipObligationRepository.countReviewPending(clubId)
                        + sponsorshipObligationRepository.countUnsubmittedOverdue(clubId, today)
                        + sponsorshipAgreementRepository.countReadyToClose(clubId, today);

        return FeatureQueueCounts.of(
                ownPending,
                ownOverdue,
                adminPending,
                sponsorshipObligationRepository.countOverdue(clubId, today));
    }

    private FeatureQueueCounts benefitCounts(Long clubId, Long profileId, boolean adminAccessible) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        long ownPending = benefitIssuanceRepository.countPending(clubId, profileId, today);

        if (!adminAccessible) {
            return FeatureQueueCounts.of(ownPending, 0, 0, 0);
        }

        return FeatureQueueCounts.of(
                ownPending,
                0,
                benefitIssuanceRepository.countPending(clubId, null, today),
                benefitIssuanceRepository.countOverdue(clubId, today));
    }

    private FeatureQueueCounts mentoringCounts(
            Long clubId, Long profileId, boolean adminAccessible) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        long ownPending =
                mentoringEnrollmentRepository.countWaiting(clubId, profileId)
                        + mentoringMatchRepository.countPendingResponse(clubId, profileId, today)
                        + mentoringMatchRepository.countActive(clubId, profileId);

        if (!adminAccessible) {
            return FeatureQueueCounts.of(ownPending, 0, 0, 0);
        }

        long overdue = mentoringMatchRepository.countOverdue(clubId, today);

        return FeatureQueueCounts.of(
                ownPending,
                0,
                mentoringEnrollmentRepository.countWaiting(clubId, null) + overdue,
                overdue);
    }

    private FeatureQueueCounts carpoolCounts(Long clubId, Long profileId, boolean adminAccessible) {
        LocalDateTime carpoolNow = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        long ownOverdue = carpoolRideRepository.countOverdue(clubId, profileId, carpoolNow);
        long ownPending =
                carpoolRideRepository.countOwnUpcoming(clubId, profileId, carpoolNow)
                        + carpoolRequestRepository.countOwnUpcoming(clubId, profileId, carpoolNow)
                        + carpoolRequestRepository.countReviewable(clubId, profileId, carpoolNow)
                        + ownOverdue;

        if (!adminAccessible) {
            return FeatureQueueCounts.of(ownPending, ownOverdue, 0, 0);
        }

        long allOverdue = carpoolRideRepository.countOverdue(clubId, null, carpoolNow);

        return FeatureQueueCounts.of(
                ownPending,
                ownOverdue,
                carpoolRequestRepository.countReviewable(clubId, null, carpoolNow) + allOverdue,
                allOverdue);
    }

    private FeatureQueueCounts dutyCounts(Long clubId, Long profileId, boolean adminAccessible) {
        LocalDateTime dutyNow = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        long ownPending =
                dutyAssignmentRepository.countUpcomingAssigned(clubId, profileId, dutyNow)
                        + dutyRequestRepository.countReviewable(clubId, profileId, dutyNow);

        if (!adminAccessible) {
            return userOnlyCounts(ownPending);
        }

        return FeatureQueueCounts.of(
                ownPending,
                0,
                dutyShiftRepository.countNeedsAttention(clubId, dutyNow)
                        + dutyRequestRepository.countReviewable(clubId, null, dutyNow),
                dutyShiftRepository.countOverdue(clubId, dutyNow));
    }

    private FeatureQueueCounts maintenanceCounts(
            Long clubId, Long profileId, boolean adminAccessible) {
        long ownOpenTickets = maintenanceTicketRepository.countOpenScoped(clubId, profileId);

        if (!adminAccessible) {
            return userOnlyCounts(ownOpenTickets);
        }

        LocalDate inspectionDate = LocalDate.now(ZoneId.of("Asia/Seoul"));

        return FeatureQueueCounts.of(
                ownOpenTickets,
                0,
                maintenanceTicketRepository.countOpenScoped(clubId, null)
                        + maintenanceFacilityRepository.countDue(clubId, inspectionDate),
                maintenanceFacilityRepository.countDue(clubId, inspectionDate.minusDays(1)));
    }

    private FeatureQueueCounts todoCounts(
            Long clubId, Long clubProfileId, LocalDateTime now, boolean adminAccessible) {
        long adminPendingCount = 0;
        long adminOverdueCount = 0;

        if (adminAccessible) {
            adminPendingCount =
                    todoItemRepository.countActiveForAdmin(clubId)
                            + todoItemApplicationRepository.countPendingApplicationsForClub(clubId);
            adminOverdueCount = todoItemRepository.countOverdueForAdmin(clubId, now);
        }

        return FeatureQueueCounts.of(
                todoItemRepository.countActiveAssigned(clubId, clubProfileId),
                todoItemRepository.countOverdueAssigned(clubId, clubProfileId, now),
                adminPendingCount,
                adminOverdueCount);
    }

    private FeatureQueueCounts financeCounts(
            Long clubId, Long clubProfileId, LocalDateTime now, boolean adminAccessible) {
        long adminPendingCount = 0;
        long adminOverdueCount = 0;

        if (adminAccessible) {
            ClubAdminFinanceSummaryAggregate summary =
                    financePaymentRepository.summarizeAdminFinance(clubId, now);

            adminPendingCount =
                    summary.pendingPaymentCount()
                            + financeRequestRepository.countByClubIdAndStatusCode(
                                    clubId, FINANCE_REQUEST_STATUS_SUBMITTED);
            adminOverdueCount = summary.overduePaymentCount();
        }

        long userPendingCount =
                financePaymentRepository.countPendingForMember(clubId, clubProfileId)
                        + financeRequestRepository
                                .countByClubIdAndRequesterClubProfileIdAndStatusCode(
                                        clubId, clubProfileId, FINANCE_REQUEST_STATUS_SUBMITTED);

        return FeatureQueueCounts.of(
                userPendingCount,
                financePaymentRepository.countOverdueForMember(clubId, clubProfileId, now),
                adminPendingCount,
                adminOverdueCount);
    }

    private FeatureQueueCounts feedbackCounts(
            Long clubId, Long clubProfileId, boolean adminAccessible) {
        long adminPendingCount =
                adminAccessible
                        ? clubFeedbackRepository.countByClubIdAndDeletedFalseAndStatusCodeIn(
                                clubId, FEEDBACK_IN_PROGRESS_STATUSES)
                        : 0;

        return FeatureQueueCounts.of(
                clubFeedbackRepository
                        .countByClubIdAndSubmitterClubProfileIdAndDeletedFalseAndStatusCodeIn(
                                clubId, clubProfileId, FEEDBACK_IN_PROGRESS_STATUSES),
                0,
                adminPendingCount,
                0);
    }

    private FeatureQueueCounts tournamentCounts(
            Long clubId, Long clubProfileId, boolean adminAccessible) {
        long adminPendingCount =
                adminAccessible
                        ? tournamentRecordRepository.countByClubIdAndDeletedFalseAndApprovalStatus(
                                        clubId, "PENDING")
                                + tournamentApplicationRepository.countPendingApplicationsForClub(
                                        clubId)
                        : 0;

        return FeatureQueueCounts.of(
                tournamentApplicationRepository.countPendingApplicationsForMember(
                        clubId, clubProfileId),
                0,
                adminPendingCount,
                0);
    }

    private FeatureQueueCounts bracketCounts(
            Long clubId, Long clubProfileId, boolean adminAccessible) {
        long adminPendingCount =
                adminAccessible
                        ? bracketRecordRepository.countByClubIdAndDeletedFalseAndApprovalStatus(
                                clubId, "PENDING")
                        : 0;

        return FeatureQueueCounts.of(
                bracketRecordRepository
                        .countByClubIdAndAuthorClubProfileIdAndDeletedFalseAndApprovalStatus(
                                clubId, clubProfileId, "PENDING"),
                0,
                adminPendingCount,
                0);
    }

    private FeatureQueueCounts decisionCounts(
            Long clubId, LocalDate today, boolean adminAccessible) {
        if (!adminAccessible) {
            return FeatureQueueCounts.empty();
        }

        long reviewDueCount = decisionRecordRepository.countReviewDue(clubId, today);

        return FeatureQueueCounts.of(
                0,
                0,
                decisionRecordRepository.countByClubIdAndDeletedFalseAndStatusCode(clubId, "DRAFT")
                        + reviewDueCount,
                reviewDueCount);
    }

    private FeatureQueueCounts equipmentCounts(
            Long clubId, Long profileId, LocalDateTime now, boolean adminAccessible) {
        long overdue = equipmentLoanRepository.countOverdue(clubId, profileId, now);
        long adminOverdue =
                adminAccessible ? equipmentLoanRepository.countOverdue(clubId, null, now) : 0;

        return FeatureQueueCounts.of(
                equipmentLoanRepository.countPending(clubId, profileId)
                        + equipmentLoanRepository.countMemberActionable(clubId, profileId, now)
                        + overdue,
                overdue,
                adminAccessible
                        ? equipmentLoanRepository.countPending(clubId, null)
                                + equipmentLoanRepository.countAwaitingPickup(clubId)
                                + adminOverdue
                        : 0,
                adminOverdue);
    }

    private FeatureQueueCounts reservationCounts(
            Long clubId, Long profileId, LocalDateTime now, boolean adminAccessible) {
        long awaitingCompletion =
                adminAccessible
                        ? spaceReservationRepository.countAwaitingCompletion(clubId, null, now)
                        : 0;

        return FeatureQueueCounts.of(
                spaceReservationRepository.countPending(clubId, profileId)
                        + spaceReservationRepository.countMemberUpcoming(clubId, profileId, now)
                        + spaceReservationRepository.countAwaitingCompletion(
                                clubId, profileId, now),
                0,
                adminAccessible
                        ? spaceReservationRepository.countPending(clubId, null) + awaitingCompletion
                        : 0,
                awaitingCompletion);
    }

    private FeatureQueueCounts groupBuyCounts(
            Long clubId, Long profileId, LocalDateTime now, boolean adminAccessible) {
        long overdue = adminAccessible ? groupBuyCampaignRepository.countOverdue(clubId, now) : 0;

        return FeatureQueueCounts.of(
                groupBuyOrderRepository.countUserPending(clubId, profileId),
                0,
                adminAccessible ? groupBuyOrderRepository.countAdminPending(clubId) + overdue : 0,
                overdue);
    }

    private FeatureQueueCounts userOnlyCounts(long userPendingCount) {
        return FeatureQueueCounts.of(userPendingCount, 0, 0, 0);
    }

    private FeatureQueueCounts adminOnlyCounts(long adminPendingCount) {
        return FeatureQueueCounts.of(0, 0, adminPendingCount, 0);
    }

    public record FeatureQueueCounts(
            int userPendingCount,
            int userOverdueCount,
            int adminPendingCount,
            int adminOverdueCount,
            boolean available) {

        public static FeatureQueueCounts empty() {
            return new FeatureQueueCounts(0, 0, 0, 0, true);
        }

        public static FeatureQueueCounts of(
                long userPendingCount,
                long userOverdueCount,
                long adminPendingCount,
                long adminOverdueCount) {
            return new FeatureQueueCounts(
                    safeCount(userPendingCount),
                    safeCount(userOverdueCount),
                    safeCount(adminPendingCount),
                    safeCount(adminOverdueCount),
                    true);
        }

        public static FeatureQueueCounts unavailable() {
            return new FeatureQueueCounts(0, 0, 0, 0, false);
        }

        private static int safeCount(long count) {
            if (count <= 0) {
                return 0;
            }

            return count > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) count;
        }
    }
}
