package semo.back.service.feature.publiccontent.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import static org.assertj.core.api.Assertions.*;
import tools.jackson.databind.ObjectMapper;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.schedule.biz.ClubScheduleService;
import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional(transactionManager = "pubTransactionManager")
class ClubPublicContentServiceTest {
    @Autowired ClubPublicContentService service;
    @Autowired semo.back.service.feature.notice.biz.ClubBoardFeedService boardFeed;
    @Autowired ClubService clubs;
    @Autowired ClubAccessResolver access;
    @Autowired ClubFeatureService features;
    @Autowired ClubScheduleService schedules;
    @Autowired FeatureCatalogRepository catalogs;
    @Autowired WebApplicationContext webContext;
    @Autowired ObjectMapper json;

    @PersistenceContext(unitName = "pubEntityManager")
    EntityManager em;

    String user;
    Long clubId;
    Long profileId;
    LocalDateTime date = LocalDateTime.parse("2026-09-15T10:00:00");

    @BeforeEach
    void setup() {
        seedFeatureCatalogs(catalogs);
        user = "public-" + UUID.randomUUID();
        clubId =
                clubs.createClub(
                                user,
                                "작성자",
                                new CreateClubRequest(
                                        "공개 콘텐츠", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        features.updateClubFeatures(
                clubId,
                user,
                new UpdateClubFeaturesRequest(
                        java.util.stream.Stream.concat(
                                        PublicContentSource.ALL.stream()
                                                .map(PublicContentSource::key),
                                        java.util.stream.Stream.of(
                                                "NOTICE", "SCHEDULE_MANAGE", "POLL"))
                                .toList()));
        profileId = access.requireActiveMember(clubId, user).clubProfile().getClubProfileId();
    }

    private ClubBoardItem notice(String title, boolean pinned) {
        var notice =
                ClubNotice.builder()
                        .clubId(clubId)
                        .authorClubProfileId(profileId)
                        .title(title)
                        .content("모임 안내")
                        .publishedAt(date)
                        .pinned(pinned)
                        .sharedToBoard(true)
                        .build();

        em.persist(notice);

        var row =
                ClubBoardItem.builder()
                        .clubId(clubId)
                        .contentType("NOTICE")
                        .contentId(notice.getNoticeId())
                        .build();

        em.persist(row);

        return row;
    }

    @Test
    void timeline_noticeAndFeatureRecords_shareOneChronologicalCursor() {
        var first = campaign("OPEN");

        em.persist(first);

        var middle = notice("가운데 공지", false);
        var last = document("PUBLISHED");

        em.persist(last);
        em.flush();
        em.createNativeQuery(
                        "update group_buy_campaign set create_date=:date where"
                                + " group_buy_campaign_id=:id")
                .setParameter("date", date.plusDays(1))
                .setParameter("id", first.getCampaignId())
                .executeUpdate();
        em.createNativeQuery("update club_board_item set create_date=:date where board_item_id=:id")
                .setParameter("date", date)
                .setParameter("id", middle.getBoardItemId())
                .executeUpdate();
        em.createNativeQuery("update document_record set create_date=:date where document_id=:id")
                .setParameter("date", date.minusDays(1))
                .setParameter("id", last.getDocumentId())
                .executeUpdate();

        var a = boardFeed.getTimeline(clubId, user, "", "ALL", false, null, 1);
        var b = boardFeed.getTimeline(clubId, user, "", "ALL", false, a.nextCursor(), 1);
        var c = boardFeed.getTimeline(clubId, user, "", "ALL", false, b.nextCursor(), 1);

        assertThat(
                        java.util.stream.Stream.of(a, b, c)
                                .flatMap(p -> p.items().stream())
                                .map(i -> i.contentType()))
                .containsExactly("GROUP_BUY", "NOTICE", "DOCUMENT_LIBRARY");
    }

    @Test
    void timeline_sameTimestamp_paginationDoesNotSkipOrRepeat() {
        for (int i = 0; i < 3; i++) {
            em.persist(campaign("OPEN"));
            notice("동일 시각 " + i, false);
        }

        em.flush();
        em.createNativeQuery("update group_buy_campaign set create_date=:date where club_id=:club")
                .setParameter("date", date)
                .setParameter("club", clubId)
                .executeUpdate();
        em.createNativeQuery("update club_board_item set create_date=:date where club_id=:club")
                .setParameter("date", date)
                .setParameter("club", clubId)
                .executeUpdate();

        var keys = new java.util.ArrayList<String>();
        String cursor = null;

        do {
            var page = boardFeed.getTimeline(clubId, user, "", "ALL", false, cursor, 2);

            page.items()
                    .forEach(
                            i ->
                                    keys.add(
                                            i.featureItem() == null
                                                    ? "NOTICE:" + i.boardItemId()
                                                    : i.featureItem().key()));
            cursor = page.nextCursor();
        } while (cursor != null && keys.size() < 10);

        assertThat(keys).hasSize(6).doesNotHaveDuplicates();
    }

    @Test
    void timeline_filterAndSearch_applyToOriginalKinds() {
        notice("찾는 공지", false);
        em.persist(document("PUBLISHED"));

        var result = boardFeed.getTimeline(clubId, user, "찾는", "NOTICE", false, null, 10);

        assertThat(result.items()).extracting(i -> i.notice().title()).containsExactly("찾는 공지");
    }

    @Test
    void timeline_pinnedOnly_excludesUnpinnedAndFeatureRecords() {
        notice("고정 공지", true);
        notice("일반 공지", false);
        em.persist(campaign("OPEN"));

        assertThat(boardFeed.getTimeline(clubId, user, "", "ALL", true, null, 10).items())
                .extracting(i -> i.notice().title())
                .containsExactly("고정 공지");
    }

    @Test
    void timeline_disabledFeatureAndPrivateDraft_doNotLeak() {
        em.persist(document("DRAFT"));
        em.persist(campaign("OPEN"));
        features.updateClubFeatures(
                clubId, user, new UpdateClubFeaturesRequest(List.of("DOCUMENT_LIBRARY")));

        assertThat(boardFeed.getTimeline(clubId, user, "", "ALL", false, null, 10).items())
                .isEmpty();
    }

    @Test
    void timeline_invalidCursor_isRejected() {
        assertThatThrownBy(
                        () -> boardFeed.getTimeline(clubId, user, "", "ALL", false, "invalid", 10))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    private void seedPublicSources() {
        em.persist(
                ManittoCampaign.builder()
                        .clubId(clubId)
                        .createdByProfileId(profileId)
                        .title("비밀 친구 모집")
                        .description("회원 공개 안내")
                        .statusCode("OPEN")
                        .revision(0L)
                        .requestKey(UUID.randomUUID().toString())
                        .requestHash("hash")
                        .build());
        em.persist(
                HelpRequest.builder()
                        .clubId(clubId)
                        .authorProfileId(profileId)
                        .authorName("회원")
                        .helpDate(date.toLocalDate())
                        .title("설치 도움")
                        .body("공개 도움 요청")
                        .location("체육관")
                        .statusCode("OPEN")
                        .revision(0L)
                        .requestKey(UUID.randomUUID().toString())
                        .requestHash("hash")
                        .build());
        em.persist(
                WheelRecord.builder()
                        .clubId(clubId)
                        .title("돌림판")
                        .description("장소 선택")
                        .candidatesJson("[]")
                        .statusCode("ACTIVE")
                        .revision(0L)
                        .spinCount(0L)
                        .createdByProfileId(profileId)
                        .requestKey(UUID.randomUUID().toString())
                        .requestHash("hash")
                        .build());
        em.persist(
                RaffleCampaign.builder()
                        .clubId(clubId)
                        .title("무료 추첨")
                        .prizeDescription("경품")
                        .rules("회원 응모")
                        .winnerCount(1)
                        .statusCode("OPEN")
                        .revision(0L)
                        .createdByProfileId(profileId)
                        .requestKey(UUID.randomUUID().toString())
                        .requestHash("hash")
                        .build());
        em.persist(
                QaQuestion.builder()
                        .clubId(clubId)
                        .authorProfileId(profileId)
                        .authorName("회원")
                        .requestKey(UUID.randomUUID().toString())
                        .requestHash("hash")
                        .title("회원 질문")
                        .body("공개 내용")
                        .statusCode("OPEN")
                        .moderationReason("")
                        .revision(0L)
                        .build());
        em.persist(
                SurveyForm.builder()
                        .clubId(clubId)
                        .requestKey(UUID.randomUUID().toString())
                        .requestHash("hash")
                        .title("설문")
                        .description("공개 안내")
                        .statusCode("OPEN")
                        .createdByClubProfileId(profileId)
                        .revision(0L)
                        .build());
        em.persist(
                MarketItem.builder()
                        .clubId(clubId)
                        .sellerProfileId(profileId)
                        .requestKey(UUID.randomUUID().toString())
                        .title("회원 장터")
                        .description("개인 물품")
                        .category("SPORTS")
                        .tradeType("FREE")
                        .price(0L)
                        .conditionLabel("사용 가능")
                        .area("모임 장소")
                        .status("OPEN")
                        .hidden(false)
                        .moderationReason("")
                        .contentVersion(1L)
                        .revision(1L)
                        .build());
        em.persist(
                ClubExchange.builder()
                        .clubId(clubId)
                        .requestKey(UUID.randomUUID().toString())
                        .title("교류")
                        .description("여러 모임 교류")
                        .location("운동장")
                        .startsAt(date)
                        .endsAt(date.plusHours(2))
                        .statusCode("OPEN")
                        .cancelReason("")
                        .revision(1L)
                        .build());
        em.persist(
                ActivityAlbum.builder()
                        .clubId(clubId)
                        .requestKey(UUID.randomUUID().toString())
                        .activityDate(date.toLocalDate())
                        .title("앨범")
                        .description("사진 기록")
                        .statusCode("PUBLISHED")
                        .revision(0L)
                        .build());
        em.persist(
                CourseCohort.builder()
                        .clubId(clubId)
                        .title("강습")
                        .cohortLabel("1기")
                        .description("강습 안내")
                        .statusCode("OPEN")
                        .capacity(20)
                        .tuitionAmount(java.math.BigDecimal.ZERO)
                        .tuitionInstructions("")
                        .attendancePercent(80)
                        .recruitmentOpen(true)
                        .revision(0L)
                        .build());

        var rule =
                ClubRule.builder()
                        .clubId(clubId)
                        .requestKey(UUID.randomUUID().toString())
                        .draftTitle("회칙")
                        .draftContent("본문")
                        .draftReason("제정")
                        .draftEffectiveDate(date.toLocalDate())
                        .lastVersion(1)
                        .updatedByClubProfileId(profileId)
                        .build();

        em.persist(rule);
        em.flush();
        em.persist(
                ClubRuleVersion.builder()
                        .clubId(clubId)
                        .ruleId(rule.getRuleId())
                        .versionNumber(1)
                        .title("회칙")
                        .content("본문")
                        .changeReason("제정")
                        .effectiveDate(date.toLocalDate())
                        .publishedByClubProfileId(profileId)
                        .publisherName("운영자")
                        .build());
        List.of(
                        tournament(false),
                        BracketRecord.builder()
                                .clubId(clubId)
                                .authorClubProfileId(profileId)
                                .title("대진표")
                                .bracketType("SINGLE_ELIMINATION")
                                .participantType("INDIVIDUAL")
                                .sourceType("MANUAL")
                                .approvalStatus("APPROVED")
                                .build(),
                        decision("MEMBERS", "CONFIRMED"),
                        document("PUBLISHED"),
                        campaign("OPEN"),
                        LostFoundItem.builder()
                                .clubId(clubId)
                                .foundByClubProfileId(profileId)
                                .title("분실물")
                                .description("공개 안내")
                                .foundPlace("체육관")
                                .foundDate(date.toLocalDate())
                                .statusCode("OPEN")
                                .build(),
                        TodoItem.builder()
                                .clubId(clubId)
                                .createdByClubProfileId(profileId)
                                .title("업무 모집")
                                .todoType("OPERATIONS")
                                .assignmentMode("OPEN_SUPPORT")
                                .statusCode("OPEN")
                                .dueAt(date)
                                .build(),
                        EquipmentItem.builder().clubId(clubId).name("물품").active(true).build(),
                        ReservationSpace.builder().clubId(clubId).name("공간").active(true).build(),
                        ConsumableItem.builder()
                                .clubId(clubId)
                                .name("소모품")
                                .description("공개 안내")
                                .unit("개")
                                .active(true)
                                .build(),
                        MaintenanceFacility.builder()
                                .clubId(clubId)
                                .name("시설")
                                .location("체육관")
                                .checklist("목록")
                                .inspectionIntervalDays(7)
                                .nextInspectionDueDate(date.toLocalDate())
                                .active(true)
                                .build(),
                        DutyShift.builder()
                                .clubId(clubId)
                                .title("당번")
                                .location("체육관")
                                .instructions("공개 안내")
                                .startsAt(date)
                                .endsAt(date.plusHours(1))
                                .capacity(1)
                                .statusCode("OPEN")
                                .build(),
                        carpool(),
                        MentoringProgram.builder()
                                .clubId(clubId)
                                .title("멘토링")
                                .description("공개 안내")
                                .pairCapacity(1)
                                .mentorCapacity(1)
                                .statusCode("OPEN")
                                .build(),
                        MembershipBenefit.builder()
                                .clubId(clubId)
                                .title("혜택")
                                .description("공개 안내")
                                .redemptionInstructions("비공개 사용 코드")
                                .startsOn(date.toLocalDate())
                                .endsOn(date.toLocalDate().plusDays(3))
                                .totalQuantity(1)
                                .perMemberLimit(1)
                                .statusCode("ACTIVE")
                                .build(),
                        SponsorshipAgreement.builder()
                                .clubId(clubId)
                                .partnerName("협력사")
                                .title("협력")
                                .publicSummary("공개 안내")
                                .terms("비공개 계약 조건")
                                .startsOn(date.toLocalDate())
                                .endsOn(date.toLocalDate().plusDays(3))
                                .scopeCode("OTHER")
                                .statusCode("ACTIVE")
                                .build(),
                        LockerResource.builder()
                                .clubId(clubId)
                                .resourceLabel("사물함")
                                .location("체육관")
                                .description("공개 안내")
                                .pickupInstructions("비공개 수령 정보")
                                .active(true)
                                .build(),
                        QualificationType.builder()
                                .clubId(clubId)
                                .title("자격")
                                .description("공개 안내")
                                .acceptingApplications(true)
                                .currentRevisionNumber(1)
                                .build())
                .forEach(em::persist);
        em.flush();
    }

    @Test
    void board_allPublicSources_areDiscoverableAndPageable() {
        seedPublicSources();
        var found = new java.util.ArrayList<String>();

        for (int page = 0; ; page++) {
            var result = service.board(clubId, user, "ALL", "", page);

            found.addAll(result.items().stream().map(i -> i.featureKey()).toList());

            if (!result.hasNext()) {
                break;
            }
        }

        assertThat(found)
                .containsExactlyInAnyOrderElementsOf(
                        PublicContentSource.ALL.stream().map(PublicContentSource::key).toList());
    }

    @Test
    void timeline_allPublicSources_areDiscoverableWithoutDuplicates() {
        seedPublicSources();
        var found = new java.util.ArrayList<String>();
        String cursor = null;
        do {
            var page = boardFeed.getTimeline(clubId, user, "", "ALL", false, cursor, 7);
            page.items().forEach(item -> found.add(item.featureItem().featureKey()));
            cursor = page.nextCursor();
        } while (cursor != null && found.size() < 100);
        assertThat(found)
                .containsExactlyInAnyOrderElementsOf(
                        PublicContentSource.ALL.stream().map(PublicContentSource::key).toList());
    }

    @Test
    void schedule_allDatedPublicSources_reachActualCalendar() {
        seedPublicSources();
        assertThat(schedules.getClubSchedule(clubId, user, 2026, 9).items())
                .map(item -> item.moreContent().featureKey())
                .containsOnly(
                        "HELP_REQUEST",
                        "CLUB_EXCHANGE",
                        "TOURNAMENT_RECORD",
                        "DECISION_LOG",
                        "ACTIVITY_ALBUM",
                        "CLUB_RULES",
                        "GROUP_BUY",
                        "LOST_FOUND",
                        "TODO",
                        "FACILITY_MAINTENANCE",
                        "SHIFT_DUTY",
                        "CARPOOL",
                        "MEMBERSHIP_BENEFIT",
                        "SPONSORSHIP");
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void tournament_anyLegacyShareCombination_reachesBothFeedsOnce(
            boolean board, boolean calendar) {
        var tournament = tournament(board, calendar);
        em.persist(tournament);
        if (board) {
            em.persist(
                    ClubBoardItem.builder()
                            .clubId(clubId)
                            .contentType("TOURNAMENT")
                            .contentId(tournament.getTournamentRecordId())
                            .build());
        }
        if (calendar) {
            em.persist(
                    ClubCalendarItem.builder()
                            .clubId(clubId)
                            .contentType("TOURNAMENT")
                            .contentId(tournament.getTournamentRecordId())
                            .build());
        }
        var boardItems = boardFeed.getTimeline(clubId, user, "", "ALL", false, null, 20).items();
        var calendarItems =
                schedules.getClubSchedule(clubId, user, 2026, 9).items().stream()
                        .filter(
                                item ->
                                        item.tournament() != null
                                                || item.moreContent() != null
                                                        && item.moreContent()
                                                                .dateLabel()
                                                                .equals("대회 일정"))
                        .toList();
        assertThat(List.of(boardItems.size(), calendarItems.size())).containsExactly(1, 1);
    }

    @Test
    void calendar_publicMeetingWithoutEffectiveDate_keepsMeetingAndReviewDates() {
        var record =
                DecisionRecord.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(profileId)
                        .recordType("MEETING_MINUTES")
                        .title("공개 회의록")
                        .decisionContent("회의 결과")
                        .visibilityScope("MEMBERS")
                        .statusCode("CONFIRMED")
                        .meetingAt(date)
                        .reviewDate(date.toLocalDate().plusDays(7))
                        .build();
        em.persist(record);
        assertThat(schedules.getClubSchedule(clubId, user, 2026, 9).items())
                .map(item -> item.moreContent().dateLabel() + ":" + item.moreContent().startDate())
                .containsExactlyInAnyOrder("회의일:2026-09-15", "재검토일:2026-09-22");
    }

    @Test
    void calendar_publicWorkDeadlineOutsideWorkPeriod_isDiscoverable() {
        em.persist(
                TodoItem.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(profileId)
                        .title("행사 준비 모집")
                        .todoType("OPERATIONS")
                        .assignmentMode("OPEN_SUPPORT")
                        .statusCode("OPEN")
                        .workStartAt(date)
                        .workEndAt(date.plusDays(1))
                        .dueAt(date.plusDays(5))
                        .build());
        assertThat(schedules.getClubSchedule(clubId, user, 2026, 9).items())
                .map(item -> item.moreContent().startDate())
                .containsExactlyInAnyOrder("2026-09-15", "2026-09-20");
    }

    static java.util.stream.Stream<String> publicFeatureKeys() {
        return PublicContentSource.ALL.stream().map(PublicContentSource::key);
    }

    @ParameterizedTest
    @MethodSource("publicFeatureKeys")
    void timeline_eachFeatureAlone_remainsDiscoverable(String feature) {
        seedPublicSources();
        features.updateClubFeatures(clubId, user, new UpdateClubFeaturesRequest(List.of(feature)));
        assertThat(boardFeed.getTimeline(clubId, user, "", "ALL", false, null, 20).items())
                .map(item -> item.featureItem().featureKey())
                .containsExactly(feature);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "HELP_REQUEST",
                "CLUB_EXCHANGE",
                "TOURNAMENT_RECORD",
                "DECISION_LOG",
                "ACTIVITY_ALBUM",
                "CLUB_RULES",
                "GROUP_BUY",
                "LOST_FOUND",
                "TODO",
                "FACILITY_MAINTENANCE",
                "SHIFT_DUTY",
                "CARPOOL",
                "MEMBERSHIP_BENEFIT",
                "SPONSORSHIP"
            })
    void calendar_eachDatedFeatureAlone_doesNotRequireScheduleFeature(String feature) {
        seedPublicSources();
        features.updateClubFeatures(clubId, user, new UpdateClubFeaturesRequest(List.of(feature)));
        assertThat(schedules.getClubSchedule(clubId, user, 2026, 9).items())
                .map(item -> item.moreContent().featureKey())
                .containsOnly(feature);
    }

    @Test
    void http_boardAndCalendar_returnEveryPublicFeature() throws Exception {
        seedPublicSources();
        var mvc = MockMvcBuilders.webAppContextSetup(webContext).build();
        var found = new java.util.ArrayList<String>();
        String cursor = "";
        do {
            var response =
                    mvc.perform(
                                    org.springframework.test.web.servlet.request
                                            .MockMvcRequestBuilders.get(
                                                    "/api/semo/v1/clubs/{clubId}/board/feed",
                                                    clubId)
                                            .header("X-User-Key", user)
                                            .header("X-User-Role", "USER")
                                            .param("size", "7")
                                            .param("cursor", cursor))
                            .andReturn()
                            .getResponse();
            assertThat(response.getStatus()).isEqualTo(200);
            var data = json.readTree(response.getContentAsString()).path("data");
            data.path("items")
                    .forEach(
                            item ->
                                    found.add(
                                            item.path("featureItem").path("featureKey").asText()));
            cursor = data.path("nextCursor").asText("");
        } while (!cursor.isEmpty() && found.size() < 100);
        assertThat(found).containsExactlyInAnyOrderElementsOf(publicFeatureKeys().toList());
        var response =
                mvc.perform(
                                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                        .get("/api/semo/v1/clubs/{clubId}/schedule", clubId)
                                        .header("X-User-Key", user)
                                        .header("X-User-Role", "USER")
                                        .param("year", "2026")
                                        .param("month", "9"))
                        .andReturn()
                        .getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        var calendar = json.readTree(response.getContentAsString()).path("data").path("items");
        var actual = new java.util.HashSet<String>();
        calendar.forEach(item -> actual.add(item.path("moreContent").path("featureKey").asText()));
        assertThat(actual)
                .containsExactlyInAnyOrder(
                        "HELP_REQUEST",
                        "CLUB_EXCHANGE",
                        "TOURNAMENT_RECORD",
                        "DECISION_LOG",
                        "ACTIVITY_ALBUM",
                        "CLUB_RULES",
                        "GROUP_BUY",
                        "LOST_FOUND",
                        "TODO",
                        "FACILITY_MAINTENANCE",
                        "SHIFT_DUTY",
                        "CARPOOL",
                        "MEMBERSHIP_BENEFIT",
                        "SPONSORSHIP");
    }

    @ParameterizedTest
    @CsvSource({"PENDING,false", "REJECTED,false", "APPROVED,true"})
    void tournament_nonPublicEvenWithStaleShares_isExcluded(String approval, boolean deleted) {
        var tournament = tournament(true, true);
        em.persist(tournament);
        em.persist(
                ClubBoardItem.builder()
                        .clubId(clubId)
                        .contentType("TOURNAMENT")
                        .contentId(tournament.getTournamentRecordId())
                        .build());
        em.persist(
                ClubCalendarItem.builder()
                        .clubId(clubId)
                        .contentType("TOURNAMENT")
                        .contentId(tournament.getTournamentRecordId())
                        .build());
        em.flush();
        em.createNativeQuery(
                        "update tournament_record set approval_status=:approval, deleted=:deleted"
                                + " where club_id=:club")
                .setParameter("approval", approval)
                .setParameter("deleted", deleted)
                .setParameter("club", clubId)
                .executeUpdate();
        em.clear();
        assertThat(
                        List.of(
                                boardFeed
                                        .getTimeline(clubId, user, "", "ALL", false, null, 20)
                                        .items(),
                                schedules.getClubSchedule(clubId, user, 2026, 9).items()))
                .allMatch(List::isEmpty);
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,true"})
    void tournament_cancelledPublicRecord_keepsCancellationVisible(
            boolean board, boolean calendar) {
        var tournament = tournament(board, calendar);
        em.persist(tournament);
        if (board)
            em.persist(
                    ClubBoardItem.builder()
                            .clubId(clubId)
                            .contentType("TOURNAMENT")
                            .contentId(tournament.getTournamentRecordId())
                            .build());
        if (calendar)
            em.persist(
                    ClubCalendarItem.builder()
                            .clubId(clubId)
                            .contentType("TOURNAMENT")
                            .contentId(tournament.getTournamentRecordId())
                            .build());
        em.flush();
        em.createNativeQuery("update tournament_record set cancelled_at=:date where club_id=:club")
                .setParameter("date", date)
                .setParameter("club", clubId)
                .executeUpdate();
        em.clear();
        assertThat(boardFeed.getTimeline(clubId, user, "", "ALL", false, null, 20).items())
                .singleElement()
                .satisfies(
                        item ->
                                assertThat(
                                                item.featureItem() != null
                                                        ? item.featureItem().status()
                                                        : item.tournament().tournamentStatus())
                                        .isEqualTo("CANCELLED"));
    }

    @Test
    void calendar_privateDecisionsAndAssignedWork_neverPublishDates() {
        em.persist(decision("OPERATORS", "CONFIRMED"));
        em.persist(decision("MEMBERS", "DRAFT"));
        em.persist(
                TodoItem.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(profileId)
                        .title("개인 업무")
                        .todoType("OPERATIONS")
                        .assignmentMode("DIRECT_ASSIGN")
                        .statusCode("OPEN")
                        .workStartAt(date)
                        .workEndAt(date.plusDays(1))
                        .dueAt(date.plusDays(4))
                        .build());
        assertThat(schedules.getClubSchedule(clubId, user, 2026, 9).items()).isEmpty();
    }

    @Test
    void calendar_dateChangeAndFeatureOff_updateProjectedDates() {
        var campaign = campaign("OPEN");
        em.persist(campaign);
        em.flush();
        em.createNativeQuery("update group_buy_campaign set closes_at=:date where club_id=:club")
                .setParameter("date", date.plusMonths(1))
                .setParameter("club", clubId)
                .executeUpdate();
        var oldMonth = schedules.getClubSchedule(clubId, user, 2026, 9).items();
        var newMonth = schedules.getClubSchedule(clubId, user, 2026, 10).items();
        features.updateClubFeatures(clubId, user, new UpdateClubFeaturesRequest(List.of("NOTICE")));
        var disabled = schedules.getClubSchedule(clubId, user, 2026, 10).items();
        assertThat(List.of(oldMonth.size(), newMonth.size(), disabled.size()))
                .containsExactly(0, 1, 0);
    }

    @Test
    void calendar_multipleDates_haveStableDistinctKeys() {
        em.persist(
                DecisionRecord.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(profileId)
                        .recordType("MEETING_MINUTES")
                        .title("공개 회의록")
                        .decisionContent("회의 결과")
                        .visibilityScope("MEMBERS")
                        .statusCode("CONFIRMED")
                        .effectiveDate(date.toLocalDate())
                        .meetingAt(date)
                        .reviewDate(date.toLocalDate())
                        .build());
        assertThat(schedules.getClubSchedule(clubId, user, 2026, 9).items())
                .map(item -> item.moreContent().key())
                .hasSize(3)
                .doesNotHaveDuplicates();
    }

    @Test
    void calendar_tournamentApplicationWindow_isVisibleBeforeTournamentMonth() {
        var tournament = tournament(false);
        em.persist(tournament);
        em.flush();
        em.createNativeQuery(
                        "update tournament_record set start_date=:start, end_date=:end where"
                                + " club_id=:club")
                .setParameter("start", date.toLocalDate().plusMonths(1))
                .setParameter("end", date.toLocalDate().plusMonths(1).plusDays(1))
                .setParameter("club", clubId)
                .executeUpdate();
        assertThat(schedules.getClubSchedule(clubId, user, 2026, 9).items())
                .map(item -> item.moreContent().dateLabel())
                .containsExactly("참가 신청 기간");
    }

    @Test
    void calendar_ruleVersions_preserveCurrentScheduledAndSupersededState() {
        seedPublicSources();
        var original =
                em.createQuery(
                                "select v from ClubRuleVersion v where v.clubId=:club",
                                ClubRuleVersion.class)
                        .setParameter("club", clubId)
                        .getSingleResult();
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        em.persist(
                ClubRuleVersion.builder()
                        .clubId(clubId)
                        .ruleId(original.getRuleId())
                        .versionNumber(2)
                        .title("현행 회칙")
                        .content("본문")
                        .changeReason("개정")
                        .effectiveDate(today)
                        .publishedByClubProfileId(profileId)
                        .publisherName("운영자")
                        .build());
        em.persist(
                ClubRuleVersion.builder()
                        .clubId(clubId)
                        .ruleId(original.getRuleId())
                        .versionNumber(3)
                        .title("예정 회칙")
                        .content("본문")
                        .changeReason("개정")
                        .effectiveDate(today.plusDays(1))
                        .publishedByClubProfileId(profileId)
                        .publisherName("운영자")
                        .build());
        em.flush();
        em.createNativeQuery(
                        "update club_rule_version set effective_date=:date where"
                                + " rule_version_id=:id")
                .setParameter("date", today.minusDays(1))
                .setParameter("id", original.getRuleVersionId())
                .executeUpdate();
        assertThat(service.board(clubId, user, "CLUB_RULES", "", 0).items())
                .map(item -> item.status())
                .containsExactlyInAnyOrder("SUPERSEDED", "CURRENT", "SCHEDULED");
    }

    @Test
    void rule_archivedVersion_keepsArchivedStatusOnBothFeeds() {
        seedPublicSources();
        em.createNativeQuery("update club_rule set archived_at=:date where club_id=:club")
                .setParameter("date", date)
                .setParameter("club", clubId)
                .executeUpdate();
        var board = service.board(clubId, user, "CLUB_RULES", "", 0).items();
        var calendar =
                schedules.getClubSchedule(clubId, user, 2026, 9).items().stream()
                        .map(item -> item.moreContent())
                        .filter(item -> item.featureKey().equals("CLUB_RULES"))
                        .toList();
        assertThat(
                        java.util.stream.Stream.concat(board.stream(), calendar.stream())
                                .map(item -> item.status()))
                .containsExactly("ARCHIVED", "ARCHIVED");
    }

    @Test
    void exchange_confirmedParticipant_receivesBothFeedsAndLosesThemOnWithdrawal() {
        seedPublicSources();
        var exchange =
                em.createQuery(
                                "select e from ClubExchange e where e.clubId=:club",
                                ClubExchange.class)
                        .setParameter("club", clubId)
                        .getSingleResult();
        Long guestClub =
                clubs.createClub(
                                user,
                                "참여 모임장",
                                new CreateClubRequest(
                                        "참여 모임", "교류", "OTHER", "PRIVATE", "APPROVAL", null))
                        .clubId();
        features.updateClubFeatures(
                guestClub, user, new UpdateClubFeaturesRequest(List.of("CLUB_EXCHANGE")));
        var participation =
                ExchangeParticipation.builder()
                        .exchangeId(exchange.getExchangeId())
                        .clubId(guestClub)
                        .direction("APPLICATION")
                        .statusCode("CONFIRMED")
                        .message("내부 신청 사유")
                        .reply("")
                        .revision(0L)
                        .build();
        em.persist(participation);
        var board = boardFeed.getTimeline(guestClub, user, "", "ALL", false, null, 20).items();
        var calendar = schedules.getClubSchedule(guestClub, user, 2026, 9).items();
        participation.setStatusCode("WITHDRAWN");
        var after = boardFeed.getTimeline(guestClub, user, "", "ALL", false, null, 20).items();
        var afterCalendar = schedules.getClubSchedule(guestClub, user, 2026, 9).items();
        assertThat(List.of(board.size(), calendar.size(), after.size(), afterCalendar.size()))
                .containsExactly(1, 1, 0, 0);
    }

    @Test
    void calendar_endedFeatureStateAndRemovedDate_reflectOriginalRecord() {
        seedPublicSources();
        em.createNativeQuery("update activity_album set status_code='DRAFT' where club_id=:club")
                .setParameter("club", clubId)
                .executeUpdate();
        em.createNativeQuery("update help_request set help_date=null where club_id=:club")
                .setParameter("club", clubId)
                .executeUpdate();
        assertThat(schedules.getClubSchedule(clubId, user, 2026, 9).items())
                .map(item -> item.moreContent().featureKey())
                .doesNotContain("ACTIVITY_ALBUM", "HELP_REQUEST");
    }

    @Test
    void timeline_legacyPinnedTournamentWithoutShare_remainsInPinnedFilter() {
        var tournament = tournament(false);
        em.persist(tournament);
        em.flush();
        em.createNativeQuery("update tournament_record set pinned=true where club_id=:club")
                .setParameter("club", clubId)
                .executeUpdate();
        assertThat(boardFeed.getTimeline(clubId, user, "", "ALL", true, null, 20).items())
                .map(item -> item.featureItem().contentId())
                .containsExactly(tournament.getTournamentRecordId());
    }

    @Test
    void catalog_everyFeature_hasExplicitPublicationClassification() {
        var classified =
                new java.util.HashSet<>(
                        PublicContentSource.ALL.stream().map(PublicContentSource::key).toList());

        classified.addAll(List.of("NOTICE", "SCHEDULE_MANAGE", "POLL", "TOURNAMENT_RECORD"));
        classified.addAll(
                List.of(
                        "GUEST_VISIT",
                        "JOIN_REQUEST",
                        "ATTENDANCE",
                        "FINANCE",
                        "MEMBER_DIRECTORY",
                        "FEEDBACK",
                        "ROLE_MANAGEMENT",
                        "HANDOVER",
                        "VOLUNTEER_HOURS"));

        assertThat(catalogs.findAll().stream().map(FeatureCatalog::getFeatureKey))
                .containsExactlyInAnyOrderElementsOf(classified);
    }

    @Test
    void board_foreignClubContent_isExcludedFromSearchAndPages() {
        Long otherClub =
                clubs.createClub(
                                user,
                                "작성자",
                                new CreateClubRequest(
                                        "다른 모임", "테스트", "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
        var foreign =
                DocumentRecord.builder()
                        .clubId(otherClub)
                        .statusCode("PUBLISHED")
                        .draftTitle("초안")
                        .draftContent("내용")
                        .publishedTitle("외부 기록")
                        .publishedVersion(1)
                        .createdByClubProfileId(profileId)
                        .updatedByClubProfileId(profileId)
                        .build();

        em.persist(foreign);

        assertThat(service.board(clubId, user, "ALL", "", 0).items()).isEmpty();
    }

    @Test
    void calendar_dateFreeDocuments_doNotBecomeFakeEvents() {
        em.persist(document("PUBLISHED"));

        assertThat(
                        service.calendar(
                                clubId,
                                user,
                                date.toLocalDate().withDayOfMonth(1),
                                date.toLocalDate().withDayOfMonth(30)))
                .isEmpty();
    }

    @Test
    void board_draftsAndOperatorDecisions_areHiddenEvenFromOwner() {
        em.persist(document("DRAFT"));
        em.persist(campaign("DRAFT"));
        em.persist(decision("OPERATORS", "CONFIRMED"));
        em.persist(decision("MEMBERS", "DRAFT"));

        assertThat(service.board(clubId, user, "ALL", "", 0).items()).isEmpty();
    }

    @Test
    void board_tournamentAlreadyShared_isNotDuplicatedInMoreFeed() {
        var tournament = tournament(true);
        em.persist(tournament);
        em.persist(
                ClubBoardItem.builder()
                        .clubId(clubId)
                        .contentType("TOURNAMENT")
                        .contentId(tournament.getTournamentRecordId())
                        .build());

        assertThat(service.board(clubId, user, "ALL", "", 0).items()).isEmpty();
    }

    @Autowired semo.back.service.feature.contentops.biz.ClubContentOperationsService contentOps;
    @Autowired semo.back.service.feature.todo.biz.ClubTodoService todos;

    @ParameterizedTest
    @CsvSource({
        "APPROVED,false,false", "APPROVED,false,true", "APPROVED,true,false", "APPROVED,true,true",
        "PENDING,false,false", "PENDING,false,true", "REJECTED,false,false", "REJECTED,false,true"
    })
    void tournament_publicAndAdminViews_useEffectiveVisibility(
            String approval, boolean deleted, boolean legacyShared) {
        var record = tournament(legacyShared, legacyShared);
        em.persist(record);
        em.flush();
        em.createNativeQuery(
                        "update tournament_record set approval_status=:approval, deleted=:deleted"
                                + " where tournament_record_id=:id")
                .setParameter("approval", approval)
                .setParameter("deleted", deleted)
                .setParameter("id", record.getTournamentRecordId())
                .executeUpdate();
        em.clear();
        boolean shared = !deleted && "APPROVED".equals(approval);
        var publicItems =
                boardFeed
                        .getTimeline(clubId, user, "", "TOURNAMENT_RECORD", false, null, 20)
                        .items();
        var adminItems =
                contentOps.getContent(clubId, user, true, "TOURNAMENT", "ALL", "", 0).items();
        var unshared =
                contentOps.getContent(clubId, user, true, "TOURNAMENT", "UNSHARED", "", 0).items();
        assertThat(
                        List.of(
                                publicItems.size(),
                                adminItems.size(),
                                unshared.size(),
                                adminItems.stream()
                                        .allMatch(
                                                item ->
                                                        item.sharedBoard()
                                                                && item.sharedCalendar())))
                .containsExactly(shared ? 1 : 0, shared ? 1 : 0, !deleted && !shared ? 1 : 0, true);
    }

    private TodoItem publicTodo(String title, int index) {
        var todo =
                TodoItem.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(profileId)
                        .title(title)
                        .todoType("OPERATIONS")
                        .assignmentMode("OPEN_SUPPORT")
                        .statusCode("OPEN")
                        .recruitmentCapacity(1)
                        .dueAt(date.plusMinutes(index))
                        .build();
        em.persist(todo);
        return todo;
    }

    @Test
    void todo_moreThanFifty_allPagesRemainReachable() {
        var expected = new java.util.ArrayList<Long>();
        for (int i = 0; i < 55; i++) expected.add(publicTodo("업무 " + i, i).getTodoItemId());
        em.flush();
        var actual = new java.util.ArrayList<Long>();
        boolean hasMore = true;
        for (int page = 0; hasMore && page < 10; page++) {
            var response = todos.getTodos(clubId, user, 8, page, null);
            actual.addAll(
                    response.claimableTodos().stream().map(item -> item.todoItemId()).toList());
            hasMore = response.hasMoreClaimable();
        }
        assertThat(actual).containsExactlyElementsOf(expected);
    }

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("pubTransactionManager")
    org.springframework.transaction.PlatformTransactionManager transactions;

    @Test
    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void todo_sharedLinkOutsidePage_canReadAndApplyThroughHttp() throws Exception {
        var target =
                new org.springframework.transaction.support.TransactionTemplate(transactions)
                        .execute(
                                ignored -> {
                                    for (int i = 0; i < 54; i++) publicTodo("먼저 보이는 업무 " + i, i);
                                    return publicTodo("링크 대상 업무", 55);
                                });
        var href =
                boardFeed
                        .getTimeline(clubId, user, "링크 대상 업무", "TODO", false, null, 20)
                        .items()
                        .getFirst()
                        .featureItem()
                        .href();
        String id = href.substring(href.indexOf("#todo-") + 6);
        var mvc = MockMvcBuilders.webAppContextSetup(webContext).build();
        var response =
                mvc.perform(
                                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                        .get("/api/semo/v1/clubs/{clubId}/more/todos", clubId)
                                        .header("X-User-Key", user)
                                        .header("X-User-Role", "USER")
                                        .param("includeTodoId", id))
                        .andReturn()
                        .getResponse();
        var data = json.readTree(response.getContentAsString()).path("data");
        var applied =
                mvc.perform(
                                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                        .post(
                                                "/api/semo/v1/clubs/{clubId}/more/todos/{id}/apply",
                                                clubId,
                                                id)
                                        .header("X-User-Key", user)
                                        .header("X-User-Role", "USER"))
                        .andReturn()
                        .getResponse();
        assertThat(
                        List.of(
                                response.getStatus(),
                                data.path("selectedTodo").path("todoItemId").asLong(),
                                data.path("claimableTodos").size(),
                                applied.getStatus()))
                .containsExactly(200, target.getTodoItemId(), 8, 200);
    }

    @Test
    void todo_directAssignmentToAnotherMember_isNotIncludedBySharedLink() {
        var todo = publicTodo("비공개 배정", 0);
        em.flush();
        em.createNativeQuery(
                        "update todo_item set assignment_mode='DIRECT_ASSIGN' where"
                                + " todo_item_id=:id")
                .setParameter("id", todo.getTodoItemId())
                .executeUpdate();
        em.clear();
        assertThat(todos.getTodos(clubId, user, 8, 0, todo.getTodoItemId()).selectedTodo())
                .isNull();
    }

    @Test
    void todo_foreignClubTarget_isNotIncluded() {
        var todo = publicTodo("다른 모임", 0);
        em.flush();
        em.createNativeQuery("update todo_item set club_id=:other where todo_item_id=:id")
                .setParameter("other", clubId + 1000000)
                .setParameter("id", todo.getTodoItemId())
                .executeUpdate();
        em.clear();
        assertThat(todos.getTodos(clubId, user, 8, 0, todo.getTodoItemId()).selectedTodo())
                .isNull();
    }

    @Autowired semo.back.service.feature.finance.biz.ClubFinanceService finance;

    @Test
    void finance_pagedLists_keepGlobalTotalsAndNextPayment() {
        features.updateClubFeatures(
                clubId, user, new UpdateClubFeaturesRequest(List.of("FINANCE")));
        for (int i = 0; i < 65; i++) {
            var obligation =
                    FinanceObligation.builder()
                            .clubId(clubId)
                            .createdByClubProfileId(profileId)
                            .obligationTypeCode("FEE")
                            .title("청구 " + i)
                            .targetScopeCode("SELECTED_MEMBERS")
                            .amount(java.math.BigDecimal.valueOf(1000))
                            .currencyCode("KRW")
                            .statusCode("OPEN")
                            .dueAt(LocalDateTime.now().plusDays(i < 25 ? -10 : 10))
                            .build();
            em.persist(obligation);
            em.persist(
                    FinancePayment.builder()
                            .clubId(clubId)
                            .clubProfileId(profileId)
                            .financeObligationId(obligation.getFinanceObligationId())
                            .amount(java.math.BigDecimal.valueOf(1000))
                            .currencyCode("KRW")
                            .paymentStatusCode(i < 25 ? "PENDING" : i < 60 ? "PAID" : "WAIVED")
                            .paidAt(i >= 25 && i < 60 ? date : null)
                            .build());
        }
        em.flush();
        var first = finance.getFinance(clubId, user, 0, 0);
        var second = finance.getFinance(clubId, user, 1, 1);
        var third = finance.getFinance(clubId, user, 2, 2);
        var ids =
                java.util.stream.Stream.concat(
                                first.paymentHistory().stream(), second.paymentHistory().stream())
                        .map(item -> item.payment().paymentId())
                        .distinct()
                        .count();
        assertThat(
                        List.of(
                                first.openObligations().size(),
                                second.openObligations().size(),
                                first.paymentHistory().size(),
                                second.paymentHistory().size(),
                                third.paymentHistory().size(),
                                ids,
                                first.hasMoreOpen(),
                                second.hasMoreOpen(),
                                first.hasMoreHistory(),
                                second.hasMoreHistory(),
                                second.actionRequiredCount(),
                                second.overduePaymentCount(),
                                second.historyCount(),
                                second.totalPendingAmountLabel(),
                                second.totalPaidAmountLabel(),
                                first.nextPayableObligation()
                                        .obligationId()
                                        .equals(second.nextPayableObligation().obligationId())))
                .containsExactly(
                        20, 5, 20, 20, 0, 40L, true, false, true, false, 25, 25, 40, "25,000원",
                        "35,000원", true);
    }

    private TournamentRecord tournament(boolean shared) {
        return tournament(shared, false);
    }

    private TournamentRecord tournament(boolean shared, boolean calendar) {
        return TournamentRecord.builder()
                .clubId(clubId)
                .authorClubProfileId(profileId)
                .title("승인된 대회")
                .tournamentStatus("UPCOMING")
                .approvalStatus("APPROVED")
                .applicationStartAt(date)
                .applicationEndAt(date.plusDays(1))
                .startDate(date.toLocalDate().plusDays(2))
                .endDate(date.toLocalDate().plusDays(3))
                .matchFormat("SINGLES")
                .feeCurrencyCode("KRW")
                .sharedToBoard(shared)
                .sharedToCalendar(calendar)
                .build();
    }

    @Test
    void board_publishedDocument_doesNotExposeNewDraftTitle() {
        em.persist(document("PUBLISHED"));

        assertThat(service.board(clubId, user, "ALL", "미공개", 0).items()).isEmpty();
    }

    @Test
    void board_carpool_neverSearchesMeetingSecrets() {
        em.persist(carpool());

        assertThat(service.board(clubId, user, "ALL", "비밀 집결", 0).items()).isEmpty();
    }

    @Test
    void board_disabledFeature_disappearsWithoutDeletingSource() {
        em.persist(document("PUBLISHED"));
        features.updateClubFeatures(clubId, user, new UpdateClubFeaturesRequest(List.of("NOTICE")));

        assertThat(service.board(clubId, user, "ALL", "", 0).items()).isEmpty();
    }

    @Test
    void board_otherClubAndNonMember_cannotReadContent() {
        em.persist(document("PUBLISHED"));

        assertThatThrownBy(() -> service.board(clubId, "another-user", "ALL", "", 0))
                .isInstanceOf(SemoException.class);
    }

    @Test
    void calendar_monthBoundary_includesOverlappingPublicDates() {
        var ride = carpool();

        em.persist(ride);

        assertThat(
                        service.calendar(
                                clubId,
                                user,
                                LocalDate.parse("2026-10-01"),
                                LocalDate.parse("2026-10-31")))
                .hasSize(1);
    }

    @Test
    void schedule_moreContent_isInActualCalendarResponse() {
        em.persist(campaign("OPEN"));

        assertThat(schedules.getClubSchedule(clubId, user, 2026, 9).items())
                .anyMatch(
                        i ->
                                i.moreContent() != null
                                        && i.moreContent().featureKey().equals("GROUP_BUY"));
    }

    private CarpoolRide carpool() {
        return CarpoolRide.builder()
                .clubId(clubId)
                .driverClubProfileId(profileId)
                .driverName("운전자")
                .title("카풀")
                .originArea("서울")
                .destinationArea("경기")
                .instructions("공개 안내")
                .meetingDetails("비밀 집결 정보")
                .departsAt(LocalDateTime.parse("2026-09-30T23:00:00"))
                .arrivesAt(LocalDateTime.parse("2026-10-01T01:00:00"))
                .passengerSeats(2)
                .statusCode("OPEN")
                .build();
    }

    private DocumentRecord document(String status) {
        return DocumentRecord.builder()
                .clubId(clubId)
                .statusCode(status)
                .draftTitle("미공개 초안 제목")
                .draftContent("미공개 내용")
                .publishedTitle("발행된 문서")
                .publishedVersion(status.equals("PUBLISHED") ? 1 : 0)
                .draftPending(true)
                .createdByClubProfileId(profileId)
                .updatedByClubProfileId(profileId)
                .build();
    }

    private GroupBuyCampaign campaign(String status) {
        return GroupBuyCampaign.builder()
                .clubId(clubId)
                .createdByClubProfileId(profileId)
                .title("공동구매")
                .description("공개 안내")
                .paymentInstructions("계좌")
                .pickupInstructions("수령")
                .closesAt(date)
                .statusCode(status)
                .cancelReason("")
                .build();
    }

    @Autowired semo.back.service.feature.decision.biz.ClubDecisionService decisions;

    @Test
    void decisionFeed_oldSharedTarget_remainsAccessibleOutsidePage() {
        var oldest = decision("MEMBERS", "CONFIRMED");
        em.persist(oldest);
        for (int i = 0; i < 23; i++) em.persist(decision("MEMBERS", "CONFIRMED"));
        em.flush();
        var first =
                decisions.getMemberLog(clubId, user, 0, "ALL", "", oldest.getDecisionRecordId());
        var next = decisions.getMemberLog(clubId, user, 1, "ALL", "", null);
        assertThat(
                        List.of(
                                first.records().size(),
                                first.hasNext(),
                                first.totalCount(),
                                first.selectedRecord().decisionRecordId(),
                                next.records().size(),
                                next.hasNext()))
                .containsExactly(20, true, 24L, oldest.getDecisionRecordId(), 4, false);
    }

    @Test
    void decisionFeed_privateTarget_neverBypassesMemberVisibility() {
        var hidden = decision("OPERATORS", "CONFIRMED");
        em.persist(hidden);
        em.flush();
        assertThat(
                        decisions
                                .getMemberLog(
                                        clubId, user, 0, "ALL", "", hidden.getDecisionRecordId())
                                .selectedRecord())
                .isNull();
    }

    @Test
    void decisionFeed_searchAndStatus_applyBeforePagination() {
        for (int i = 0; i < 23; i++) em.persist(decision("MEMBERS", "CONFIRMED"));
        var draft = decision("OPERATORS", "DRAFT");
        em.persist(draft);
        em.flush();
        var filtered = decisions.getAdminCenter(clubId, user, 0, "ALL", "DRAFT", "확정 내용");
        assertThat(
                        List.of(
                                filtered.records().size(),
                                filtered.totalCount(),
                                filtered.confirmedCount(),
                                filtered.draftCount()))
                .containsExactly(1, 1L, 23, 1);
    }

    @Test
    void http_financeRequestGroup_filtersBeforePaging() throws Exception {
        features.updateClubFeatures(
                clubId, user, new UpdateClubFeaturesRequest(List.of("FINANCE")));
        for (String type : List.of("ADVANCE", "SETTLEMENT_REQUEST")) {
            em.persist(
                    FinanceRequest.builder()
                            .clubId(clubId)
                            .requesterClubProfileId(profileId)
                            .requestTypeCode(type)
                            .title(type)
                            .amount(java.math.BigDecimal.ONE)
                            .currencyCode("KRW")
                            .statusCode("SUBMITTED")
                            .build());
        }
        em.flush();
        var mvc = MockMvcBuilders.webAppContextSetup(webContext).build();
        var response =
                mvc.perform(
                                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                        .get(
                                                "/api/semo/v1/clubs/{clubId}/admin/more/finance/requests",
                                                clubId)
                                        .header("X-User-Key", user)
                                        .header("X-User-Role", "USER")
                                        .param("requestGroup", "SETTLEMENTS")
                                        .param("page", "0"))
                        .andReturn()
                        .getResponse();
        var items = json.readTree(response.getContentAsString()).path("data").path("items");
        assertThat(
                        List.of(
                                response.getStatus(),
                                items.size(),
                                items.path(0).path("requestTypeCode").asText()))
                .containsExactly(200, 1, "SETTLEMENT_REQUEST");
    }

    private DecisionRecord decision(String visibility, String status) {
        return DecisionRecord.builder()
                .clubId(clubId)
                .recordType("DECISION")
                .statusCode(status)
                .visibilityScope(visibility)
                .title("결정")
                .decisionContent("확정 내용")
                .effectiveDate(date.toLocalDate())
                .createdByClubProfileId(profileId)
                .build();
    }
}
