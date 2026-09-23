package semo.back.service.feature.profile.biz;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.feature.profile.vo.ProfileBadgeContracts.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class PersonalProfileBadgeServiceTest {
    @Autowired private PersonalProfileBadgeService service;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    private ProfileUser me;
    private ProfileUser viewer;

    @BeforeEach
    void setUp() {
        me = user("뱃지 주인");
        viewer = user("다른 회원");

        for (String id : List.of("first-club", "first-meeting", "five-meetings", "ten-meetings")) {
            award(me, id);
        }
    }

    private ProfileUser user(String name) {
        var row =
                ProfileUser.builder()
                        .userKey(UUID.randomUUID().toString())
                        .displayName(name)
                        .build();

        em.persist(row);

        return row;
    }

    private void award(ProfileUser owner, String id) {
        em.persist(
                new PersonalAchievement(
                        owner.getProfileId(),
                        id,
                        "성취 " + id,
                        "공개하지 않는 상세 기록",
                        "TROPHY",
                        "JOIN",
                        "JOINED_CLUBS",
                        1,
                        1,
                        "개",
                        1,
                        "공개하지 않는 활동 근거",
                        LocalDateTime.of(2026, 9, 10, 12, 0)));
        em.flush();
    }

    private void select(String... ids) {
        service.update(me.getUserKey(), new UpdateFeaturedBadges(List.of(ids)));
    }

    private List<Badge> published() {
        return service.lookup(
                        viewer.getUserKey(),
                        new Lookup(List.of(new Target(TargetType.PROFILE, me.getProfileId()))))
                .getFirst()
                .badges();
    }

    @Test
    void lookup_noSelection_doesNotPublishOwnedAwards() {
        assertThat(published()).isEmpty();
    }

    @Test
    void lookup_privateTrophyShelf_doesNotBecomePublic() {
        em.persist(
                PersonalShowcase.builder()
                        .profileId(me.getProfileId())
                        .featuredChallengeIds("first-club")
                        .build());

        assertThat(published()).isEmpty();
    }

    @Test
    void update_threeOwnedBadges_preservesSelectionOrderAcrossReload() {
        select("five-meetings", "first-club", "first-meeting");
        em.flush();
        em.clear();

        assertThat(published())
                .extracting(Badge::id)
                .containsExactly("five-meetings", "first-club", "first-meeting");
    }

    @Test
    void update_reorderOnly_usesNewOrderWithoutDuplicateSlots() {
        select("first-club", "first-meeting");
        select("first-meeting", "first-club");
        em.flush();
        em.clear();

        assertThat(published())
                .extracting(Badge::id)
                .containsExactly("first-meeting", "first-club");
    }

    @Test
    void update_fourBadges_rejectsSelection() {
        assertThatThrownBy(
                        () ->
                                select(
                                        "first-club",
                                        "first-meeting",
                                        "five-meetings",
                                        "ten-meetings"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void update_duplicateBadge_rejectsSelection() {
        assertThatThrownBy(() -> select("first-club", "first-club"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void update_unearnedBadge_rejectsSelection() {
        assertThatThrownBy(() -> select("hundred-meetings"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void update_otherAccountsAward_cannotBeSelected() {
        assertThatThrownBy(
                        () ->
                                service.update(
                                        viewer.getUserKey(),
                                        new UpdateFeaturedBadges(List.of("first-club"))))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void update_clearSelection_removesPublicDisplay() {
        select("first-club", "first-meeting");
        select();

        assertThat(published()).isEmpty();
    }

    @Test
    void update_clearSelection_preservesPermanentOwnership() {
        select("first-club");
        select();

        assertThat(
                        em.createQuery(
                                        "select count(a) from PersonalAchievement a where a.profileId = :id",
                                        Long.class)
                                .setParameter("id", me.getProfileId())
                                .getSingleResult())
                .isEqualTo(4L);
    }

    @Test
    void update_retiredOwnedBadge_remainsSelectable() {
        award(me, "retired-award");
        select("retired-award");

        assertThat(published()).extracting(Badge::id).containsExactly("retired-award");
    }

    @Test
    void lookup_unknownTarget_returnsNoIdentityInformation() {
        assertThat(
                        service.lookup(
                                viewer.getUserKey(),
                                new Lookup(
                                        List.of(new Target(TargetType.PROFILE, Long.MAX_VALUE)))))
                .containsExactly(new LookupResult(TargetType.PROFILE, Long.MAX_VALUE, List.of()));
    }

    @Test
    void lookup_overOneHundredTargets_rejectsRequest() {
        var targets =
                IntStream.rangeClosed(1, 101)
                        .mapToObj(i -> new Target(TargetType.PROFILE, (long) i))
                        .toList();

        assertThatThrownBy(() -> service.lookup(viewer.getUserKey(), new Lookup(targets)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void lookup_unauthenticatedProfile_isRejected() {
        assertThatThrownBy(
                        () ->
                                service.lookup(
                                        "missing-user",
                                        new Lookup(
                                                List.of(
                                                        new Target(
                                                                TargetType.PROFILE,
                                                                me.getProfileId())))))
                .isInstanceOf(SemoException.UnauthorizedException.class);
    }

    @Test
    void lookup_publicPayload_containsOnlyDecorationFields() {
        assertThat(
                        List.of(Badge.class.getRecordComponents()).stream()
                                .map(java.lang.reflect.RecordComponent::getName))
                .containsExactly("id", "title", "category", "tier");
    }

    @Test
    void lookup_clubProfileAndMembership_resolveSameAccountWithoutExposingMapping() {
        var club =
                Club.builder()
                        .name("프로필 표시 검증")
                        .active(true)
                        .visibilityStatus("PRIVATE")
                        .membershipPolicy("APPROVAL")
                        .regionScope("NATIONWIDE")
                        .regionLabel("전국")
                        .build();

        em.persist(club);

        var member =
                ClubMember.builder()
                        .clubId(club.getClubId())
                        .profileId(me.getProfileId())
                        .roleCode("MEMBER")
                        .membershipStatus("ACTIVE")
                        .build();

        em.persist(member);

        var profile =
                ClubProfile.builder()
                        .clubMemberId(member.getClubMemberId())
                        .displayName("모임에서 쓰는 이름")
                        .build();

        em.persist(profile);
        select("first-club");

        var targets =
                List.of(
                        new Target(TargetType.CLUB_PROFILE, profile.getClubProfileId()),
                        new Target(TargetType.CLUB_MEMBER, member.getClubMemberId()));

        assertThat(service.lookup(viewer.getUserKey(), new Lookup(targets)))
                .extracting(result -> result.badges().stream().map(Badge::id).toList())
                .containsExactly(List.of("first-club"), List.of("first-club"));
    }
}
