package semo.back.service.feature.club.vo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateClubSettingsRequest(
        @Size(max = 30, message = "활동 카테고리 값이 올바르지 않습니다.") String activityCategory,
        List<String> activityTags,
        @Size(max = 30, message = "소속 유형 값이 올바르지 않습니다.") String affiliationType,
        @Size(max = 20, message = "지역 범위 값이 올바르지 않습니다.") String regionScope,
        @Size(max = 10, message = "시도 코드는 10자 이하여야 합니다.") String regionDepth1Code,
        @Size(max = 10, message = "시군구 코드는 10자 이하여야 합니다.") String regionDepth2Code,
        @Size(max = 60, message = "시도명은 60자 이하여야 합니다.") String regionDepth1Name,
        @Size(max = 60, message = "시군구명은 60자 이하여야 합니다.") String regionDepth2Name,
        @Size(min = 1, max = 120, message = "모임 이름은 1~120자여야 합니다.") String name,
        @Size(max = 2000, message = "모임 소개는 2000자 이하여야 합니다.") String description,
        @Size(max = 255, message = "이미지 파일 이름이 너무 깁니다.") String fileName,
        Boolean removeImage,
        @Size(max = 255, message = "한 줄 소개는 255자 이하여야 합니다.") String summary,
        @Valid ClubParticipationInfo participationInfo,
        @Size(max = 20, message = "공개 범위 값이 올바르지 않습니다.") String visibilityStatus,
        @Size(max = 20, message = "가입 방식 값이 올바르지 않습니다.") String membershipPolicy) {

    public UpdateClubSettingsRequest(
            String activityCategory,
            List<String> activityTags,
            String affiliationType,
            String regionScope,
            String regionDepth1Code,
            String regionDepth2Code,
            String regionDepth1Name,
            String regionDepth2Name,
            String name,
            String description,
            String fileName,
            Boolean removeImage) {
        this(
                activityCategory,
                activityTags,
                affiliationType,
                regionScope,
                regionDepth1Code,
                regionDepth2Code,
                regionDepth1Name,
                regionDepth2Name,
                name,
                description,
                fileName,
                removeImage,
                null,
                null,
                null,
                null);
    }

    public UpdateClubSettingsRequest(
            String activityCategory,
            List<String> activityTags,
            String affiliationType,
            String regionScope,
            String regionDepth1Code,
            String regionDepth2Code,
            String regionDepth1Name,
            String regionDepth2Name,
            String name,
            String description) {
        this(
                activityCategory,
                activityTags,
                affiliationType,
                regionScope,
                regionDepth1Code,
                regionDepth2Code,
                regionDepth1Name,
                regionDepth2Name,
                name,
                description,
                null,
                null);
    }

    public UpdateClubSettingsRequest(
            String activityCategory,
            List<String> activityTags,
            String affiliationType,
            String regionScope,
            String regionDepth1Code,
            String regionDepth2Code,
            String regionDepth1Name,
            String regionDepth2Name) {
        this(
                activityCategory,
                activityTags,
                affiliationType,
                regionScope,
                regionDepth1Code,
                regionDepth2Code,
                regionDepth1Name,
                regionDepth2Name,
                null,
                null);
    }
}
