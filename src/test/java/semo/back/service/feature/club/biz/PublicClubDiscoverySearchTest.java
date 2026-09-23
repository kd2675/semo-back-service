package semo.back.service.feature.club.biz;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubActivityTag;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ClubActivityTagRepository;
import semo.back.service.feature.club.vo.ClubDiscoveryFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
class PublicClubDiscoverySearchTest {
    @Autowired PublicClubDiscoveryService discovery;
    @Autowired ClubRepository clubs;
    @Autowired ClubActivityTagRepository tags;

    private Club club(
            String name,
            String category,
            String scope,
            String province,
            String district,
            String membership,
            boolean active,
            String visibility) {
        return clubs.saveAndFlush(
                Club.builder()
                        .name(name)
                        .description("함께하는 주말 활동")
                        .summary("입문자 환영")
                        .activityCategory(category)
                        .affiliationType("INDEPENDENT")
                        .regionScope(scope)
                        .regionDepth1Code(province)
                        .regionDepth2Code(district)
                        .regionLabel(province == null ? scope : "서울특별시 종로구")
                        .membershipPolicy(membership)
                        .active(active)
                        .visibilityStatus(visibility)
                        .build());
    }

    private Club local(String name) {
        return club(name, "SPORTS", "OFFLINE", "11", "11110", "OPEN", true, "PUBLIC");
    }

    private void tag(Club club, String key) {
        tags.saveAndFlush(ClubActivityTag.builder().clubId(club.getClubId()).tagKey(key).build());
    }

    private ClubDiscoveryFilter filter(
            String category,
            String tag,
            String scope,
            String province,
            String district,
            String membership,
            String affiliation,
            String sort) {
        return new ClubDiscoveryFilter(
                category, tag, scope, province, district, membership, affiliation, sort);
    }

    @Test
    void search_combinedCategoryRegionTagAndMembership_returnsOnlyIntersection() {
        var target = local("검색검증 함께");

        tag(target, "TENNIS");
        tag(target, "RUNNING");
        local("검색검증 태그 없음");

        var elsewhere =
                club("검색검증 다른 지역", "SPORTS", "OFFLINE", "26", "26110", "OPEN", true, "PUBLIC");

        tag(elsewhere, "TENNIS");

        var approval =
                club("검색검증 심사", "SPORTS", "OFFLINE", "11", "11110", "APPROVAL", true, "PUBLIC");

        tag(approval, "TENNIS");

        assertThat(
                        discovery
                                .search(
                                        "검색검증",
                                        0,
                                        filter(
                                                "SPORTS",
                                                "TENNIS",
                                                "OFFLINE",
                                                "11",
                                                "11110",
                                                "OPEN",
                                                "INDEPENDENT",
                                                "LATEST"))
                                .clubs())
                .extracting(item -> item.clubId())
                .containsExactly(target.getClubId());
    }

    @Test
    void search_wordsAcrossFieldsAndKoreanTag_matchTogether() {
        var target = local("검색검증 새벽");

        tag(target, "TENNIS");
        local("검색검증 다른 모임");

        assertThat(discovery.search("  검색검증   서울 테니스 입문자  ", 0).clubs())
                .extracting(item -> item.clubId())
                .containsExactly(target.getClubId());
    }

    @Test
    void search_koreanCategory_matchesStoredEnum() {
        local("검색검증 선수");
        club("검색검증 독서", "CULTURE", "ONLINE", null, null, "OPEN", true, "PUBLIC");

        assertThat(discovery.search("검색검증 운동", 0).clubs())
                .extracting(item -> item.name())
                .containsExactly("검색검증 선수");
    }

    @Test
    void search_percentIsLiteral_doesNotMatchEveryClub() {
        local("검색검증 100% 완주");
        local("검색검증 일반");

        assertThat(discovery.search("검색검증 %", 0).clubs())
                .extracting(item -> item.name())
                .containsExactly("검색검증 100% 완주");
    }

    @Test
    void search_underscoreIsLiteral_doesNotMatchEveryClub() {
        local("검색검증 A_B");
        local("검색검증 ABC");

        assertThat(discovery.search("검색검증 _", 0).clubs())
                .extracting(item -> item.name())
                .containsExactly("검색검증 A_B");
    }

