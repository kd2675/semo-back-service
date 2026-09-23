package semo.back.service.feature.clubfeature.biz;

import java.util.List;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.vo.ClubFeatureResponse;
import semo.back.service.feature.clubfeature.vo.ClubSetupResponse;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.database.pub.entity.ClubNotice;
import semo.back.service.database.pub.repository.ClubNoticeRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class ClubSetupServiceTest {
    private static final String OWNER = "setup-owner";

    @Autowired private ClubSetupService setupService;
    @Autowired private ClubFeatureService featureService;
    @Autowired private ClubService clubService;
    @Autowired private ClubNoticeRepository notices;
    @Autowired private ClubAccessResolver accessResolver;
    @Autowired private FeatureCatalogRepository catalogs;
    @Autowired private ClubMemberRepository members;
    private Long clubId;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalogs);
        clubId =
                clubService
                        .createClub(
                                OWNER,
                                "시작 안내 운영자",
                                new CreateClubRequest(
                                        "시작 안내 테스트", null, "OTHER", "PUBLIC", "APPROVAL", null))
                        .clubId();
    }

    @Test
    void getSetup_newClub_includesOnlyFeatureAndMemberSteps() {
        assertThat(setupService.getSetup(clubId, OWNER).steps())
                .extracting(ClubSetupResponse.Step::key)
                .containsExactly("FEATURES", "MEMBERS");
    }

    @Test
    void getSetup_memberStep_opensRecruitmentInMemberManagement() {
        assertThat(
                        setupService.getSetup(clubId, OWNER).steps().stream()
                                .filter(step -> step.key().equals("MEMBERS"))
                                .findFirst()
                                .orElseThrow()
                                .href())
                .isEqualTo("/clubs/" + clubId + "/admin/members");
    }

    @ParameterizedTest
    @ValueSource(strings = {"BASIC", "REGULAR", "OPERATIONS"})
    void applyStarter_eachSupportedStarter_enablesAllPromisedFeatures(String key) {
        var response = setupService.applyStarter(clubId, OWNER, key);
        var starter =
                response.starters().stream()
                        .filter(item -> item.key().equals(key))
                        .findFirst()
                        .orElseThrow();

        assertThat(
                        response.features().stream()
                                .filter(ClubFeatureResponse::enabled)
                                .map(ClubFeatureResponse::featureKey))
                .containsAll(starter.featureKeys());
    }

    @Test
    void applyStarter_existingIndependentFeature_preservesIt() {
        featureService.updateClubFeatures(
                clubId, OWNER, new UpdateClubFeaturesRequest(List.of("BRACKET")));

        assertThat(setupService.applyStarter(clubId, OWNER, "BASIC").features())
                .filteredOn(feature -> feature.featureKey().equals("BRACKET"))
                .allMatch(ClubFeatureResponse::enabled);
    }

    @Test
    void applyStarter_repeatSameRequest_doesNotChangeSetup() {
        var first = setupService.applyStarter(clubId, OWNER, "OPERATIONS");

        assertThat(setupService.applyStarter(clubId, OWNER, "OPERATIONS")).isEqualTo(first);
    }

    @Test
    void applyStarter_unknownStarter_rejectsRequest() {
        assertThatThrownBy(() -> setupService.applyStarter(clubId, OWNER, "ALL"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void getSetup_regularMember_rejectsAccess() {
        members.findByClubIdAndMembershipStatusOrderByJoinedAtAscClubMemberIdAsc(clubId, "ACTIVE")
                .getFirst()
                .updateRoleCode("MEMBER");

        assertThatThrownBy(() -> setupService.getSetup(clubId, OWNER))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void applyStarter_regularMember_rejectsMutation() {
        members.findByClubIdAndMembershipStatusOrderByJoinedAtAscClubMemberIdAsc(clubId, "ACTIVE")
                .getFirst()
                .updateRoleCode("MEMBER");

        assertThatThrownBy(() -> setupService.applyStarter(clubId, OWNER, "BASIC"))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void getSetup_noticeCreated_marksRealStepComplete() {
        setupService.applyStarter(clubId, OWNER, "BASIC");
        createNotice();

        assertThat(setupService.getSetup(clubId, OWNER).steps())
                .filteredOn(step -> step.key().equals("NOTICE"))
                .allMatch(ClubSetupResponse.Step::completed);
    }

    @Test
    void getSetup_onlyNoticeDeleted_returnsStepToIncomplete() {
        setupService.applyStarter(clubId, OWNER, "BASIC");
        createNotice(clubId, true);

        assertThat(setupService.getSetup(clubId, OWNER).steps())
                .filteredOn(step -> step.key().equals("NOTICE"))
                .noneMatch(ClubSetupResponse.Step::completed);
    }

    @Test
    void getSetup_featureDisabled_removesItsAction() {
        setupService.applyStarter(clubId, OWNER, "BASIC");
        featureService.updateClubFeatures(
                clubId, OWNER, new UpdateClubFeaturesRequest(List.of("NOTICE")));

        assertThat(setupService.getSetup(clubId, OWNER).steps())
                .extracting(ClubSetupResponse.Step::key)
                .doesNotContain("SCHEDULE");
    }

    @Test
    void getSetup_noticeInAnotherClub_doesNotCompleteThisClub() {
        var otherClubId =
                clubService
                        .createClub(
                                OWNER,
                                "운영자",
                                new CreateClubRequest(
                                        "다른 모임", null, "OTHER", "PUBLIC", "OPEN", null))
                        .clubId();

        setupService.applyStarter(clubId, OWNER, "BASIC");
        setupService.applyStarter(otherClubId, OWNER, "BASIC");
        createNotice(otherClubId, false);

        assertThat(setupService.getSetup(clubId, OWNER).steps())
                .filteredOn(step -> step.key().equals("NOTICE"))
                .noneMatch(ClubSetupResponse.Step::completed);
    }

    private Long createNotice() {
        return createNotice(clubId, false);
    }

    private Long createNotice(Long targetClubId, boolean deleted) {
        // Seed persisted read-model state in this rollback transaction. Content writers
        // intentionally use REQUIRES_NEW.
        return notices.saveAndFlush(
                        ClubNotice.builder()
                                .clubId(targetClubId)
                                .authorClubProfileId(
                                        accessResolver
                                                .requireAdmin(targetClubId, OWNER)
                                                .clubProfile()
                                                .getClubProfileId())
                                .title("첫 공지")
                                .content("함께 지킬 약속")
                                .publishedAt(LocalDateTime.now())
                                .sharedToBoard(true)
                                .deleted(deleted)
                                .build())
                .getNoticeId();
    }
}
