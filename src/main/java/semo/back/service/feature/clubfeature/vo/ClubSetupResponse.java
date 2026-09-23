package semo.back.service.feature.clubfeature.vo;

import java.util.List;

public record ClubSetupResponse(
        Long clubId,
        String clubName,
        int completedCount,
        int totalCount,
        List<Step> steps,
        List<Starter> starters,
        List<ClubFeatureResponse> features) {

    public record Step(
            String key, String title, String description, String href, boolean completed) {}

    public record Starter(String key, String title, String description, List<String> featureKeys) {}
}