    @Test
    void search_missingOneWord_returnsNoResult() {
        local("검색검증 테니스");

        assertThat(discovery.search("검색검증 없는단어", 0).clubs()).isEmpty();
    }

    @Test
    void search_online_excludesNationwideAndLocal() {
        local("검색검증 지역");
        club("검색검증 전국", "SPORTS", "NATIONWIDE", null, null, "OPEN", true, "PUBLIC");
        club("검색검증 온라인", "SPORTS", "ONLINE", null, null, "OPEN", true, "PUBLIC");

        assertThat(
                        discovery
                                .search(
                                        "검색검증",
                                        0,
                                        filter(null, null, "ONLINE", null, null, null, null, null))
                                .clubs())
                .extracting(item -> item.name())
                .containsExactly("검색검증 온라인");
    }

    @Test
    void search_privateAndInactive_neverAppear() {
        club("검색검증 비공개", "SPORTS", "OFFLINE", "11", null, "OPEN", true, "PRIVATE");
        club("검색검증 종료", "SPORTS", "OFFLINE", "11", null, "OPEN", false, "PUBLIC");

        assertThat(
                        discovery
                                .search(
                                        "검색검증",
                                        0,
                                        filter(
                                                "SPORTS", null, "OFFLINE", "11", null, "OPEN", null,
                                                null))
                                .clubs())
                .isEmpty();
    }

    @Test
    void search_nameSort_usesStableIdTieBreak() {
        var first = local("검색검증 동일");
        var second = local("검색검증 동일");

        local("검색검증 가나다");

        assertThat(
                        discovery
                                .search(
                                        "검색검증",
                                        0,
                                        filter(null, null, null, null, null, null, null, "NAME"))
                                .clubs())
                .extracting(item -> item.clubId())
                .endsWith(second.getClubId(), first.getClubId());
    }

    @Test
    void search_filteredPagination_countsAllMatchesWithoutTagDuplicates() {
        for (int i = 0; i < 13; i++) {
            var c = local("검색검증 " + i);

            tag(c, "TENNIS");
            tag(c, "RUNNING");
        }

        club("검색검증 다른 분류", "CULTURE", "ONLINE", null, null, "OPEN", true, "PUBLIC");

        var f = filter("SPORTS", null, null, null, null, null, null, null);
        var first = discovery.search("검색검증", 0, f);
        var second = discovery.search("검색검증", 1, f);

        assertThat(
                        List.of(
                                first.totalCount(),
                                (long) first.clubs().size(),
                                (long) second.clubs().size(),
                                first.clubs().stream()
                                        .filter(
                                                a ->
                                                        second.clubs().stream()
                                                                .anyMatch(
                                                                        b ->
                                                                                a.clubId()
                                                                                        .equals(
                                                                                                b
                                                                                                        .clubId())))
                                        .count()))
                .containsExactly(13L, 12L, 1L, 0L);
    }

    @Test
    void search_wrongProvinceDistrict_rejectsFilter() {
        assertThatThrownBy(
                        () ->
                                discovery.search(
                                        "",
                                        0,
                                        filter(
                                                null, null, "OFFLINE", "26", "11110", null, null,
                                                null)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void search_districtWithoutProvince_rejectsFilter() {
        assertThatThrownBy(
                        () ->
                                discovery.search(
                                        "",
                                        0,
                                        filter(null, null, null, null, "11110", null, null, null)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void search_incompatibleCategoryAndTag_rejectsFilter() {
        assertThatThrownBy(
                        () ->
                                discovery.search(
                                        "",
                                        0,
                                        filter(
                                                "CULTURE", "TENNIS", null, null, null, null, null,
                                                null)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void search_onlineWithProvince_rejectsFilter() {
        assertThatThrownBy(
                        () ->
                                discovery.search(
                                        "",
                                        0,
                                        filter(null, null, "ONLINE", "11", null, null, null, null)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void search_unknownSort_rejectsFilter() {
        assertThatThrownBy(
                        () ->
                                discovery.search(
                                        "",
                                        0,
                                        filter(
                                                null, null, null, null, null, null, null,
                                                "POPULAR")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void search_tooManyWords_rejectsExpensiveQuery() {
        assertThatThrownBy(() -> discovery.search("a ".repeat(11), 0))
                .isInstanceOf(SemoException.ValidationException.class);
    }
}
