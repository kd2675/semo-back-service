package semo.back.service.feature.publiccontent.vo;

public record PublicContentItem(
        String key,
        String featureKey,
        String label,
        Long contentId,
        String title,
        String summary,
        String status,
        String dateLabel,
        String startDate,
        String endDate,
        String publishedAt,
        String href) {}
