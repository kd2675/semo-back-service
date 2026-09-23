package semo.back.service.feature.clubfeature.biz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import semo.back.service.database.pub.repository.BracketRecordRepository;
import semo.back.service.database.pub.repository.ClubEventParticipantRepository;
import semo.back.service.database.pub.repository.ClubFeedbackRepository;
import semo.back.service.database.pub.repository.ClubJoinRequestRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.database.pub.repository.ClubScheduleVoteRepository;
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

@ExtendWith(MockitoExtension.class)
class ClubMoreWorkQueueServiceTest {
    @Mock private TodoItemRepository todoItemRepository;
    @Mock private TodoItemApplicationRepository todoItemApplicationRepository;
    @Mock private FinancePaymentRepository financePaymentRepository;
    @Mock private FinanceRequestRepository financeRequestRepository;
    @Mock private ClubFeedbackRepository clubFeedbackRepository;
    @Mock private ClubJoinRequestRepository clubJoinRequestRepository;
    @Mock private TournamentRecordRepository tournamentRecordRepository;
    @Mock private TournamentApplicationRepository tournamentApplicationRepository;
    @Mock private BracketRecordRepository bracketRecordRepository;
    @Mock private ClubScheduleEventRepository clubScheduleEventRepository;
    @Mock private ClubEventParticipantRepository clubEventParticipantRepository;
    @Mock private ClubScheduleVoteRepository clubScheduleVoteRepository;

    @Mock private EquipmentLoanRepository equipmentLoanRepository;
    @Mock private SpaceReservationRepository spaceReservationRepository;
    @Mock private DocumentRecordRepository documentRecordRepository;
    @Mock private LostFoundClaimRepository lostFoundClaimRepository;
    @Mock private GroupBuyCampaignRepository groupBuyCampaignRepository;
    @Mock private GroupBuyOrderRepository groupBuyOrderRepository;

    @Mock private ConsumableRequestRepository consumableRequestRepository;

    @Mock private MaintenanceFacilityRepository maintenanceFacilityRepository;
    @Mock private MaintenanceTicketRepository maintenanceTicketRepository;
    @Mock private DutyAssignmentRepository dutyAssignmentRepository;
    @Mock private DutyRequestRepository dutyRequestRepository;
    @Mock private DutyShiftRepository dutyShiftRepository;

    @Mock private CarpoolRideRepository carpoolRideRepository;
    @Mock private CarpoolRequestRepository carpoolRequestRepository;
    @Mock private MentoringEnrollmentRepository mentoringEnrollmentRepository;
    @Mock private MentoringMatchRepository mentoringMatchRepository;
    @Mock private BenefitIssuanceRepository benefitIssuanceRepository;
    @Mock private SponsorshipAgreementRepository sponsorshipAgreementRepository;
    @Mock private VolunteerTimeClaimRepository volunteerTimeClaimRepository;
    @Mock private LockerAllocationRepository lockerAllocationRepository;
    @Mock private QualificationClaimRepository qualificationClaimRepository;
    @Mock private SponsorshipObligationRepository sponsorshipObligationRepository;

    @InjectMocks private ClubMoreWorkQueueService clubMoreWorkQueueService;

    @Test
    void getQueueCounts_carpool_separatesOwnDrivingAndRidingFromModeration() {
        when(carpoolRideRepository.countOwnUpcoming(eq(1L), eq(11L), any())).thenReturn(1L);
        when(carpoolRequestRepository.countOwnUpcoming(eq(1L), eq(11L), any())).thenReturn(2L);
        when(carpoolRequestRepository.countReviewable(eq(1L), eq(11L), any())).thenReturn(3L);
        when(carpoolRideRepository.countOverdue(eq(1L), eq(11L), any())).thenReturn(1L);
        when(carpoolRequestRepository.countReviewable(eq(1L), eq(null), any())).thenReturn(5L);
        when(carpoolRideRepository.countOverdue(eq(1L), eq(null), any())).thenReturn(2L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L, 11L, List.of(feature("CARPOOL")), Set.of("CARPOOL"));

        assertThat(result.get("CARPOOL"))
                .isEqualTo(ClubMoreWorkQueueService.FeatureQueueCounts.of(7, 1, 7, 2));
    }

