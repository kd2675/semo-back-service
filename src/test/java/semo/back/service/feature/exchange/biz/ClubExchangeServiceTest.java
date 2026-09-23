package semo.back.service.feature.exchange.biz;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

import java.time.*;
import java.util.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.exchange.vo.ExchangeDtos.*;
import semo.back.service.feature.publiccontent.biz.ClubPublicContentService;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:exchange_service_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:exchange_service_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "logging.level.org.hibernate.SQL=WARN",
            "spring.jpa.show-sql=false"
        })
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClubExchangeServiceTest {
    @Autowired ClubExchangeService service;
    @Autowired ClubRepository clubs;
    @Autowired semo.back.service.feature.club.biz.ClubNumberService numbers;
    @Autowired ProfileUserRepository users;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubFeatureRepository activations;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ExchangeParticipationRepository participants;
    @Autowired ClubExchangeRepository exchanges;
    @Autowired ClubNotificationRepository notifications;
    @Autowired ClubPublicContentService feed;
    Long host, b, c, d;
    String hostKey, bKey, cKey, dKey, member;

    LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    @BeforeEach
    void setup() {
        seedFeatureCatalogs(catalog);
        hostKey = "h" + UUID.randomUUID();
        bKey = "b" + UUID.randomUUID();
        cKey = "c" + UUID.randomUUID();
        dKey = "d" + UUID.randomUUID();
        member = "m" + UUID.randomUUID();
        host = club("주최", hostKey);
        b = club("참가B", bKey);
        c = club("참가C", cKey);
        d = club("무관D", dKey);
        join(host, member, "MEMBER");
    }

    Long club(String name, String key) {
        var id =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name(name)
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("APPROVAL")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .active(true)
                                        .build())
                        .getClubId();

        numbers.assign(id);
        join(id, key, "OWNER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(id)
                        .featureKey("CLUB_EXCHANGE")
                        .enabled(true)
                        .sortOrder(0)
                        .build());

        return id;
    }

    void join(Long club, String key, String role) {
        var u = users.saveAndFlush(ProfileUser.builder().userKey(key).displayName(key).build());
        var m =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(club)
                                .profileId(u.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(now())
                                .build());

        profiles.saveAndFlush(
                ClubProfile.builder().clubMemberId(m.getClubMemberId()).displayName(key).build());
    }

    Input input() {
        return new Input(
                UUID.randomUUID().toString(),
                "합동 친선전",
                "공개 소개",
                "운동장",
                now().plusDays(5).withNano(0),
                now().plusDays(5).plusHours(2).withNano(0),
                null);
    }

    Item create() {
        return service.create(host, hostKey, input());
    }

    Item apply(Item e, Long club, String key) {
        return service.join(
                club, e.exchangeId(), key, new Join(null, "비공개 신청 " + club, e.revision()), false);
    }

    Item invite(Item e, Long target) {
        return service.join(
                host, e.exchangeId(), hostKey, new Join(target, "초대 내용", e.revision()), true);
    }

    Item approve(Item e, Long target) {
        var p = participants.findByExchangeIdAndClubId(e.exchangeId(), target).orElseThrow();

        return service.respond(
                host,
                e.exchangeId(),
                p.getParticipationId(),
                hostKey,
                "approve",
                new Command(p.getRevision(), ""));
    }

    @Test
    void apply_multipleClubs_confirmationIsIndependent() {
        var e = create();

        apply(e, b, bKey);
        apply(e, c, cKey);
        approve(e, b);

        assertThat(service.detail(c, e.exchangeId(), cKey, true).participation().status())
                .isEqualTo("PENDING");
    }

    @Test
    void apply_afterAnotherConfirmation_stillAllowed() {
        var e = create();

        apply(e, b, bKey);
        approve(e, b);

        assertThat(apply(e, c, cKey).participation().status()).isEqualTo("PENDING");
    }

    @Test
    void apply_twoClubsApproved_countsBoth() {
        var e = create();

        apply(e, b, bKey);
        apply(e, c, cKey);
        approve(e, b);

        assertThat(approve(e, c).confirmedCount()).isEqualTo(2);
    }

    @Test
    void invite_recipientAccepts_directlyConfirmed() {
        var e = create();

        invite(e, b);

        var p = service.detail(b, e.exchangeId(), bKey, true).participation();

        assertThat(
                        service.respond(
                                        b,
                                        e.exchangeId(),
                                        p.participationId(),
                                        bKey,
                                        "approve",
                                        new Command(p.revision(), ""))
                                .participation()
                                .status())
                .isEqualTo("CONFIRMED");
    }

    @Test
    void invite_afterOtherConfirmed_canInviteMore() {
        var e = create();

        apply(e, b, bKey);
        approve(e, b);
        invite(e, c);

        assertThat(service.detail(c, e.exchangeId(), cKey, true).participation().status())
                .isEqualTo("PENDING");
    }

    @Test
    void application_selfApprove_rejected() {
        var e = apply(create(), b, bKey);

        assertThatThrownBy(
                        () ->
                                service.respond(
                                        b,
                                        e.exchangeId(),
                                        e.participation().participationId(),
                                        bKey,
                                        "approve",
                                        new Command(1L, "")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void invitation_hostApprove_rejected() {
        var e = create();

        invite(e, b);

        var p = participants.findByExchangeIdAndClubId(e.exchangeId(), b).orElseThrow();

        assertThatThrownBy(
                        () ->
                                service.respond(
                                        host,
                                        e.exchangeId(),
                                        p.getParticipationId(),
                                        hostKey,
                                        "approve",
                                        new Command(1L, "")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void response_unrelatedClub_rejected() {
        var e = apply(create(), b, bKey);

        assertThatThrownBy(
                        () ->
                                service.respond(
                                        d,
                                        e.exchangeId(),
                                        e.participation().participationId(),
                                        dKey,
                                        "approve",
                                        new Command(1L, "")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void request_regularMember_forbidden() {
        var e = service.create(b, bKey, input());

        assertThatThrownBy(() -> apply(e, host, member))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void request_spoofedClubMembership_forbidden() {
        var e = create();

        assertThatThrownBy(() -> apply(e, b, dKey)).isInstanceOf(SemoException.class);
    }

    @Test
    void apply_arbitraryTarget_rejected() {
        var e = create();

        assertThatThrownBy(
                        () ->
                                service.join(
                                        b,
                                        e.exchangeId(),
                                        bKey,
                                        new Join(c, "", e.revision()),
                                        false))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void request_duplicateAndCrossed_rejected() {
        var e = create();

        apply(e, b, bKey);

        assertThatThrownBy(() -> invite(e, b)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void request_duplicateApplication_rejected() {
        var e = create();

        apply(e, b, bKey);

        assertThatThrownBy(() -> apply(e, b, bKey))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void response_alreadyConfirmed_rejected() {
        var e = create();

        apply(e, b, bKey);
        approve(e, b);

        assertThatThrownBy(() -> approve(e, b)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void response_staleRevision_rejected() {
        var e = apply(create(), b, bKey);

        assertThatThrownBy(
                        () ->
                                service.respond(
                                        host,
                                        e.exchangeId(),
                                        e.participation().participationId(),
                                        hostKey,
                                        "approve",
                                        new Command(0L, "")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void update_withPendingParticipant_rejected() {
        var e = create();

        apply(e, b, bKey);

        var i = input();

        assertThatThrownBy(
                        () ->
                                service.update(
                                        host,
                                        e.exchangeId(),
                                        hostKey,
                                        new Input(
                                                i.requestKey(),
                                                i.title(),
                                                i.description(),
                                                i.location(),
                                                i.startsAt(),
                                                i.endsAt(),
                                                e.revision())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void create_replayedRequest_returnsOriginal() {
        var i = input();
        var e = service.create(host, hostKey, i);

        assertThat(service.create(host, hostKey, i).exchangeId()).isEqualTo(e.exchangeId());
    }

    @Test
    void update_withoutParticipants_incrementsRevision() {
        var e = create();
        var i = input();

        assertThat(
                        service.update(
                                        host,
                                        e.exchangeId(),
                                        hostKey,
                                        new Input(
                                                i.requestKey(),
                                                "변경",
                                                i.description(),
                                                i.location(),
                                                i.startsAt(),
                                                i.endsAt(),
                                                e.revision()))
                                .revision())
                .isEqualTo(2L);
    }

    @Test
    void dates_reversed_rejected() {
        var i = input();

        assertThatThrownBy(
                        () ->
                                service.create(
                                        host,
                                        hostKey,
                                        new Input(
                                                i.requestKey(),
                                                i.title(),
                                                "",
                                                "",
                                                i.endsAt(),
                                                i.startsAt(),
                                                null)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void participants_otherClub_cannotSeeAllRequests() {
        var e = create();

        apply(e, b, bKey);

        assertThatThrownBy(() -> service.participants(b, e.exchangeId(), bKey, 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void history_participant_neverSeesAnotherMessage() {
        var e = create();

        apply(e, b, bKey);
        apply(e, c, cKey);

        assertThat(service.history(b, e.exchangeId(), bKey, 0).items())
                .noneMatch(a -> a.detail().contains("비공개 신청 " + c));
    }

    @Test
    void history_participant_redactsOppositeActor() {
        var e = create();

        apply(e, b, bKey);

        assertThat(service.history(b, e.exchangeId(), bKey, 0).items())
                .filteredOn(a -> a.actorClubName().equals("주최"))
                .allMatch(a -> a.actorName().equals("상대 모임 운영자"));
    }

    @Test
    void memberDetail_pendingRelation_hidden() {
        var e = create();

        apply(e, b, bKey);

        assertThat(service.detail(b, e.exchangeId(), bKey, false).participation()).isNull();
    }

    @Test
    void memberDetail_confirmedRelation_privateNotesHidden() {
        var e = create();

        apply(e, b, bKey);
        approve(e, b);

        assertThat(service.detail(b, e.exchangeId(), bKey, false).participation().message())
                .isEmpty();
    }

    @Test
    void feed_pendingParticipant_excluded() {
        var e = create();

        apply(e, b, bKey);

        assertThat(feed.board(b, bKey, "CLUB_EXCHANGE", "", 0).items()).isEmpty();
    }

    @Test
    void feed_confirmedParticipant_linksSharedOriginal() {
        var e = create();

        apply(e, b, bKey);
        approve(e, b);

        assertThat(feed.board(b, bKey, "CLUB_EXCHANGE", "", 0).items())
                .singleElement()
                .extracting(x -> x.href())
                .isEqualTo("/clubs/" + b + "/more/exchanges/" + e.exchangeId());
    }

    @Test
    void calendar_confirmedParticipant_includesExchange() {
        var e = create();

        apply(e, b, bKey);
        approve(e, b);

        assertThat(feed.calendar(b, bKey, now().toLocalDate(), now().plusDays(10).toLocalDate()))
                .singleElement()
                .extracting(x -> x.title())
                .isEqualTo("합동 친선전");
    }

    @Test
    void confirmedClubs_multipleConfirmed_paginatedSharedNames() {
        var e = create();

        apply(e, b, bKey);
        apply(e, c, cKey);
        approve(e, b);
        approve(e, c);

        assertThat(service.confirmedClubs(b, e.exchangeId(), bKey, false, 0).items())
                .extracting(ClubOption::name)
                .containsExactly("참가B", "참가C");
    }

    @Test
    void cancel_confirmedAndPending_parentOverridesBoth() {
        var e = create();

        apply(e, b, bKey);
        apply(e, c, cKey);
        approve(e, b);
        service.cancel(host, e.exchangeId(), hostKey, new Command(e.revision(), "우천"));

        assertThat(service.detail(c, e.exchangeId(), cKey, true).status()).isEqualTo("CANCELLED");
    }

    @Test
    void cancel_parentClosed_noApprovalPossible() {
        var e = apply(create(), b, bKey);

        service.cancel(host, e.exchangeId(), hostKey, new Command(e.revision(), "우천"));

        assertThatThrownBy(() -> approve(e, b)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void withdraw_sender_removesFromPendingQueue() {
        var e = apply(create(), b, bKey);

        service.respond(
                b,
                e.exchangeId(),
                e.participation().participationId(),
                bKey,
                "withdraw",
                new Command(1L, "변경"));

        assertThat(participants.pending(host, now())).isZero();
    }

    @Test
    void queue_multipleInbound_countsIndependently() {
        var e = create();

        apply(e, b, bKey);
        apply(e, c, cKey);
        approve(e, b);

        assertThat(participants.pending(host, now())).isEqualTo(1);
    }

    @Test
    void invitation_privateClub_notExposed() {
        var e = create();
        var target = clubs.findById(b).orElseThrow();

        org.springframework.test.util.ReflectionTestUtils.setField(
                target, "visibilityStatus", "PRIVATE");
        clubs.saveAndFlush(target);

        assertThatThrownBy(() -> invite(e, b))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void feature_disabledHost_hiddenFromDiscovery() {
        var e = create();
        var f =
                activations.findAll().stream()
                        .filter(
                                a ->
                                        a.getClubId().equals(host)
                                                && a.getFeatureKey().equals("CLUB_EXCHANGE"))
                        .findFirst()
                        .orElseThrow();

        org.springframework.test.util.ReflectionTestUtils.setField(f, "enabled", false);
        activations.saveAndFlush(f);

        assertThat(service.list(b, bKey, true, "DISCOVER", "", 0).events().items()).isEmpty();
    }

    @Test
    void candidates_existingRelationship_excludedBeforePagination() {
        var e = create();

        apply(e, b, bKey);
        invite(e, c);

        assertThat(service.clubs(host, e.exchangeId(), hostKey, "", 0).items())
                .extracting(ClubOption::clubId)
                .containsExactly(d);
    }

    @ParameterizedTest
    @ValueSource(strings = {"raw", "spaced", "unicode-spaced"})
    void candidates_clubNumberFormats_findExactClub(String format) {
        var e = create();
        String number = numbers.get(b);
        String query =
                switch (format) {
                    case "raw" -> number;
                    case "spaced" -> number.replaceAll("(.{4})(?!$)", "$1 ");
                    case "unicode-spaced" -> number.replaceAll("(.{4})(?!$)", "$1\u00a0");
                    default -> number;
                };

        assertThat(service.clubs(host, e.exchangeId(), hostKey, query, 0).items())
                .extracting(ClubOption::clubId)
                .containsExactly(b);
    }

    @Test
    void candidates_nameSearch_stillFindsClub() {
        var e = create();

        assertThat(service.clubs(host, e.exchangeId(), hostKey, "참가B", 0).items())
                .extracting(ClubOption::clubId)
                .containsExactly(b);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "0000 0000 0000",
                "9999999999999999",
                "99999999999999999999",
                "0000-0000-0001"
            })
    void candidates_invalidClubNumber_returnsEmptyWithoutError(String query) {
        var e = create();

        assertThat(service.clubs(host, e.exchangeId(), hostKey, query, 0).items()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PRIVATE", "CLOSED", "DISABLED", "INVITED", "HOST"})
    void candidates_clubNumber_keepsEligibilityRestrictions(String restriction) {
        var e = create();
        Long targetId = b;
        var target = clubs.findById(b).orElseThrow();

        switch (restriction) {
            case "PRIVATE" -> {
                org.springframework.test.util.ReflectionTestUtils.setField(
                        target, "visibilityStatus", "PRIVATE");
                clubs.saveAndFlush(target);
            }
            case "CLOSED" -> {
                target.close();
                clubs.saveAndFlush(target);
            }
            case "DISABLED" -> {
                var feature =
                        activations.findAll().stream()
                                .filter(
                                        f ->
                                                f.getClubId().equals(b)
                                                        && f.getFeatureKey()
                                                                .equals("CLUB_EXCHANGE"))
                                .findFirst()
                                .orElseThrow();

                org.springframework.test.util.ReflectionTestUtils.setField(
                        feature, "enabled", false);
                activations.saveAndFlush(feature);
            }
            case "INVITED" -> invite(e, b);
            case "HOST" -> targetId = host;
            default -> throw new IllegalArgumentException(restriction);
        }

        assertThat(service.clubs(host, e.exchangeId(), hostKey, numbers.get(targetId), 0).items())
                .isEmpty();
    }

    @Test
    void candidates_numberSearch_canInviteSelectedClub() {
        var e = create();
        var option =
                service.clubs(host, e.exchangeId(), hostKey, numbers.get(b), 0).items().getFirst();

        invite(e, option.clubId());

        assertThat(participants.findByExchangeIdAndClubId(e.exchangeId(), b)).isPresent();
    }

    @Test
    void queue_disabledHost_excludesUnavailableInvitations() {
        var e = create();

        invite(e, b);

        var f =
                activations.findAll().stream()
                        .filter(
                                a ->
                                        a.getClubId().equals(host)
                                                && a.getFeatureKey().equals("CLUB_EXCHANGE"))
                        .findFirst()
                        .orElseThrow();

        org.springframework.test.util.ReflectionTestUtils.setField(f, "enabled", false);
        activations.saveAndFlush(f);

        assertThat(participants.pending(b, now())).isZero();
    }
}
