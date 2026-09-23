package semo.back.service.feature.profile.biz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;

class PersonalShowcaseReadTest {
    @Test
    void applicant_trophiesOnly_doesNotQueryActivityLedgersOrAttemptIssuance() {
        var profiles = mock(ProfileUserRepository.class);
        var requests = mock(ClubJoinRequestRepository.class);
        var shares = mock(ClubJoinRequestShowcaseRepository.class);
        var records = mock(PersonalRecordRepository.class);
        var progress = mock(PersonalAchievementProgressService.class);
        var issuance = mock(PersonalAchievementAwardService.class);
        var awards = mock(PersonalAchievementRepository.class);
        var achievements = new PersonalAchievementService(records, issuance, awards, progress);
        var service =
                new PersonalShowcaseService(
                        profiles,
                        mock(PersonalShowcaseRepository.class),
                        requests,
                        shares,
                        achievements,
                        mock(ClubAccessResolver.class),
                        mock(ClubFeatureService.class),
                        mock(PersonalProfileBadgeService.class));
        when(requests.findByClubJoinRequestIdAndClubId(2L, 3L))
                .thenReturn(
                        Optional.of(
                                ClubJoinRequest.builder()
                                        .clubJoinRequestId(2L)
                                        .clubId(3L)
                                        .profileId(1L)
                                        .requestStatus("PENDING")
                                        .build()));
        when(profiles.findById(1L))
                .thenReturn(
                        Optional.of(
                                ProfileUser.builder().profileId(1L).displayName("신청자").build()));
        when(shares.findById(2L))
                .thenReturn(
                        Optional.of(
                                ClubJoinRequestShowcase.builder()
                                        .clubJoinRequestId(2L)
                                        .sharedChallengeIds("retired-trophy")
                                        .shareActivitySummary(false)
                                        .build()));
        when(awards.findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(1L))
                .thenReturn(
                        List.of(
                                new PersonalAchievement(
                                        1L,
                                        "retired-trophy",
                                        "옛 트로피",
                                        "보존된 설명",
                                        "TROPHY",
                                        "JOIN",
                                        "JOINED_CLUBS",
                                        1,
                                        1,
                                        "개",
                                        1,
                                        "기존 근거",
                                        LocalDateTime.of(2026, 9, 1, 10, 0))));

        var response = service.getApplicant(3L, 2L, "admin");

        assertThat(response.trophies().getFirst().title()).isEqualTo("옛 트로피");

        verifyNoInteractions(records, progress, issuance);
    }
}