    @Test
    void getQueueCounts_carpoolWithoutDelegation_neverReadsOtherDriversWork() {
        clubMoreWorkQueueService.getQueueCounts(1L, 11L, List.of(feature("CARPOOL")), Set.of());

        verify(carpoolRequestRepository, never()).countReviewable(eq(1L), eq(null), any());
        verify(carpoolRideRepository, never()).countOverdue(eq(1L), eq(null), any());
    }

    @Test
    void getQueueCounts_disabledCarpool_neverReadsCarpoolRecords() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("CARPOOL", false)), Set.of("CARPOOL"));
        verifyNoInteractions(carpoolRideRepository, carpoolRequestRepository);
    }

    @Test
    void getQueueCounts_duties_separatesMemberAssignmentsFromOperatingApprovalsAndVacancies() {
        when(dutyAssignmentRepository.countUpcomingAssigned(eq(1L), eq(11L), any())).thenReturn(2L);
        when(dutyRequestRepository.countReviewable(eq(1L), eq(11L), any())).thenReturn(1L);
        when(dutyRequestRepository.countReviewable(eq(1L), eq(null), any())).thenReturn(4L);
        when(dutyShiftRepository.countNeedsAttention(eq(1L), any())).thenReturn(3L);
        when(dutyShiftRepository.countOverdue(eq(1L), any())).thenReturn(1L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L, 11L, List.of(feature("SHIFT_DUTY")), Set.of("SHIFT_DUTY"));

        assertThat(result.get("SHIFT_DUTY"))
                .isEqualTo(ClubMoreWorkQueueService.FeatureQueueCounts.of(3, 0, 7, 1));
    }

    @Test
    void getQueueCounts_dutiesWithoutDelegation_neverReadsOtherApplicantsOrOperatingWork() {
        clubMoreWorkQueueService.getQueueCounts(1L, 11L, List.of(feature("SHIFT_DUTY")), Set.of());

        verify(dutyRequestRepository, never()).countReviewable(eq(1L), eq(null), any());

        verifyNoInteractions(dutyShiftRepository);
    }

    @Test
    void getQueueCounts_disabledDuties_neverReadsDutyRecords() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("SHIFT_DUTY", false)), Set.of("SHIFT_DUTY"));
        verifyNoInteractions(dutyAssignmentRepository, dutyRequestRepository, dutyShiftRepository);
    }

    @Test
    void getQueueCounts_maintenance_keepsOwnTicketsSeparateFromInspectionWork() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        when(maintenanceTicketRepository.countOpenScoped(1L, 11L)).thenReturn(2L);
        when(maintenanceTicketRepository.countOpenScoped(1L, null)).thenReturn(5L);
        when(maintenanceFacilityRepository.countDue(1L, today)).thenReturn(3L);
        when(maintenanceFacilityRepository.countDue(1L, today.minusDays(1))).thenReturn(1L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L,
                        11L,
                        List.of(feature("FACILITY_MAINTENANCE")),
                        Set.of("FACILITY_MAINTENANCE"));

        assertThat(result.get("FACILITY_MAINTENANCE"))
                .isEqualTo(ClubMoreWorkQueueService.FeatureQueueCounts.of(2, 0, 8, 1));
    }

    @Test
    void getQueueCounts_maintenanceWithoutDelegation_neverReadsInspectionWorkOrOtherTickets() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("FACILITY_MAINTENANCE")), Set.of());

        verify(maintenanceTicketRepository, never()).countOpenScoped(1L, null);

        verifyNoInteractions(maintenanceFacilityRepository);
    }

    @Test
    void getQueueCounts_disabledMaintenance_neverReadsFacilitiesOrTickets() {
        clubMoreWorkQueueService.getQueueCounts(
                1L,
                11L,
                List.of(feature("FACILITY_MAINTENANCE", false)),
                Set.of("FACILITY_MAINTENANCE"));
        verifyNoInteractions(maintenanceFacilityRepository, maintenanceTicketRepository);
    }

    @Test
    void getQueueCounts_consumables_separatesOwnAndDelegatedRequests() {
        when(consumableRequestRepository.countPending(1L, 11L)).thenReturn(2L);
        when(consumableRequestRepository.countPending(1L, null)).thenReturn(5L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L, 11L, List.of(feature("CONSUMABLE_STOCK")), Set.of("CONSUMABLE_STOCK"));

        assertThat(result.get("CONSUMABLE_STOCK"))
                .isEqualTo(ClubMoreWorkQueueService.FeatureQueueCounts.of(2, 0, 5, 0));
    }

    @Test
    void getQueueCounts_consumablesWithoutDelegation_neverReadsOtherRequests() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("CONSUMABLE_STOCK")), Set.of());

        verify(consumableRequestRepository, never()).countPending(1L, null);
    }

    @Test
    void getQueueCounts_disabledConsumables_neverQueriesStock() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("CONSUMABLE_STOCK", false)), Set.of("CONSUMABLE_STOCK"));
        verifyNoInteractions(consumableRequestRepository);
    }

    @Test
    void getQueueCounts_delegatedOperator_separatesPersonalAndAdminWork() {
        when(todoItemRepository.countActiveAssigned(1L, 11L)).thenReturn(2L);
        when(todoItemRepository.countOverdueAssigned(eq(1L), eq(11L), any())).thenReturn(1L);
        when(todoItemRepository.countActiveForAdmin(1L)).thenReturn(5L);
        when(todoItemRepository.countOverdueForAdmin(eq(1L), any())).thenReturn(2L);
        when(todoItemApplicationRepository.countPendingApplicationsForClub(1L)).thenReturn(3L);
        when(financePaymentRepository.countPendingForMember(1L, 11L)).thenReturn(1L);
        when(financePaymentRepository.countOverdueForMember(eq(1L), eq(11L), any())).thenReturn(1L);
        when(financeRequestRepository.countByClubIdAndRequesterClubProfileIdAndStatusCode(
                        1L, 11L, "SUBMITTED"))
                .thenReturn(2L);
        when(financeRequestRepository.countByClubIdAndStatusCode(1L, "SUBMITTED")).thenReturn(4L);
        when(financePaymentRepository.summarizeAdminFinance(eq(1L), any()))
                .thenReturn(
                        new ClubAdminFinanceSummaryAggregate(
                                10,
                                6,
                                4,
                                0,
                                2,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO));
        when(clubScheduleEventRepository.countPendingParticipationResponses(any(), any(), any()))
                .thenReturn(3L);
        when(clubEventParticipantRepository.countStartedEventAttendancePending(eq(1L), any()))
                .thenReturn(7L);

        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L,
                        11L,
                        List.of(
                                feature("TODO"),
                                feature("FINANCE"),
                                feature("SCHEDULE_MANAGE"),
                                feature("ATTENDANCE")),
                        Set.of("TODO", "FINANCE", "ATTENDANCE"));

        assertThat(result)
                .extractingByKeys("TODO", "FINANCE", "SCHEDULE_MANAGE", "ATTENDANCE")
                .containsExactly(
                        new ClubMoreWorkQueueService.FeatureQueueCounts(2, 1, 8, 2, true),
                        new ClubMoreWorkQueueService.FeatureQueueCounts(3, 1, 10, 2, true),
                        new ClubMoreWorkQueueService.FeatureQueueCounts(3, 0, 0, 0, true),
                        new ClubMoreWorkQueueService.FeatureQueueCounts(0, 0, 7, 0, true));
    }

    @Test
    void getQueueCounts_newOperations_memberCannotSeeOperatorCounts() {
        when(equipmentLoanRepository.countPending(1L, 11L)).thenReturn(1L);
        when(equipmentLoanRepository.countMemberActionable(eq(1L), eq(11L), any())).thenReturn(2L);
        when(equipmentLoanRepository.countOverdue(eq(1L), eq(11L), any())).thenReturn(3L);
        when(spaceReservationRepository.countPending(1L, 11L)).thenReturn(2L);
        when(spaceReservationRepository.countMemberUpcoming(eq(1L), eq(11L), any())).thenReturn(1L);
        when(spaceReservationRepository.countAwaitingCompletion(eq(1L), eq(11L), any()))
                .thenReturn(1L);
        when(groupBuyOrderRepository.countUserPending(1L, 11L)).thenReturn(2L);
        when(lostFoundClaimRepository.countByClubIdAndClaimantClubProfileIdAndStatusCode(
                        1L, 11L, "APPROVED"))
                .thenReturn(1L);

        var result =
                clubMoreWorkQueueService.getQueueCounts(1L, 11L, operationFeatures(), Set.of());

        assertThat(result)
                .extractingByKeys(
                        "EQUIPMENT_RENTAL",
                        "SPACE_RESERVATION",
                        "DOCUMENT_LIBRARY",
                        "GROUP_BUY",
                        "LOST_FOUND")
                .containsExactly(
                        new ClubMoreWorkQueueService.FeatureQueueCounts(6, 3, 0, 0, true),
                        new ClubMoreWorkQueueService.FeatureQueueCounts(4, 0, 0, 0, true),
                        ClubMoreWorkQueueService.FeatureQueueCounts.empty(),
                        new ClubMoreWorkQueueService.FeatureQueueCounts(2, 0, 0, 0, true),
                        new ClubMoreWorkQueueService.FeatureQueueCounts(1, 0, 0, 0, true));
    }

    @Test
    void getQueueCounts_newOperations_unauthorizedDoesNotQueryPrivateQueues() {
        clubMoreWorkQueueService.getQueueCounts(1L, 11L, operationFeatures(), Set.of());
        verifyNoInteractions(documentRecordRepository, groupBuyCampaignRepository);

        verify(groupBuyOrderRepository, never()).countAdminPending(any());
        verify(lostFoundClaimRepository, never()).countByClubIdAndStatusCodeIn(any(), any());
        verify(equipmentLoanRepository, never()).countAwaitingPickup(any());
    }

    @Test
    void getQueueCounts_newOperations_delegatedOperatorCountsOnlyGrantedDomain() {
        when(documentRecordRepository.countByClubIdAndDraftPendingTrueAndStatusCodeNot(
                        1L, "ARCHIVED"))
                .thenReturn(4L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L, 11L, operationFeatures(), Set.of("DOCUMENT_LIBRARY"));

        assertThat(result.values())
                .extracting(ClubMoreWorkQueueService.FeatureQueueCounts::adminPendingCount)
                .containsExactlyInAnyOrder(0, 0, 4, 0, 0);
    }

    @Test
    void getQueueCounts_disabledOperations_doesNotTouchDomainStorage() {
        clubMoreWorkQueueService.getQueueCounts(
                1L,
                11L,
                List.of(
                        feature("EQUIPMENT_RENTAL", false),
                        feature("SPACE_RESERVATION", false),
                        feature("DOCUMENT_LIBRARY", false),
                        feature("GROUP_BUY", false),
                        feature("LOST_FOUND", false)),
                Set.of(
                        "EQUIPMENT_RENTAL",
                        "SPACE_RESERVATION",
                        "DOCUMENT_LIBRARY",
                        "GROUP_BUY",
                        "LOST_FOUND"));
        verifyNoInteractions(
                equipmentLoanRepository,
                spaceReservationRepository,
                documentRecordRepository,
                groupBuyOrderRepository,
                groupBuyCampaignRepository,
                lostFoundClaimRepository);
    }

    @Test
    void getQueueCounts_mentoring_separatesOwnResponsesFromWaitingAndExpiredProposals() {
        when(mentoringEnrollmentRepository.countWaiting(1L, 11L)).thenReturn(2L);
        when(mentoringMatchRepository.countPendingResponse(eq(1L), eq(11L), any())).thenReturn(1L);
        when(mentoringMatchRepository.countActive(1L, 11L)).thenReturn(3L);
        when(mentoringEnrollmentRepository.countWaiting(1L, null)).thenReturn(5L);
        when(mentoringMatchRepository.countOverdue(eq(1L), any())).thenReturn(2L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L, 11L, List.of(feature("MENTORING")), Set.of("MENTORING"));

        assertThat(result.get("MENTORING"))
                .isEqualTo(ClubMoreWorkQueueService.FeatureQueueCounts.of(6, 0, 7, 2));
    }

    @Test
    void getQueueCounts_mentoringWithoutDelegation_neverReadsOtherParticipants() {
        clubMoreWorkQueueService.getQueueCounts(1L, 11L, List.of(feature("MENTORING")), Set.of());

        verify(mentoringEnrollmentRepository, never()).countWaiting(1L, null);
        verify(mentoringMatchRepository, never()).countOverdue(eq(1L), any());
        verify(mentoringMatchRepository, never()).countActive(1L, null);
    }

    @Test
    void getQueueCounts_disabledMentoring_neverReadsMentoringRecords() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("MENTORING", false)), Set.of("MENTORING"));
        verifyNoInteractions(mentoringEnrollmentRepository, mentoringMatchRepository);
    }

    @Test
    void getQueueCounts_benefits_separatesUsablePersonalRightsFromExpiredCleanup() {
        when(benefitIssuanceRepository.countPending(eq(1L), eq(11L), any())).thenReturn(2L);
        when(benefitIssuanceRepository.countPending(eq(1L), isNull(), any())).thenReturn(5L);
        when(benefitIssuanceRepository.countOverdue(eq(1L), any())).thenReturn(3L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L,
                        11L,
                        List.of(feature("MEMBERSHIP_BENEFIT")),
                        Set.of("MEMBERSHIP_BENEFIT"));

        assertThat(result.get("MEMBERSHIP_BENEFIT"))
                .isEqualTo(ClubMoreWorkQueueService.FeatureQueueCounts.of(2, 0, 5, 3));
    }

    @Test
    void getQueueCounts_benefitsWithoutDelegation_neverReadsOtherRecipients() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("MEMBERSHIP_BENEFIT")), Set.of());

        verify(benefitIssuanceRepository, never()).countPending(eq(1L), isNull(), any());
        verify(benefitIssuanceRepository, never()).countOverdue(eq(1L), any());
    }

    @Test
    void getQueueCounts_disabledBenefits_neverReadsIssuances() {
        clubMoreWorkQueueService.getQueueCounts(
                1L,
                11L,
                List.of(feature("MEMBERSHIP_BENEFIT", false)),
                Set.of("MEMBERSHIP_BENEFIT"));
        verifyNoInteractions(benefitIssuanceRepository);
    }

    @Test
    void getQueueCounts_sponsorships_separatesOwnDeliveryFromReviewAndClosing() {
        when(sponsorshipObligationRepository.countAssignedPending(eq(1L), eq(11L), any()))
                .thenReturn(3L);
        when(sponsorshipObligationRepository.countAssignedOverdue(eq(1L), eq(11L), any()))
                .thenReturn(1L);
        when(sponsorshipObligationRepository.countReviewPending(1L)).thenReturn(2L);
        when(sponsorshipObligationRepository.countUnsubmittedOverdue(eq(1L), any())).thenReturn(4L);
        when(sponsorshipAgreementRepository.countReadyToClose(eq(1L), any())).thenReturn(1L);
        when(sponsorshipObligationRepository.countOverdue(eq(1L), any())).thenReturn(5L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L, 11L, List.of(feature("SPONSORSHIP")), Set.of("SPONSORSHIP"));

        assertThat(result.get("SPONSORSHIP"))
                .isEqualTo(ClubMoreWorkQueueService.FeatureQueueCounts.of(3, 1, 7, 5));
    }

    @Test
    void getQueueCounts_sponsorshipsWithoutDelegation_neverReadsOtherDeliverables() {
        clubMoreWorkQueueService.getQueueCounts(1L, 11L, List.of(feature("SPONSORSHIP")), Set.of());

        verify(sponsorshipObligationRepository, never()).countReviewPending(1L);
        verify(sponsorshipObligationRepository, never()).countUnsubmittedOverdue(eq(1L), any());
        verify(sponsorshipObligationRepository, never()).countOverdue(eq(1L), any());

        verifyNoInteractions(sponsorshipAgreementRepository);
    }

    @Test
    void getQueueCounts_disabledSponsorships_neverReadsCooperationRecords() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("SPONSORSHIP", false)), Set.of("SPONSORSHIP"));
        verifyNoInteractions(sponsorshipAgreementRepository, sponsorshipObligationRepository);
    }

    @Test
    void getQueueCounts_volunteerHours_separatesOwnDraftsAndOtherMembersReview() {
        when(volunteerTimeClaimRepository.countOwnPending(1L, 11L)).thenReturn(3L);
        when(volunteerTimeClaimRepository.countReviewPending(1L, 11L)).thenReturn(4L);
        when(volunteerTimeClaimRepository.countReviewOverdue(eq(1L), eq(11L), any()))
                .thenReturn(2L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L, 11L, List.of(feature("VOLUNTEER_HOURS")), Set.of("VOLUNTEER_HOURS"));

        assertThat(result.get("VOLUNTEER_HOURS"))
                .isEqualTo(ClubMoreWorkQueueService.FeatureQueueCounts.of(3, 0, 4, 2));
    }

    @Test
    void getQueueCounts_volunteerHoursWithoutDelegation_neverReadsOtherMembersClaims() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("VOLUNTEER_HOURS")), Set.of());

        verify(volunteerTimeClaimRepository, never()).countReviewPending(1L, 11L);
        verify(volunteerTimeClaimRepository, never()).countReviewOverdue(eq(1L), eq(11L), any());
    }

    @Test
    void getQueueCounts_disabledVolunteerHours_neverReadsTimeClaims() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("VOLUNTEER_HOURS", false)), Set.of("VOLUNTEER_HOURS"));
        verifyNoInteractions(volunteerTimeClaimRepository);
    }

    @Test
    void getQueueCounts_lockers_separatesMemberResponseAndOperatorAttention() {
        when(lockerAllocationRepository.countOwnPending(eq(1L), eq(11L), any(), any()))
                .thenReturn(2L);
        when(lockerAllocationRepository.countOwnOverdue(eq(1L), eq(11L), any())).thenReturn(1L);
        when(lockerAllocationRepository.countAdminPending(eq(1L), any(), any())).thenReturn(7L);
        when(lockerAllocationRepository.countAdminOverdue(eq(1L), any(), any())).thenReturn(3L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L,
                        11L,
                        List.of(feature("LOCKER_ALLOCATION")),
                        Set.of("LOCKER_ALLOCATION"));

        assertThat(result.get("LOCKER_ALLOCATION"))
                .isEqualTo(ClubMoreWorkQueueService.FeatureQueueCounts.of(2, 1, 7, 3));
    }

    @Test
    void getQueueCounts_lockersWithoutDelegation_neverReadsOtherMembersAllocations() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("LOCKER_ALLOCATION")), Set.of());

        verify(lockerAllocationRepository, never()).countAdminPending(eq(1L), any(), any());
        verify(lockerAllocationRepository, never()).countAdminOverdue(eq(1L), any(), any());
    }

    @Test
    void getQueueCounts_disabledLockers_neverReadsAllocationRecords() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("LOCKER_ALLOCATION", false)), Set.of("LOCKER_ALLOCATION"));
        verifyNoInteractions(lockerAllocationRepository);
    }

    @Test
    void getQueueCounts_qualifications_separatesOwnApplicationsAndOtherMembersReview() {
        when(qualificationClaimRepository.countOwnPending(eq(1L), eq(11L), any())).thenReturn(3L);
        when(qualificationClaimRepository.countOwnOverdue(eq(1L), eq(11L), any())).thenReturn(1L);
        when(qualificationClaimRepository.countReviewPending(1L, 11L)).thenReturn(4L);
        when(qualificationClaimRepository.countReviewOverdue(eq(1L), eq(11L), any()))
                .thenReturn(2L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L,
                        11L,
                        List.of(feature("ACTIVITY_QUALIFICATION")),
                        Set.of("ACTIVITY_QUALIFICATION"));

        assertThat(result.get("ACTIVITY_QUALIFICATION"))
                .isEqualTo(ClubMoreWorkQueueService.FeatureQueueCounts.of(3, 1, 4, 2));
    }

    @Test
    void getQueueCounts_qualificationsWithoutDelegation_neverReadsOtherMembersClaims() {
        clubMoreWorkQueueService.getQueueCounts(
                1L, 11L, List.of(feature("ACTIVITY_QUALIFICATION")), Set.of());

        verify(qualificationClaimRepository, never()).countReviewPending(1L, 11L);
        verify(qualificationClaimRepository, never()).countReviewOverdue(eq(1L), eq(11L), any());
    }

    @Test
    void getQueueCounts_disabledQualifications_neverReadsRecognitionRecords() {
        clubMoreWorkQueueService.getQueueCounts(
                1L,
                11L,
                List.of(feature("ACTIVITY_QUALIFICATION", false)),
                Set.of("ACTIVITY_QUALIFICATION"));
        verifyNoInteractions(qualificationClaimRepository);
    }

    @org.junit.jupiter.api.BeforeEach
    void configureTransactions() {
        var manager =
                org.mockito.Mockito.mock(
                        org.springframework.transaction.PlatformTransactionManager.class);

        org.mockito.Mockito.lenient()
                .when(manager.getTransaction(any()))
                .thenAnswer(
                        invocation ->
                                new org.springframework.transaction.support
                                        .SimpleTransactionStatus());
        clubMoreWorkQueueService.configureSummaryTransaction(manager);
    }

    @Test
    void getQueueCounts_oneFeatureFails_keepsOtherFeatureUsable() {
        when(todoItemRepository.countActiveAssigned(1L, 11L))
                .thenThrow(new IllegalStateException("unavailable"));
        when(clubFeedbackRepository
                        .countByClubIdAndSubmitterClubProfileIdAndDeletedFalseAndStatusCodeIn(
                                eq(1L), eq(11L), any()))
                .thenReturn(3L);
        var result =
                clubMoreWorkQueueService.getQueueCounts(
                        1L, 11L, List.of(feature("TODO"), feature("FEEDBACK")), Set.of());

        assertThat(result)
                .containsEntry("TODO", ClubMoreWorkQueueService.FeatureQueueCounts.unavailable())
                .containsEntry(
                        "FEEDBACK", ClubMoreWorkQueueService.FeatureQueueCounts.of(3, 0, 0, 0));
    }

    private List<ClubFeatureResponse> operationFeatures() {
        return List.of(
                feature("EQUIPMENT_RENTAL"),
                feature("SPACE_RESERVATION"),
                feature("DOCUMENT_LIBRARY"),
                feature("GROUP_BUY"),
                feature("LOST_FOUND"));
    }

    private ClubFeatureResponse feature(String featureKey) {
        return feature(featureKey, true);
    }

    private ClubFeatureResponse feature(String featureKey, boolean enabled) {
        return new ClubFeatureResponse(
                featureKey,
                featureKey,
                null,
                "apps",
                "USER_AND_ADMIN",
                10,
                enabled,
                "/user/" + featureKey,
                "/admin/" + featureKey,
                List.of(),
                false,
                null,
                true,
                null);
    }
}
