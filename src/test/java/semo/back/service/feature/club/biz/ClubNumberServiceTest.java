package semo.back.service.feature.club.biz;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ClubPublicNumberRepository;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:club_number_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:club_number_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "logging.level.org.hibernate.SQL=WARN",
            "spring.jpa.show-sql=false"
        })
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClubNumberServiceTest {
    @Autowired ClubNumberService service;
    @Autowired ClubPublicNumberRepository numbers;
    @Autowired ClubRepository clubs;
    @Autowired PublicClubDiscoveryService discovery;

    @Autowired
    @Qualifier("pubTransactionManager")
    PlatformTransactionManager manager;

    @MockitoBean ClubNumberGenerator generator;
    TransactionTemplate tx;

    @BeforeEach
    void setup() {
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        numbers.deleteAll();
        clubs.deleteAll();
    }

    Club club(String name) {
        return clubs.saveAndFlush(
                Club.builder()
                        .name(name)
                        .active(true)
                        .visibilityStatus("PUBLIC")
                        .membershipPolicy("APPROVAL")
                        .regionScope("NATIONWIDE")
                        .regionLabel("전국")
                        .build());
    }

    @Test
    void assign_collision_retriesAndCommitsWithoutDamagingOriginal() {
        when(generator.next())
                .thenReturn("9999999999999999", "9999999999999999", "0000123412341234");
        Long first =
                tx.execute(
                        s -> {
                            var c = club("first");

                            service.assign(c.getClubId());

                            return c.getClubId();
                        });
        Long second =
                tx.execute(
                        s -> {
                            var c = club("second");

                            service.assign(c.getClubId());

                            return c.getClubId();
                        });

        assertThat(service.getAll(java.util.List.of(first, second)))
                .containsEntry(first, "9999999999999999")
                .containsEntry(second, "0000123412341234");
    }

    @Test
    void assign_exhaustion_rollsBackNewClub() {
        when(generator.next()).thenReturn("9999999999999999");

        tx.executeWithoutResult(s -> service.assign(club("existing").getClubId()));

        assertThatThrownBy(
                        () ->
                                tx.executeWithoutResult(
                                        s -> service.assign(club("rollback").getClubId())))
                .isInstanceOf(IllegalStateException.class);
        assertThat(clubs.findAll()).extracting(Club::getName).containsExactly("existing");
    }

    @Test
    void assign_alreadyAssigned_keepsNumber() {
        when(generator.next()).thenReturn("9999999999999999");
        Long id =
                tx.execute(
                        s -> {
                            var c = club("stable");

                            service.assign(c.getClubId());

                            return c.getClubId();
                        });

        clearInvocations(generator);

        assertThat(tx.<String>execute(s -> service.assign(id))).isEqualTo("9999999999999999");

        verifyNoInteractions(generator);
    }

    @Test
    void assign_concurrentCollision_bothClubsCommitWithDifferentNumbers() throws Exception {
        var calls = new AtomicInteger();
        var barrier = new CyclicBarrier(2);
        when(generator.next())
                .thenAnswer(
                        invocation -> {
                            int call = calls.incrementAndGet();

                            if (call <= 2) {
                                barrier.await(10, TimeUnit.SECONDS);

                                return "9999999999999999";
                            }

                            return "0000123412341234";
                        });

        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<String> create =
                    () -> tx.execute(s -> service.assign(club("concurrent").getClubId()));
            var first = pool.submit(create);
            var second = pool.submit(create);

            assertThat(
                            java.util.List.of(
                                    first.get(20, TimeUnit.SECONDS),
                                    second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("9999999999999999", "0000123412341234");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"9999999999999999", "0000123412341234"})
    void lookup_sixteenDigits_findsExactClubWithLeadingZeros(String number) {
        when(generator.next()).thenReturn(number);
        Long id =
                tx.execute(
                        s -> {
                            var c = club("공개");

                            service.assign(c.getClubId());

                            return c.getClubId();
                        });

        assertThat(discovery.getByNumber(number.replaceAll("(.{4})(?!$)", "$1 ")).clubId())
                .isEqualTo(id);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "12",
                "000000000012",
                "0000 0000 0012",
                "0000000000000000",
                "12345678901234567",
                "１２３４５６７８９０１２３４５６",
                "1234-5678-9012-3456"
            })
    void lookup_invalidNumber_rejectsWithoutIdFallback(String number) {
        assertThatThrownBy(() -> discovery.getByNumber(number))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PRIVATE", "CLOSED"})
    void lookup_unavailableClub_doesNotRevealClub(String state) {
        when(generator.next()).thenReturn("9999999999999999");

        tx.executeWithoutResult(
                s -> {
                    var c = club("숨김");

                    if (state.equals("CLOSED")) {
                        c.close();
                    } else {
                        org.springframework.test.util.ReflectionTestUtils.setField(
                                c, "visibilityStatus", "PRIVATE");
                    }

                    clubs.saveAndFlush(c);
                    service.assign(c.getClubId());
                });

        assertThatThrownBy(() -> discovery.getByNumber("9999999999999999"))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void generator_candidates_haveSixteenDigits() {
        var real = new ClubNumberGenerator();

        assertThat(java.util.stream.IntStream.range(0, 1000).mapToObj(i -> real.next()).toList())
                .allSatisfy(
                        n -> assertThat(n).matches("[0-9]{16}").isNotEqualTo("0000000000000000"));
    }
}
