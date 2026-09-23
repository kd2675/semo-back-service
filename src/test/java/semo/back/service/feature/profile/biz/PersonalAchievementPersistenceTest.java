package semo.back.service.feature.profile.biz;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.PersonalAchievementRepository;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.Challenge;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class PersonalAchievementPersistenceTest {
    @Autowired private PersonalAchievementService collection;
    @Autowired private PersonalAchievementAwardService issuance;
    @Autowired private PersonalAchievementRepository awards;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    private ProfileUser me;
    private Club club;
    private ClubProfile member;

    @BeforeEach
    void setUp() {
        me =
                save(
                        ProfileUser.builder()
                                .userKey(UUID.randomUUID().toString())
                                .displayName("보관 주인")
                                .build());
        club =
                save(
                        Club.builder()
                                .name("과거 모임")
                                .visibilityStatus("PRIVATE")
                                .membershipPolicy("APPROVAL")
                                .regionScope("NATIONWIDE")
                                .regionLabel("전국")
                                .active(true)
                                .build());

        var membership =
                save(
                        ClubMember.builder()
                                .clubId(club.getClubId())
                                .profileId(me.getProfileId())
                                .roleCode("MEMBER")
                                .membershipStatus("ACTIVE")
                                .joinedAt(now().minusYears(1))
                                .build());

        member =
                save(
                        ClubProfile.builder()
                                .clubMemberId(membership.getClubMemberId())
                                .displayName("보관 주인")
                                .build());
    }

    @Test
    void acquisition_firstEligibleRead_persistsSnapshotInDatabase() {
        collection.calculate(me.getProfileId());
        em.flush();
        em.clear();

        assertThat(
                        awards.findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(
                                me.getProfileId()))
                .singleElement()
                .satisfies(
                        a ->
                                assertThat(
                                                List.of(
                                                        a.getChallengeId(),
                                                        a.getMetricKey(),
                                                        a.getEarnedValue(),
                                                        a.getCriteriaVersion(),
                                                        a.getEarnedAt() != null))
                                        .containsExactly(
                                                "first-club", "JOINED_CLUBS", 1L, 1, true));
    }

    @Test
    void acquisition_repeatedReads_preserveIdentityAndFirstRecordedTime() {
        issuance.synchronize(List.of(me.getProfileId()));

        var before =
                awards.findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(me.getProfileId())
                        .getFirst();
        var original =
                List.of(
                        before.getPersonalAchievementId(),
                        before.getEarnedAt(),
                        before.getEarnedValue());

        issuance.synchronize(List.of(me.getProfileId()));
        em.flush();
        em.clear();

        assertThat(
                        awards.findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(
                                me.getProfileId()))
                .extracting(
                        a ->
                                List.of(
                                        a.getPersonalAchievementId(),
                                        a.getEarnedAt(),
                                        a.getEarnedValue()))
                .containsExactly(original);
    }

    @Test
    void acquisition_cancelledSource_keepsTrophyAndLiveStatisticsSeparate() {
        var event = attendance();
        var original = reward("first-meeting");

        em.createNativeQuery(
                        "update club_schedule_event set event_status = 'CANCELLED' where event_id = :id")
                .setParameter("id", event.getEventId())
                .executeUpdate();
        em.clear();

        var after = collection.calculate(me.getProfileId());

        assertThat(
                        List.of(
                                after.stats().attendanceCount(),
                                after.challenges().stream()
                                        .filter(c -> c.id().equals("first-meeting"))
                                        .findFirst()
                                        .orElseThrow()))
                .containsExactly(0L, original);
    }

    @Test
    void acquisition_deletedClubAndMembership_stillBelongsToAccount() {
        var original = reward("first-club");

        em.remove(member);
        em.flush();
        em.remove(em.find(ClubMember.class, member.getClubMemberId()));
        em.flush();
        em.remove(club);
        em.flush();
        em.clear();

        assertThat(reward("first-club")).isEqualTo(original);
    }

    @Test
    void acquisition_revokedVolunteer_keepsEarnedAwardWithoutGrantingNextTier() {
        var claim =
                save(
                        VolunteerTimeClaim.builder()
                                .clubId(club.getClubId())
                                .clubProfileId(member.getClubProfileId())
                                .memberName("나")
                                .activityTitle("나눔")
                                .description("확인됨")
                                .startsAt(now().minusDays(1))
                                .endsAt(now())
                                .recordedMinutes(60)
                                .evidenceText("확인")
                                .statusCode("APPROVED")
                                .build());

        issuance.synchronize(List.of(me.getProfileId()));
        em.createNativeQuery(
                        "update volunteer_time_claim set status_code = 'REVERSED' where volunteer_time_claim_id = :id")
                .setParameter("id", claim.getVolunteerTimeClaimId())
                .executeUpdate();
        em.clear();

        assertThat(
                        collection.calculate(me.getProfileId()).challenges().stream()
                                .filter(c -> c.category().equals("VOLUNTEER") && c.achieved())
                                .map(Challenge::id))
                .containsExactly("first-volunteer");
    }

    @Test
    void acquisition_preexistingInvalidActivity_doesNotInventHistoricalAward() {
        var event = attendance();

        em.createNativeQuery(
                        "update club_schedule_event set event_status = 'CANCELLED' where event_id = :id")
                .setParameter("id", event.getEventId())
                .executeUpdate();
        em.clear();

        assertThat(reward("first-meeting").earnedAt()).isNull();
    }

    @Test
    void acquisition_changedCatalog_preservesOriginalTitleThresholdAndEvidence() {
        var recorded = now().minusDays(5);

        save(
                new PersonalAchievement(
                        me.getProfileId(),
                        "first-club",
                        "옛 이름",
                        "획득 당시 기준",
                        "TROPHY",
                        "JOIN",
                        "JOINED_CLUBS",
                        3,
                        3,
                        "개",
                        2,
                        "옛 근거",
                        recorded));

        var trophy = reward("first-club");

        assertThat(
                        List.of(
                                trophy.title(),
                                trophy.target(),
                                trophy.current(),
                                trophy.rewardType(),
                                trophy.description(),
                                trophy.earnedAt()))
                .containsExactly("옛 이름", 3L, 3L, "TROPHY", "획득 당시 기준", recorded);
    }

    @Test
    void acquisition_retiredCatalogEntry_remainsVisible() {
        save(
                new PersonalAchievement(
                        me.getProfileId(),
                        "retired-achievement",
                        "지난 시즌",
                        "지난 시즌의 기록",
                        "MEDAL",
                        "JOIN",
                        "JOINED_CLUBS",
                        1,
                        1,
                        "개",
                        1,
                        "지난 기준",
                        now()));

        assertThat(reward("retired-achievement").achieved()).isTrue();
    }

    @Test
    void acquisition_otherAccount_cannotInheritOwnersTrophy() {
        issuance.synchronize(List.of(me.getProfileId()));

        var other =
                save(
                        ProfileUser.builder()
                                .userKey(UUID.randomUUID().toString())
                                .displayName("다른 계정")
                                .build());

        assertThat(collection.calculate(other.getProfileId()).challenges())
                .noneMatch(Challenge::achieved);
    }

    @Test
    void acquisition_oldActivities_recordFirstVerificationDateWithoutBackdating() {
        var start = now().minusSeconds(1);

        issuance.synchronize(List.of(me.getProfileId()));

        assertThat(reward("first-club").earnedAt()).isBetween(start, now().plusSeconds(1));
    }

    private Challenge reward(String id) {
        return collection.calculate(me.getProfileId()).challenges().stream()
                .filter(c -> c.id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    private ClubScheduleEvent attendance() {
        var event =
                save(
                        ClubScheduleEvent.builder()
                                .clubId(club.getClubId())
                                .authorClubProfileId(member.getClubProfileId())
                                .title("지난 일정")
                                .categoryKey("OTHER")
                                .startAt(now().minusDays(1))
                                .eventStatus("ACTIVE")
                                .visibilityStatus("PUBLIC")
                                .build());

        save(
                ClubEventParticipant.builder()
                        .eventId(event.getEventId())
                        .clubProfileId(member.getClubProfileId())
                        .participationStatus("GOING")
                        .attendanceStatus("PRESENT")
                        .verifiedByClubProfileId(member.getClubProfileId())
                        .build());

        return event;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    private <T> T save(T row) {
        em.persist(row);
        em.flush();

        return row;
    }
}
