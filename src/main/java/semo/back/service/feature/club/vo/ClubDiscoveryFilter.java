package semo.back.service.feature.club.vo;

import java.util.Locale;
import java.util.Set;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.club.biz.catalog.ClubRegionCatalog;

public record ClubDiscoveryFilter(
        String category,
        String tag,
        String regionScope,
        String province,
        String district,
        String membership,
        String affiliation,
        String sort) {

    public static ClubDiscoveryFilter empty() {
        return new ClubDiscoveryFilter(null, null, null, null, null, null, null, null);
    }

    public ClubDiscoveryFilter normalized(ClubRegionCatalog regions) {
        String category = enumValue(this.category, ClubActivityCategory.class);
        String tag = enumValue(this.tag, ClubActivityTagKey.class);
        String scope = enumValue(regionScope, ClubRegionScope.class);
        String affiliation = enumValue(this.affiliation, ClubAffiliationType.class);
        String membership = clean(this.membership);
        String sort = clean(this.sort);
        String province = clean(this.province);
        String district = clean(this.district);

        if (tag != null
                && category != null
                && !ClubActivityTagKey.valueOf(tag).category().name().equals(category)) {
            throw new SemoException.ValidationException("카테고리에 맞는 세부 활동을 선택해주세요.");
        }
        if (membership != null && !Set.of("OPEN", "APPROVAL").contains(membership)) {
            throw new SemoException.ValidationException("지원하지 않는 가입 방식입니다.");
        }
        if (sort != null && !Set.of("LATEST", "NAME").contains(sort)) {
            throw new SemoException.ValidationException("지원하지 않는 검색 정렬입니다.");
        }
        if (district != null && province == null) {
            throw new SemoException.ValidationException("시·군·구 검색에는 시·도 선택이 필요합니다.");
        }

        if (province != null) {
            if (scope != null && !scope.equals("OFFLINE")) {
                throw new SemoException.ValidationException("온라인·전국 검색에는 특정 지역을 함께 지정할 수 없습니다.");
            }

            var region = regions.resolve("OFFLINE", province, district, null, null);

            scope = region.regionScope();
            province = region.regionDepth1Code();
            district = region.regionDepth2Code();
        }

        return new ClubDiscoveryFilter(
                category,
                tag,
                scope,
                province,
                district,
                membership,
                affiliation,
                sort == null ? "LATEST" : sort);
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> String enumValue(String value, Class<E> type) {
        String normalized = clean(value);

        if (normalized == null) {
            return null;
        }

        try {
            return Enum.valueOf(type, normalized).name();
        } catch (IllegalArgumentException exception) {
            throw new SemoException.ValidationException("지원하지 않는 검색 조건입니다. 조건을 초기화하고 다시 선택해주세요.");
        }
    }
}
