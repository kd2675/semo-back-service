package semo.back.service.feature.profile.biz;

import java.time.LocalDateTime;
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

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.PersonalAchievement;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.PersonalAchievementRepository;
import semo.back.service.database.pub.repository.PersonalBadgeReceiptRepository;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.BadgeAcknowledgement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class PersonalBadgeReceiptServiceTest {
    @Autowired private PersonalBadgeReceiptService service;
    @Autowired private PersonalAchievementRepository awards;
    @Autowired private PersonalBadgeReceiptRepository receipts;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    private ProfileUser me;

    @BeforeEach
    void setUp() {
        me =
                ProfileUser.builder()
                        .userKey(UUID.randomUUID().toString())
                        .displayName("뱃지 주인")
                        .build();
        em.persist(me);
    }

    private PersonalAchievement award(ProfileUser owner, String id) {
        var row =
                new PersonalAchievement(
                        owner.getProfileId(),
                        id,
                        "나의 뱃지",
                        "획득 당시 기준",
                        "TROPHY",
                        "JOIN",
                        "JOINED_CLUBS",
                        1,
                        1,
                        "개",
                        1,
                        "가입 기록",
                        LocalDateTime.of(2026, 9, 10, 12, 0));

        em.persist(row);
        em.flush();

        return row;
    }

    @Test
    void unseen_noAwards_doesNotCalculateOrCreateOwnership() {
        assertThat(service.unseen(me.getUserKey()).items()).isEmpty();
    }

    @Test
    void unseen_otherAccount_neverReturnsItsBadge() {
        var other =
                ProfileUser.builder()
                        .userKey(UUID.randomUUID().toString())
                        .displayName("다른 회원")
                        .build();

        em.persist(other);
        award(other, "first-club");

        assertThat(service.unseen(me.getUserKey()).totalCount()).isZero();
    }

    @Test
    void acknowledge_earnedBadge_disappearsAfterNewPersistenceContext() {
        award(me, "first-club");
        service.acknowledge(me.getUserKey(), new BadgeAcknowledgement(List.of("first-club")));
        em.flush();
        em.clear();

        assertThat(service.unseen(me.getUserKey()).items()).isEmpty();
    }

    @Test
    void acknowledge_repeatedRequest_preservesFirstReceipt() {
        var row = award(me, "first-club");

        service.acknowledge(me.getUserKey(), new BadgeAcknowledgement(List.of("first-club")));

        var first =
                receipts.findAllById(List.of(row.getPersonalAchievementId()))
                        .getFirst()
                        .getViewedAt();

        service.acknowledge(
                me.getUserKey(), new BadgeAcknowledgement(List.of("first-club", "first-club")));
        em.flush();
        em.clear();

        assertThat(receipts.findAllById(List.of(row.getPersonalAchievementId())))
                .singleElement()
                .extracting(r -> r.getViewedAt())
                .isEqualTo(first);
    }

    @Test
    void acknowledge_unknownBadge_rejectsWholeBatch() {
        award(me, "first-club");

        assertThatThrownBy(
                        () ->
                                service.acknowledge(
                                        me.getUserKey(),
                                        new BadgeAcknowledgement(
                                                List.of("first-club", "unearned"))))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void acknowledge_receipt_neverChangesPermanentSnapshot() {
        var before = award(me, "first-club");

        service.acknowledge(me.getUserKey(), new BadgeAcknowledgement(List.of("first-club")));
        em.flush();
        em.clear();

        assertThat(
                        awards.findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(
                                me.getProfileId()))
                .singleElement()
                .satisfies(
                        row ->
                                assertThat(
                                                List.of(
                                                        row.getPersonalAchievementId(),
                                                        row.getEarnedAt(),
                                                        row.getRewardType(),
                                                        row.getDescription()))
                                        .containsExactly(
                                                before.getPersonalAchievementId(),
                                                before.getEarnedAt(),
                                                "TROPHY",
                                                "획득 당시 기준"));
    }

    @Test
    void acknowledge_oneBatch_keepsLaterArrivalsUnseen() {
        award(me, "first-club");
        service.acknowledge(me.getUserKey(), new BadgeAcknowledgement(List.of("first-club")));
        award(me, "first-meeting");

        assertThat(service.unseen(me.getUserKey()).items())
                .extracting(c -> c.id())
                .containsExactly("first-meeting");
    }

    @Test
    void unseen_largeCollection_isBoundedAndReportsRemaining() {
        for (int i = 0; i < 24; i++) {
            award(me, "retired-badge-" + i);
        }

        var inbox = service.unseen(me.getUserKey());

        assertThat(List.of(inbox.items().size(), inbox.totalCount(), inbox.hasNext()))
                .containsExactly(20, 24L, true);
    }
}
