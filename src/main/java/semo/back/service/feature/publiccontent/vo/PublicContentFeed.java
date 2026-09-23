package semo.back.service.feature.publiccontent.vo;

import java.util.List;

public record PublicContentFeed(
        List<PublicContentItem> items, boolean hasNext, int page, List<Kind> kinds) {

    public record Kind(String key, String label) {}
}
