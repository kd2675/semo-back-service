package semo.back.service.support;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.Advised;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubMember;
import semo.back.service.database.pub.entity.ClubProfile;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubProfileRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.DashboardWidgetCatalogRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.database.pub.repository.FeaturePermissionCatalogRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.database.pub.repository.TodoItemRepository;
import semo.back.service.feature.club.biz.ClubAdminMemberService;
import semo.back.service.feature.club.biz.ClubMembershipService;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.club.vo.UpdateClubAdminMemberStatusRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.biz.ClubMoreSummaryService;
import semo.back.service.feature.clubfeature.vo.ClubMoreFeatureStatusResponse;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real transactions and row locks in a disposable database with a bounded read pool. */
@SpringBootTest(properties = {
    "database.datasource.pub.master.url=jdbc:h2:mem:semo_boundaries;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
    "database.datasource.pub.slave1.url=jdbc:h2:mem:semo_boundaries;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
    "database.datasource.pub.slave1.configure.maximum-pool-size=4",
    "database.datasource.pub.slave1.configure.minimum-idle=4",
    "database.datasource.pub.slave1.configure.connection-timeout=1000",
    "spring.jpa.show-sql=false",
    "logging.level.org.hibernate.SQL=OFF",
    "logging.level.org.hibernate.orm.jdbc.bind=OFF"
})
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClubTransactionBoundaryTest {
    @Autowired private ClubService clubs;
    @Autowired private ClubAdminMemberService administration;
    @Autowired private ClubMembershipService memberships;
    @Autowired private ClubRepository clubRepository;
    @Autowired private ProfileUserRepository profiles;
    @Autowired private ClubMemberRepository members;
    @Autowired private ClubProfileRepository clubProfiles;
    @Autowired private FeatureCatalogRepository catalogs;
    @Autowired private DashboardWidgetCatalogRepository widgets;
    @Autowired private FeaturePermissionCatalogRepository permissions;
    @Autowired private ClubFeatureService features;
    @Autowired private ClubMoreSummaryService summaries;
    @Autowired private ClubAccessResolver access;
    @Autowired private TodoItemRepository todos;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    private String ownerKey;
    private Long clubId;

    @BeforeEach
    void setUp() {
        TestCatalogSeeder.seedFeatureCatalogs(catalogs);
        TestCatalogSeeder.seedDashboardWidgetCatalogs(widgets);
        TestCatalogSeeder.seedPositionPermissions(permissions);
        ownerKey = UUID.randomUUID().toString();
        clubId = clubs.createClub(ownerKey, "운영자",
                new CreateClubRequest("트랜잭션 검증", null, "OTHER", "PUBLIC", "OPEN", null))
                .clubId();
        features.updateClubFeatures(clubId, ownerKey,
                new UpdateClubFeaturesRequest(List.of("TODO", "FEEDBACK")));
    }

    @Test
    void updateMemberStatus_concurrentWithdrawal_completesWithoutDeadlock() throws Exception {
        var target = profiles.save(ProfileUser.builder()
                .userKey(UUID.randomUUID().toString()).displayName("회원").build());
        var member = members.save(ClubMember.builder().clubId(clubId)
                .profileId(target.getProfileId()).roleCode("MEMBER")
                .membershipStatus("ACTIVE").joinedAt(LocalDateTime.now()).build());
        clubProfiles.save(ClubProfile.builder().clubMemberId(member.getClubMemberId())
                .displayName("회원").build());
        var clubLocked = new CountDownLatch(1);
        var adminWaitingForClub = new CountDownLatch(1);
        var withdrawThread = new AtomicReference<Thread>();
        var adminThread = new AtomicReference<Thread>();
        MethodInterceptor gate = invocation -> {
            if (!invocation.getMethod().getName().equals("findForUpdate")) {
                return invocation.proceed();
            }
            if (Thread.currentThread() == adminThread.get()) {
                adminWaitingForClub.countDown();
            }
            Object result = invocation.proceed();
            if (Thread.currentThread() == withdrawThread.get()) {
                clubLocked.countDown();
                await(adminWaitingForClub);
            }
            return result;
        };
        var advised = (Advised) clubRepository;
        advised.addAdvice(0, gate);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var withdrawal = executor.submit(() -> {
                withdrawThread.set(Thread.currentThread());
                memberships.withdraw(clubId, target.getUserKey(),
                        new ClubMembershipService.Withdraw(true, null, false));
            });
            var update = executor.submit(() -> {
                adminThread.set(Thread.currentThread());
                await(clubLocked);
                // Withdrawal wins the club lock; the later update must use the committed state.
                assertThatThrownBy(() -> administration.updateMemberStatus(
                        clubId, member.getClubMemberId(), ownerKey,
                        new UpdateClubAdminMemberStatusRequest("DORMANT")))
                        .isInstanceOf(SemoException.ValidationException.class)
                        .hasMessage("탈퇴한 회원은 직접 다시 가입해야 합니다.");
            });
            withdrawal.get(15, TimeUnit.SECONDS);
            update.get(15, TimeUnit.SECONDS);
        } finally {
            advised.removeAdvice(gate);
        }
        assertThat(members.findById(member.getClubMemberId()).orElseThrow().getMembershipStatus())
                .isEqualTo("WITHDRAWN");
    }

    @Test
    void getSummary_fourConcurrentRequestsWithFourConnections_keepsQueuesAvailable()
            throws Exception {
        var ready = new CyclicBarrier(4);
        var paused = ThreadLocal.withInitial(() -> false);
        MethodInterceptor gate = invocation -> {
            Object result = invocation.proceed();
            if (invocation.getMethod().getName().equals("requireActiveMember") && !paused.get()) {
                paused.set(true);
                ready.await(10, TimeUnit.SECONDS);
            }
            return result;
        };
        var advised = (Advised) access;
        advised.addAdvice(0, gate);
        var statuses = new ArrayList<ClubMoreFeatureStatusResponse>();
        try (var executor = Executors.newFixedThreadPool(4)) {
            var requests = new ArrayList<Future<List<ClubMoreFeatureStatusResponse>>>();
            for (int i = 0; i < 4; i++) {
                requests.add(executor.submit(() -> summaries.getSummary(clubId, ownerKey)
                        .featureStatuses()));
            }
            for (var request : requests) {
                statuses.addAll(request.get(20, TimeUnit.SECONDS));
            }
        } finally {
            advised.removeAdvice(gate);
        }
        assertThat(statuses).isNotEmpty().allMatch(ClubMoreFeatureStatusResponse::queueAvailable);
    }

    @Test
    void getSummary_oneFeatureSqlFailure_keepsOtherFeatureAvailable() {
        MethodInterceptor failTodo = invocation -> {
            if (invocation.getMethod().getName().equals("countActiveForAdmin")) {
                // A real SQL failure marks this feature's JPA transaction for rollback.
                return em.createNativeQuery("select missing_column from missing_more_summary_probe")
                        .getSingleResult();
            }
            return invocation.proceed();
        };
        var advised = (Advised) todos;
        advised.addAdvice(0, failTodo);
        try {
            var result = summaries.getSummary(clubId, ownerKey).featureStatuses();
            assertThat(result.stream()
                    .filter(status -> List.of("TODO", "FEEDBACK").contains(status.featureKey()))
                    .collect(Collectors.toMap(
                            ClubMoreFeatureStatusResponse::featureKey,
                            ClubMoreFeatureStatusResponse::queueAvailable)))
                    .containsEntry("TODO", false).containsEntry("FEEDBACK", true);
        } finally {
            advised.removeAdvice(failTodo);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("Concurrent service did not reach the expected lock");
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }
}
