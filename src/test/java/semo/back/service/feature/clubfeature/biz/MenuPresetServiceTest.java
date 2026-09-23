package semo.back.service.feature.clubfeature.biz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import auth.common.core.context.RequirePrincipalRoleFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ProfileUser;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;
import semo.back.service.database.pub.repository.MenuPresetRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.clubfeature.vo.CreateMenuPresetRequest;

@SpringBootTest
@ActiveProfiles("test")
@Transactional(transactionManager = "pubTransactionManager")
class MenuPresetServiceTest {
    @Autowired private MenuPresetService service;
    @Autowired private ProfileUserRepository profiles;
    @Autowired private MenuPresetRepository presets;
    @Autowired private FeatureCatalogRepository catalog;
    @Autowired private WebApplicationContext context;
    @Autowired private FilterRegistrationBean<RequirePrincipalRoleFilter> principalFilter;
    private String ownerKey;
    private String otherKey;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        seedFeatureCatalogs(catalog);
        ownerKey = "preset-" + UUID.randomUUID();
        otherKey = "preset-" + UUID.randomUUID();
        profiles.save(ProfileUser.builder().userKey(ownerKey).displayName("프리셋 소유자").build());
        profiles.save(ProfileUser.builder().userKey(otherKey).displayName("다른 사용자").build());
        mvc =
                MockMvcBuilders.webAppContextSetup(context)
                        .addFilters(principalFilter.getFilter())
                        .build();
    }

    @Test
    void createPreset_orderedKeys_preservesOrderAndRemovesDuplicates() {
        service.createPreset(
                ownerKey, new CreateMenuPresetRequest("주말 모임", List.of("todo", "FINANCE", "TODO")));

        assertThat(service.getPresets(ownerKey).getFirst().featureKeys())
                .containsExactly("TODO", "FINANCE");
    }

    @Test
    void createPreset_surroundingWhitespace_normalizesName() {
        assertThat(service.createPreset(ownerKey, request("  주말   모임  ")).name())
                .isEqualTo("주말 모임");
    }

    @Test
    void getPresets_otherAccount_doesNotExposeSavedPresets() {
        service.createPreset(ownerKey, request("비공개 구성"));

        assertThat(service.getPresets(otherKey)).isEmpty();
    }

    @Test
    void createPreset_sameNameInDifferentAccounts_isAllowed() {
        service.createPreset(ownerKey, request("주말"));
        service.createPreset(otherKey, request("주말"));

        assertThat(service.getPresets(otherKey)).hasSize(1);
    }

    @Test
    void createPreset_duplicateName_rejectsWithoutOverwriting() {
        service.createPreset(ownerKey, request("Weekend"));

        assertThatThrownBy(() -> service.createPreset(ownerKey, request("weekend")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void createPreset_unknownKey_rejectsInvalidCatalogEntry() {
        assertThatThrownBy(
                        () ->
                                service.createPreset(
                                        ownerKey,
                                        new CreateMenuPresetRequest(
                                                "구성", List.of("NOT_A_FEATURE"))))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void createPreset_delimiterInKey_rejectsAmbiguousStorage() {
        assertThatThrownBy(
                        () ->
                                service.createPreset(
                                        ownerKey,
                                        new CreateMenuPresetRequest("구성", List.of("TODO,FINANCE"))))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void createPreset_emptyName_rejectsBlankName() {
        assertThatThrownBy(() -> service.createPreset(ownerKey, request("   ")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void createPreset_emptySelection_rejectsEmptyPreset() {
        assertThatThrownBy(
                        () ->
                                service.createPreset(
                                        ownerKey, new CreateMenuPresetRequest("빈 구성", List.of())))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void createPreset_limitReached_rejectsTwentyFirstEntry() {
        IntStream.range(0, 20)
                .forEach(index -> service.createPreset(ownerKey, request("구성 " + index)));

        assertThatThrownBy(() -> service.createPreset(ownerKey, request("추가 구성")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void deletePreset_ownedPreset_removesOnlySnapshot() {
        var saved = service.createPreset(ownerKey, request("내 구성"));

        service.deletePreset(ownerKey, saved.menuPresetId());

        assertThat(presets.findById(saved.menuPresetId())).isEmpty();
    }

    @Test
    void deletePreset_otherAccount_rejectsAccess() {
        var saved = service.createPreset(ownerKey, request("내 구성"));

        assertThatThrownBy(() -> service.deletePreset(otherKey, saved.menuPresetId()))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void getPresets_anonymous_returnsUnauthorized() throws Exception {
        mvc.perform(get("/api/semo/v1/menu-presets")).andExpect(status().isUnauthorized());
    }

    @Test
    void createPreset_authenticatedRequest_returnsCommonEnvelope() throws Exception {
        mvc.perform(
                        post("/api/semo/v1/menu-presets")
                                .header("X-User-Key", ownerKey)
                                .header("X-User-Role", "USER")
                                .contentType("application/json")
                                .content("{\"name\":\"내 구성\",\"featureKeys\":[\"TODO\"]}"))
                .andExpect(jsonPath("$.data.featureKeys[0]").value("TODO"));
    }

    @Test
    void createPreset_oversizedName_returnsBadRequest() throws Exception {
        mvc.perform(
                        post("/api/semo/v1/menu-presets")
                                .header("X-User-Key", ownerKey)
                                .header("X-User-Role", "USER")
                                .contentType("application/json")
                                .content(
                                        "{\"name\":\""
                                                + "가".repeat(41)
                                                + "\",\"featureKeys\":[\"TODO\"]}"))
                .andExpect(status().isBadRequest());
    }

    private CreateMenuPresetRequest request(String name) {
        return new CreateMenuPresetRequest(name, List.of("TODO", "FINANCE"));
    }
}
