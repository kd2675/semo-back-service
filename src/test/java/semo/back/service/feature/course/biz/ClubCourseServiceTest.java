package semo.back.service.feature.course.biz;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.*;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.publiccontent.biz.ClubPublicContentService;
import semo.back.service.feature.course.vo.CourseDtos.*;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.feature.course.biz.ClubCourseService.Mode.*;
import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:club_courses_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:club_courses_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "logging.level.org.hibernate.SQL=WARN",
            "spring.jpa.show-sql=false"
        })
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClubCourseServiceTest {
    @Autowired ClubCourseService service;
    @Autowired CourseCohortRepository cohorts;
    @Autowired CourseInstructorRepository instructors;
    @Autowired ClubRepository clubs;
    @Autowired ProfileUserRepository users;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubFeatureRepository activations;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ClubAccessResolver access;
    @Autowired ClubPublicContentService feed;
    @Autowired ClubNotificationRepository notifications;
    @Autowired org.springframework.web.context.WebApplicationContext webContext;

    @Autowired
    org.springframework.boot.web.servlet.FilterRegistrationBean<
                    auth.common.core.context.RequirePrincipalRoleFilter>
            principalFilter;

    String owner, teacher, alice, bob;
    Long clubId;

    String uuid() {
        return UUID.randomUUID().toString();
    }

    LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    Long profile(String key) {
        return access.requireActiveMember(clubId, key).clubProfile().getClubProfileId();
    }

    Long revision(Long id) {
        return cohorts.findById(id).orElseThrow().getRevision();
    }

    Command command(Long id) {
        return new Command(uuid(), revision(id), "요청 사유");
    }

    @BeforeEach
    void setup() {
        seedFeatureCatalogs(catalog);

        String suffix = uuid();

        owner = "owner-" + suffix;
        teacher = "teacher-" + suffix;
        alice = "alice-" + suffix;
        bob = "bob-" + suffix;
        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("강습 테스트")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .active(true)
                                        .build())
                        .getClubId();
        member(owner, "OWNER");
        member(teacher, "MEMBER");
        member(alice, "MEMBER");
        member(bob, "MEMBER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("TRAINING_COURSE")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
    }

    void member(String key, String role) {
        var user =
                users.findByUserKey(key)
                        .orElseGet(
                                () ->
                                        users.saveAndFlush(
                                                ProfileUser.builder()
                                                        .userKey(key)
                                                        .displayName(key)
                                                        .build()));
        var member =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(user.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(now())
                                .build());

        profiles.saveAndFlush(
                ClubProfile.builder()
                        .clubMemberId(member.getClubMemberId())
                        .displayName(key)
                        .build());
    }

    CohortInput input(Long id) {
        return new CohortInput(
                uuid(), id == null ? null : revision(id), "테니스 입문", "라켓 준비, 초보자를 위한 개인 레슨", "");
    }

    Long create() {
        return service.saveCohort(clubId, owner, null, ADMIN, input(null)).cohortId();
    }

    void assign(Long id, String member) {
        service.assign(
                clubId,
                owner,
                id,
                new InstructorInput(
                        uuid(),
                        revision(id),
                        profile(member),
                        "김 강사",
                        "생활체육 지도 경력",
                        "lesson@example.com",
                        "소개 담당 강사 배정"));
    }

    Long publish() {
        Long id = create();

        assign(id, teacher);
        service.courseAction(clubId, teacher, id, TEACHING, "publish", command(id));

        return id;
    }

    private org.springframework.test.web.servlet.MockMvc mvc() {
        return org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(
                        webContext)
                .addFilters(principalFilter.getFilter())
                .build();
    }

    @Test
    void assignedTeacher_canEditOnlyOwnIntroduction() {
        Long id = create();

        assign(id, teacher);

        assertThat(service.detail(clubId, teacher, id, TEACHING).access().canTeach()).isTrue();
        assertThatThrownBy(() -> service.detail(clubId, alice, id, TEACHING))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void draft_isHiddenFromMembersAndBoard() {
        Long id = create();

        assertThatThrownBy(() -> service.detail(clubId, alice, id, USER))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(service.list(clubId, alice, USER, "ALL", "ALL", "", 0).cohorts().items())
                .isEmpty();
        assertThat(feed.board(clubId, alice, "TRAINING_COURSE", "", 0).items()).isEmpty();
    }

    @Test
    void publishedIntroduction_showsPublicContactAndOptionalPaymentGuide() {
        Long id = publish();

        service.saveCohort(
                clubId,
                teacher,
                id,
                TEACHING,
                new CohortInput(uuid(), revision(id), "테니스 입문", "개별 문의", "예시은행 1234 예금주 김강사"));

        assertThat(service.detail(clubId, alice, id, USER))
                .satisfies(
                        c -> {
                            assertThat(c.instructor().contactText())
                                    .isEqualTo("lesson@example.com");
                            assertThat(c.paymentGuide()).isEqualTo("예시은행 1234 예금주 김강사");
                        });
    }

    @Test
    void hide_removesBoardListAndDirectMemberAccess() {
        Long id = publish();

        service.courseAction(clubId, teacher, id, TEACHING, "hide", command(id));

        assertThat(feed.board(clubId, alice, "TRAINING_COURSE", "", 0).items()).isEmpty();
        assertThat(service.list(clubId, alice, USER, "ALL", "ALL", "", 0).cohorts().items())
                .isEmpty();
        assertThatThrownBy(() -> service.detail(clubId, alice, id, USER))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThat(service.detail(clubId, teacher, id, TEACHING).status()).isEqualTo("HIDDEN");
    }

    @Test
    void republish_preservesIntroduction() {
        Long id = publish();

        service.courseAction(clubId, teacher, id, TEACHING, "hide", command(id));
        service.courseAction(clubId, teacher, id, TEACHING, "publish", command(id));

        assertThat(service.detail(clubId, alice, id, USER).description()).contains("초보자");
    }

    @Test
    void search_supportsInstructorNameAndIntroduction() {
        publish();

        assertThat(service.list(clubId, alice, USER, "ALL", "ALL", "김 강사", 0).cohorts().items())
                .hasSize(1);
        assertThat(service.list(clubId, alice, USER, "ALL", "ALL", "초보자", 0).cohorts().items())
                .hasSize(1);
    }

    @Test
    void publication_doesNotRequirePaymentInformation() {
        Long id = publish();

        assertThat(service.detail(clubId, alice, id, USER).paymentGuide()).isEmpty();
    }

    @Test
    void publication_requiresPublicContactWithoutReusingPrivateData() {
        Long id = create();

        assign(id, teacher);

        var i = instructors.findByCohortIdAndEndedAtIsNull(id).orElseThrow();

        i.setPublicContactText("");
        i.setContactText("PRIVATE-PHONE");
        i.setAccountNumber("PRIVATE-ACCOUNT");

        assertThatThrownBy(
                        () ->
                                service.courseAction(
                                        clubId, teacher, id, TEACHING, "publish", command(id)))
                .isInstanceOf(SemoException.ValidationException.class);
        assertThat(service.detail(clubId, teacher, id, TEACHING).instructor().contactText())
                .isEmpty();
    }

    @Test
    void publishedContact_cannotBeErased() {
        Long id = publish();

        assertThatThrownBy(
                        () ->
                                service.instructorProfile(
                                        clubId,
                                        teacher,
                                        id,
                                        TEACHING,
                                        new InstructorProfileInput(
                                                uuid(), revision(id), "김 강사", "소개", "")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void teacherProfile_updatesPublicContact() {
        Long id = publish();

        service.instructorProfile(
                clubId,
                teacher,
                id,
                TEACHING,
                new InstructorProfileInput(uuid(), revision(id), "수정 강사", "소개 수정", "새 메신저 연락처"));

        assertThat(service.detail(clubId, alice, id, USER).instructor().contactText())
                .isEqualTo("새 메신저 연락처");
    }

    @Test
    void replacement_revokesFormerTeacherAndHidesIntroduction() {
        Long id = publish();

        assign(id, bob);

        assertThatThrownBy(() -> service.detail(clubId, teacher, id, TEACHING))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(service.detail(clubId, bob, id, TEACHING).status()).isEqualTo("HIDDEN");
        assertThat(instructors.findByCohortIdOrderByInstructorIdDesc(id)).hasSize(2);
    }

    @Test
    void memberCannotManageEvenWhenOwnerUsesUserMode() {
        Long id = publish();

        assertThat(service.detail(clubId, owner, id, USER).access().canManage()).isFalse();
        assertThatThrownBy(() -> service.courseAction(clubId, owner, id, USER, "hide", command(id)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void staleEdit_cannotOverwriteNewerContent() {
        Long id = create();
        var stale = input(id);

        assign(id, teacher);

        assertThatThrownBy(() -> service.saveCohort(clubId, teacher, id, TEACHING, stale))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void requestReplay_isIdempotent() {
        var body = input(null);

        assertThat(service.saveCohort(clubId, owner, null, ADMIN, body))
                .isEqualTo(service.saveCohort(clubId, owner, null, ADMIN, body));

        Long id = publish();
        var cmd = command(id);

        service.courseAction(clubId, teacher, id, TEACHING, "hide", cmd);
        service.courseAction(clubId, teacher, id, TEACHING, "hide", cmd);

        assertThat(revision(id)).isEqualTo(cmd.revision() + 1);
    }

    @Test
    void disabledFeature_revokesAccess() {
        Long id = publish();

        activations.delete(
                activations.findByClubIdAndFeatureKey(clubId, "TRAINING_COURSE").orElseThrow());
        activations.flush();

        assertThatThrownBy(() -> service.detail(clubId, teacher, id, TEACHING))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void introduction_hasNoCalendarEntry() {
        publish();

        assertThat(
                        feed.calendar(
                                clubId,
                                alice,
                                now().minusDays(1).toLocalDate(),
                                now().plusDays(2).toLocalDate()))
                .isEmpty();
    }

    @Test
    void removedLifecycleActions_areRejected() {
        Long id = publish();

        for (String action : List.of("open", "close", "start", "cancel", "complete")) {
            assertThatThrownBy(
                            () ->
                                    service.courseAction(
                                            clubId, teacher, id, TEACHING, action, command(id)))
                    .isInstanceOf(SemoException.ValidationException.class);
        }
    }

    @Test
    void foreignClub_cannotReadIntroduction() {
        Long id = publish(), original = clubId;

        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("다른 모임")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .active(true)
                                        .build())
                        .getClubId();
        member(owner, "OWNER");
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("TRAINING_COURSE")
                        .enabled(true)
                        .sortOrder(0)
                        .build());

        assertThatThrownBy(() -> service.detail(clubId, owner, id, ADMIN))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        clubId = original;
    }

    @Test
    void candidates_searchFindsMemberBeyondFirstPage() {
        for (int i = 0; i < 45; i++) {
            member("searchable-" + i + "-" + uuid(), "MEMBER");
        }

        assertThat(service.candidates(clubId, owner, "searchable-44-", 0).items()).hasSize(1);
    }

    @Test
    void http_contractContainsOnlyIntroductionData() throws Exception {
        Long id = publish();
        var response =
                mvc().perform(
                                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                        .get("/api/semo/v1/clubs/" + clubId + "/more/courses/" + id)
                                        .header("X-User-Key", alice)
                                        .header("X-User-Role", "USER"))
                        .andExpect(
                                org.springframework.test.web.servlet.result.MockMvcResultMatchers
                                        .status()
                                        .isOk());

        for (String field :
                List.of(
                        "mine",
                        "canApply",
                        "capacity",
                        "enrolled",
                        "myPayments",
                        "billingMonth",
                        "recruitmentOpen",
                        "tuitionAmount",
                        "cohortLabel")) {
            response.andExpect(
                    org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                                    "$.data." + field)
                            .doesNotExist());
        }
    }

    @Test
    void http_removedManagementRoutesReturnNotFound() throws Exception {
        Long id = publish();

        for (String prefix :
                List.of("/more/courses/", "/more/courses/teaching/", "/admin/more/courses/")) {
            for (String suffix :
                    List.of(
                            "/enrollments",
                            "/enrollments/apply",
                            "/enrollments/1/approve",
                            "/tuition-payments",
                            "/payments",
                            "/sessions",
                            "/history")) {
                String path = "/api/semo/v1/clubs/" + clubId + prefix + id + suffix;

                mvc().perform(
                                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                        .get(path)
                                        .header("X-User-Key", owner)
                                        .header("X-User-Role", "USER"))
                        .andExpect(
                                org.springframework.test.web.servlet.result.MockMvcResultMatchers
                                        .status()
                                        .isNotFound());
                mvc().perform(
                                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                        .post(path)
                                        .header("X-User-Key", owner)
                                        .header("X-User-Role", "USER")
                                        .contentType("application/json")
                                        .content("{}"))
                        .andExpect(
                                org.springframework.test.web.servlet.result.MockMvcResultMatchers
                                        .status()
                                        .isNotFound());
            }
        }
    }

    @Test
    void http_anonymousCannotRead() throws Exception {
        mvc().perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                                "/api/semo/v1/clubs/" + clubId + "/more/courses"))
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.status()
                                .isUnauthorized());
    }
}
