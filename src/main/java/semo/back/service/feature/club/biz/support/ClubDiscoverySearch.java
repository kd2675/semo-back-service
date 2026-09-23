package semo.back.service.feature.club.biz.support;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import semo.back.service.database.pub.entity.Club;
import semo.back.service.database.pub.entity.ClubActivityTag;
import semo.back.service.feature.club.vo.ClubActivityCategory;
import semo.back.service.feature.club.vo.ClubActivityTagKey;
import semo.back.service.feature.club.vo.ClubAffiliationType;
import semo.back.service.feature.club.vo.ClubDiscoveryFilter;

public final class ClubDiscoverySearch {
    private ClubDiscoverySearch() {}

    public static Specification<Club> matching(String text, ClubDiscoveryFilter filter) {
        return (club, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();

            conditions.add(cb.isTrue(club.get("active")));
            conditions.add(cb.equal(club.get("visibilityStatus"), "PUBLIC"));

            String[][] filters = {
                {"activityCategory", filter.category()},
                {"regionScope", filter.regionScope()},
                {"regionDepth1Code", filter.province()},
                {"regionDepth2Code", filter.district()},
                {"membershipPolicy", filter.membership()},
                {"affiliationType", filter.affiliation()}
            };

            for (String[] field : filters) {
                if (field[1] != null) {
                    conditions.add(cb.equal(club.get(field[0]), field[1]));
                }
            }

            if (filter.tag() != null) {
                var tags = query.subquery(Integer.class);
                var tag = tags.from(ClubActivityTag.class);

                tags.select(cb.literal(1))
                        .where(
                                cb.equal(tag.get("clubId"), club.get("clubId")),
                                cb.equal(tag.get("tagKey"), filter.tag()));
                conditions.add(cb.exists(tags));
            }

            for (String term : text.toLowerCase(Locale.ROOT).split("\\s+")) {
                if (term.isEmpty()) {
                    continue;
                }

                List<Predicate> matches = new ArrayList<>();

                for (String field :
                        List.of(
                                "name",
                                "summary",
                                "description",
                                "regionLabel",
                                "targetAudience",
                                "meetingSchedule")) {
                    // locate treats %, _ and backslash as literal input, not LIKE wildcards.
                    matches.add(
                            cb.greaterThan(
                                    cb.locate(
                                            cb.lower(cb.coalesce(club.<String>get(field), "")),
                                            term),
                                    0));
                }

                var categories =
                        Arrays.stream(ClubActivityCategory.values())
                                .filter(v -> matches(term, v.name(), v.label()))
                                .map(Enum::name)
                                .toList();

                if (!categories.isEmpty()) {
                    matches.add(club.get("activityCategory").in(categories));
                }

                var affiliations =
                        Arrays.stream(ClubAffiliationType.values())
                                .filter(v -> matches(term, v.name(), v.label()))
                                .map(Enum::name)
                                .toList();

                if (!affiliations.isEmpty()) {
                    matches.add(club.get("affiliationType").in(affiliations));
                }

                var tagKeys =
                        Arrays.stream(ClubActivityTagKey.values())
                                .filter(v -> matches(term, v.name(), v.label()))
                                .map(Enum::name)
                                .toList();
                var tags = query.subquery(Integer.class);
                var tag = tags.from(ClubActivityTag.class);
                Predicate tagMatch =
                        cb.greaterThan(cb.locate(cb.lower(tag.get("tagKey")), term), 0);

                if (!tagKeys.isEmpty()) {
                    tagMatch = cb.or(tagMatch, tag.get("tagKey").in(tagKeys));
                }

                tags.select(cb.literal(1))
                        .where(cb.equal(tag.get("clubId"), club.get("clubId")), tagMatch);
                matches.add(cb.exists(tags));
                conditions.add(cb.or(matches.toArray(Predicate[]::new)));
            }

            return cb.and(conditions.toArray(Predicate[]::new));
        };
    }

    private static boolean matches(String term, String key, String label) {
        return key.toLowerCase(Locale.ROOT).contains(term)
                || label.toLowerCase(Locale.ROOT).contains(term);
    }
}
