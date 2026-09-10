package semo.back.service.feature.club.biz;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.common.util.ImageFileUrlResolver;
import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubActivityTag;
import semo.back.service.database.pub.entity.ClubAppearance;
import semo.back.service.database.pub.repository.ClubActivityTagRepository;
import semo.back.service.database.pub.repository.ClubAppearanceRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.feature.club.vo.PublicClubPageResponse;
import semo.back.service.feature.club.vo.PublicClubSummaryResponse;
import semo.back.service.feature.club.vo.ClubParticipationInfo;
import semo.back.service.feature.growth.biz.ClubGrowthCoreQueryService;
import semo.back.service.feature.appearance.biz.ClubThemeCatalog;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class PublicClubDiscoveryService {
    private final ClubRepository clubs;
    private final ClubActivityTagRepository tags;
    private final ClubGrowthCoreQueryService growth;
    private final ImageFileUrlResolver imageUrls;
    private final ClubAppearanceRepository appearances;

    public PublicClubPageResponse search(String query, int page) {
        String normalized = query == null ? "" : query.trim();
        if (normalized.length() > 100 || page < 0 || page > 10000) {
            throw new SemoException.ValidationException("검색어는 100자 이내이며 올바른 페이지를 선택해야 합니다.");
        }
        var results = clubs.searchPublicActiveClubs(normalized, PageRequest.of(page, 12));
        var ids = results.stream().map(Club::getClubId).toList();
        var activityTags = ids.isEmpty() ? List.<ClubActivityTag>of() : tags.findByClubIdIn(ids);
        var cores = growth.getByClubIds(ids);
        Map<Long, String> themeKeys = new HashMap<>();
        if (!ids.isEmpty()) appearances.findAllById(ids)
                .forEach(appearance -> themeKeys.put(appearance.getClubId(), appearance.getThemeKey()));
        var summaries = results.stream().map(club -> summary(club,
                activityTags.stream().filter(tag -> tag.getClubId().equals(club.getClubId())).map(ClubActivityTag::getTagKey).toList(),
                cores.get(club.getClubId()).memberCount(),
                themeKeys.getOrDefault(club.getClubId(), ClubThemeCatalog.DEFAULT_THEME))).toList();
        return new PublicClubPageResponse(normalized, page, results.getTotalElements(), results.hasNext(), summaries);
    }

    public PublicClubSummaryResponse get(Long clubId) {
        var club = clubs.findById(clubId).filter(Club::isActive)
                .filter(item -> "PUBLIC".equals(item.getVisibilityStatus()))
                .orElseThrow(() -> new SemoException.ResourceNotFoundException("공개 모임", "clubId", clubId));
        return summary(club, tags.findByClubIdIn(List.of(clubId)).stream().map(ClubActivityTag::getTagKey).toList(),
                growth.getByClubIds(List.of(clubId)).get(clubId).memberCount(),
                appearances.findById(clubId).map(ClubAppearance::getThemeKey).orElse(ClubThemeCatalog.DEFAULT_THEME));
    }

    private PublicClubSummaryResponse summary(Club club, List<String> activityTags, int memberCount, String themeKey) {
        return new PublicClubSummaryResponse(club.getClubId(), club.getName(), club.getDescription(),
                club.getActivityCategory(), activityTags, club.getRegionLabel(), club.getMembershipPolicy(), memberCount,
                imageUrls.resolveImageUrl(club.getImageFileName()), imageUrls.resolveThumbnailUrl(club.getImageFileName()), themeKey,
                club.getSummary(), club.getAffiliationType(), ClubParticipationInfo.from(club));
    }
}
