package semo.back.service.feature.clubfeature.biz;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.repository.ClubMorePreferenceRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.vo.ClubFeatureResponse;
import semo.back.service.feature.position.biz.ClubPositionPermissionEvaluator;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClubMoreSummaryServiceTest {
    @Mock private ClubAccessResolver clubAccessResolver;

    @Mock private ClubFeatureService clubFeatureService;

    @Mock private ClubPositionPermissionEvaluator clubPositionPermissionEvaluator;

    @Mock private ClubMorePreferenceRepository clubMorePreferenceRepository;

    @Mock private ClubMoreWorkQueueService clubMoreWorkQueueService;

    @InjectMocks private ClubMoreSummaryService clubMoreSummaryService;

    @Test
    void getSummary_delegatedMemberReceivesOnlyViewableAdminTools() {
        Club club = mock(Club.class);
        ClubMember membership = mock(ClubMember.class);
        ClubProfile clubProfile = mock(ClubProfile.class);
        ClubAccessResolver.ClubAccess access = mock(ClubAccessResolver.ClubAccess.class);
        when(access.club()).thenReturn(club);
        when(access.membership()).thenReturn(membership);
        when(access.clubProfile()).thenReturn(clubProfile);
        when(access.isAdmin()).thenReturn(false);
        when(club.getClubId()).thenReturn(1L);
        when(club.getName()).thenReturn("권한 테스트 클럽");
        when(membership.getClubMemberId()).thenReturn(10L);
        when(clubProfile.getClubProfileId()).thenReturn(11L);
        when(clubAccessResolver.requireActiveMember(1L, "delegated-user")).thenReturn(access);
        when(clubFeatureService.getClubFeatures(1L, "delegated-user"))
                .thenReturn(
                        List.of(
                                feature("FINANCE", 10),
                                feature("TODO", 20),
                                feature("ROLE_MANAGEMENT", 30),
                                feature("TOURNAMENT_RECORD", 40),
                                feature("BRACKET", 50),
                                feature("ATTENDANCE", 60)));
        when(clubPositionPermissionEvaluator.getCapabilitiesForMember(1L, 10L))
                .thenReturn(
                        Set.of(
                                ClubPositionPermissionEvaluator.PERMISSION_FINANCE_VIEW,
                                ClubPositionPermissionEvaluator.PERMISSION_TODO_VIEW,
                                ClubPositionPermissionEvaluator.PERMISSION_TOURNAMENT_REVIEW,
                                ClubPositionPermissionEvaluator.PERMISSION_BRACKET_DELETE_ANY,
                                ClubPositionPermissionEvaluator.PERMISSION_ATTENDANCE_MANAGE));
        when(clubMorePreferenceRepository.findByClubIdAndClubProfileId(1L, 11L))
                .thenReturn(List.of());
        when(clubMoreWorkQueueService.getQueueCounts(
                        org.mockito.ArgumentMatchers.eq(1L),
                        org.mockito.ArgumentMatchers.eq(11L),
                        org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.anySet()))
                .thenReturn(java.util.Map.of());

        var response = clubMoreSummaryService.getSummary(1L, "delegated-user");

        assertThat(response.adminToolFeatureKeys())
                .containsExactly("FINANCE", "TODO", "TOURNAMENT_RECORD", "BRACKET", "ATTENDANCE");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(
            value = semo.back.service.feature.position.biz.ClubCapability.class,
            names = {
                "NOTICE_CREATE",
                "NOTICE_UPDATE_SELF",
                "NOTICE_DELETE_SELF",
                "SCHEDULE_CREATE",
                "SCHEDULE_UPDATE_SELF",
                "SCHEDULE_DELETE_SELF",
                "POLL_CREATE",
                "POLL_UPDATE_SELF",
                "POLL_DELETE_SELF",
                "EQUIPMENT_VIEW",
                "EQUIPMENT_MANAGE",
                "RESERVATION_VIEW",
                "RESERVATION_MANAGE",
                "DOCUMENT_VIEW",
                "DOCUMENT_MANAGE",
                "GROUP_BUY_VIEW",
                "GROUP_BUY_MANAGE",
                "LOST_FOUND_VIEW",
                "LOST_FOUND_MANAGE",
                "CONSUMABLE_VIEW",
                "CONSUMABLE_MANAGE",
                "MAINTENANCE_VIEW",
                "MAINTENANCE_MANAGE",
                "DUTY_VIEW",
                "DUTY_MANAGE",
                "CARPOOL_VIEW",
                "CARPOOL_MANAGE",
                "MENTORING_VIEW",
                "MENTORING_MANAGE",
                "BENEFIT_VIEW",
                "BENEFIT_MANAGE",
                "SPONSORSHIP_VIEW",
                "SPONSORSHIP_MANAGE",
                "VOLUNTEER_VIEW",
                "VOLUNTEER_MANAGE",
                "LOCKER_VIEW",
                "LOCKER_MANAGE",
                "QUALIFICATION_VIEW",
                "QUALIFICATION_MANAGE"
            })
    void getSummary_newOperationCapability_exposesOnlyItsOperatingQueue(
            semo.back.service.feature.position.biz.ClubCapability capability) {
        var club = mock(Club.class);
        var membership = mock(ClubMember.class);
        var profile = mock(ClubProfile.class);
        var access = mock(ClubAccessResolver.ClubAccess.class);
        when(access.club()).thenReturn(club);
        when(access.membership()).thenReturn(membership);
        when(access.clubProfile()).thenReturn(profile);
        when(club.getClubId()).thenReturn(1L);
        when(club.getName()).thenReturn("새 운영 도구");
        when(membership.getClubMemberId()).thenReturn(10L);
        when(profile.getClubProfileId()).thenReturn(11L);
        when(clubAccessResolver.requireActiveMember(1L, "delegate")).thenReturn(access);
        when(clubFeatureService.getClubFeatures(1L, "delegate"))
                .thenReturn(
                        List.of(
                                feature("NOTICE", 100),
                                feature("SCHEDULE_MANAGE", 110),
                                feature("POLL", 120),
                                feature("EQUIPMENT_RENTAL", 130),
                                feature("SPACE_RESERVATION", 140),
                                feature("DOCUMENT_LIBRARY", 150),
                                feature("GROUP_BUY", 160),
                                feature("LOST_FOUND", 170),
                                feature("CONSUMABLE_STOCK", 180),
                                feature("FACILITY_MAINTENANCE", 190),
                                feature("SHIFT_DUTY", 200),
                                feature("CARPOOL", 210),
                                feature("MENTORING", 220),
                                feature("MEMBERSHIP_BENEFIT", 230),
                                feature("SPONSORSHIP", 240),
                                feature("VOLUNTEER_HOURS", 250),
                                feature("LOCKER_ALLOCATION", 260),
                                feature("ACTIVITY_QUALIFICATION", 270)));
        when(clubPositionPermissionEvaluator.getCapabilitiesForMember(1L, 10L))
                .thenReturn(Set.of(capability));
        when(clubMorePreferenceRepository.findByClubIdAndClubProfileId(1L, 11L))
                .thenReturn(List.of());
        when(clubMoreWorkQueueService.getQueueCounts(
                        org.mockito.ArgumentMatchers.eq(1L),
                        org.mockito.ArgumentMatchers.eq(11L),
                        org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.anySet()))
                .thenReturn(java.util.Map.of());

        assertThat(clubMoreSummaryService.getSummary(1L, "delegate").adminToolFeatureKeys())
                .containsExactly(capability.featureKey());
    }

    private ClubFeatureResponse feature(String featureKey, int sortOrder) {
        return new ClubFeatureResponse(
                featureKey,
                featureKey,
                null,
                "apps",
                "USER_AND_ADMIN",
                sortOrder,
                true,
                "/user/" + featureKey,
                "/admin/" + featureKey,
                List.of(),
                false,
                null,
                true,
                null);
    }
}
