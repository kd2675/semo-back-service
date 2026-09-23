package semo.back.service.database.pub.repository;

public record ProfileBadgeRow(
        Long profileId, int displayOrder, String id, String title, String category, int tier) {}
