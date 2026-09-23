package semo.back.service.feature.club.biz;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.common.util.ImageFileUrlResolver;
import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubPublicNumber;
import semo.back.service.database.pub.entity.ClubActivityTag;
import semo.back.service.database.pub.entity.ClubAppearance;
import semo.back.service.database.pub.repository.ClubActivityTagRepository;
import semo.back.service.database.pub.repository.ClubAppearanceRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ClubPublicNumberRepository;
import semo.back.service.feature.club.vo.PublicClubPageResponse;
import semo.back.service.feature.club.vo.ClubDiscoveryFilter;
import semo.back.service.feature.club.biz.catalog.ClubRegionCatalog;
import semo.back.service.feature.club.biz.support.ClubDiscoverySearch;
import semo.back.service.feature.club.vo.PublicClubSummaryResponse;
import semo.back.service.feature.club.vo.ClubParticipationInfo;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.feature.appearance.biz.ClubThemeCatalog;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class PublicClubDiscoveryService {
    private final ClubRepository clubs;
    private final ClubPublicNumberRepository numbers;
    private final ClubActivityTagRepository tags;
    private final ClubMemberRepository members;
    private final ImageFileUrlResolver imageUrls;
    private final ClubAppearanceRepository appearances;
    private final ClubRegionCatalog regions;

    public PublicClubPageResponse search(String query, int page) {
        return search(query, page, ClubDiscoveryFilter.empty());
    }

    public PublicClubPageResponse search(String query, int page, ClubDiscoveryFilter criteria) {
        String normalized = query == null ? "" : query.trim().replaceAll("\\s+", " ");

        if (normalized.length() > 100 || page < 0 || page > 10000) {
            throw new SemoException.ValidationException("검색어는 100자 이내이며 올바른 페이지를 선택해야 합니다.");
        }
        if (!normalized.isEmpty() && normalized.split(" ").length > 10) {
            throw new SemoException.ValidationException("검색어는 최대 10개 단어로 입력해주세요.");
        }

        var filter = criteria.normalized(regions);
        Sort sort =
                "NAME".equals(filter.sort())
                        ? Sort.by("name").ascending().and(Sort.by("clubId").descending())
                        : Sort.by("createDate", "clubId").descending();
        var results =
                clubs.findAll(
                        ClubDiscoverySearch.matching(normalized, filter),
                        PageRequest.of(page, 12, sort));
        var ids = results.stream().map(Club::getClubId).toList();
        var activityTags = ids.isEmpty() ? List.<ClubActivityTag>of() : tags.findByClubIdIn(ids);
        var memberCounts = activeMemberCounts(ids);
        var tagsByClub =
                activityTags.stream()
                        .collect(
                                Collectors.groupingBy(
                                        ClubActivityTag::getClubId,
                                        Collectors.mapping(
                                                ClubActivityTag::getTagKey, Collectors.toList())));
        Map<Long, String> themeKeys = new HashMap<>();

        if (!ids.isEmpty()) {
            appearances
                    .findAllById(ids)
                    .forEach(
                            appearance ->
                                    themeKeys.put(
                                            appearance.getClubId(), appearance.getThemeKey()));
        }

        var summaries =
                results.stream()
                        .map(
                                club ->
                                        summary(
                                                club,
                                                tagsByClub.getOrDefault(
                                                        club.getClubId(), List.of()),
                                                memberCounts.getOrDefault(club.getClubId(), 0),
                                                themeKeys.getOrDefault(
                                                        club.getClubId(),
                                                        ClubThemeCatalog.DEFAULT_THEME)))
                        .toList();

        return new PublicClubPageResponse(
                normalized, page, results.getTotalElements(), results.hasNext(), summaries);
    }

    /**
     * 공유 번호로 공개된 활성 모임의 가입 전 소개를 조회한다.
     *
     * 처리 규칙: 번호 일치 후에도 기존 공개·활성 정책을 동일하게 적용하며 내부 ID로 대체 조회하지 않는다.
     */
    public PublicClubSummaryResponse getByNumber(String value) {
        String number = ClubNumberService.normalize(value);

        if (number == null) {
            throw new SemoException.ValidationException("모임 고유 번호 16자리를 입력해주세요.");
        }

        Long clubId =
                numbers.findByPublicNumber(number)
                        .map(ClubPublicNumber::getClubId)
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "공개 모임", "clubNumber", number));

        return get(clubId);
    }

    public PublicClubSummaryResponse get(Long clubId) {
        var club =
                clubs.findById(clubId)
                        .filter(Club::isActive)
                        .filter(item -> "PUBLIC".equals(item.getVisibilityStatus()))
                        .orElseThrow(
                                () ->
                                        new SemoException.ResourceNotFoundException(
                                                "공개 모임", "clubId", clubId));

        return summary(
                club,
                tags.findByClubIdIn(List.of(clubId)).stream()
                        .map(ClubActivityTag::getTagKey)
                        .toList(),
                activeMemberCounts(List.of(clubId)).getOrDefault(clubId, 0),
                appearances
                        .findById(clubId)
                        .map(ClubAppearance::getThemeKey)
                        .orElse(ClubThemeCatalog.DEFAULT_THEME));
    }

    private Map<Long, Integer> activeMemberCounts(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }

        Map<Long, Integer> counts = new HashMap<>();

        members.countMembersByClubIdInAndMembershipStatus(ids, "ACTIVE")
                .forEach(row -> counts.put(row.getClubId(), Math.toIntExact(row.getMemberCount())));

        return counts;
    }

    private PublicClubSummaryResponse summary(
            Club club, List<String> activityTags, int memberCount, String themeKey) {
        return new PublicClubSummaryResponse(
                club.getClubId(),
                club.getName(),
                club.getDescription(),
                club.getActivityCategory(),
                activityTags,
                club.getRegionLabel(),
                club.getMembershipPolicy(),
                memberCount,
                imageUrls.resolveImageUrl(club.getImageFileName()),
                imageUrls.resolveThumbnailUrl(club.getImageFileName()),
                themeKey,
                club.getSummary(),
                club.getAffiliationType(),
                ClubParticipationInfo.from(club));
    }
}
