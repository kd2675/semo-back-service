package semo.back.service.support;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Set;

import javax.sql.DataSource;

import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;

import semo.back.service.feature.profile.biz.PersonalAchievementCatalog;

/** Browser/HTTP fixture only. Impossible to load from a production artifact or write to MySQL. */
@TestConfiguration(proxyBeanMethods = false)
public class ProfileBadgeJourneyFixture {
    @Bean
    FilterRegistrationBean<Filter> profileBadgeFixture(
            @Qualifier("pubMasterDatasource") DataSource dataSource) {
        Filter fixture =
                (request, response, chain) -> {
                    var http = (HttpServletRequest) request;
                    var result = (HttpServletResponse) response;

                    result.setContentType("application/json");

                    String userKey = http.getHeader("X-User-Key");

                    if (!"POST".equals(http.getMethod())
                            || !"semo-disposable-h2".equals(http.getHeader("X-Journey-Fixture"))
                            || !Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1")
                                    .contains(http.getRemoteAddr())
                            || userKey == null
                            || userKey.isBlank()) {
                        result.setStatus(404);

                        return;
                    }

                    try (var connection = dataSource.getConnection()) {
                        if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                            result.setStatus(403);

                            return;
                        }

                        connection.setAutoCommit(false);

                        Long profileId;

                        try (var find =
                                connection.prepareStatement(
                                        "SELECT profile_id FROM profile_user WHERE user_key = ?")) {
                            find.setString(1, userKey);

                            try (var rows = find.executeQuery()) {
                                if (!rows.next()) {
                                    result.setStatus(404);

                                    return;
                                }

                                profileId = rows.getLong(1);
                            }
                        }

                        Set<String> ids =
                                Set.of(
                                        "first-club",
                                        "first-meeting",
                                        "five-volunteer-hours",
                                        "first-duty");

                        for (var definition : PersonalAchievementCatalog.DEFINITIONS) {
                            if (!ids.contains(definition.id())) {
                                continue;
                            }

                            try (var insert =
                                    connection.prepareStatement(
                                            """
                            INSERT INTO personal_achievement (profile_id,challenge_id,title,description,reward_type,category,metric_key,
                                earned_value,target_value,unit,tier,evidence_label,criteria_version,earned_at)
                            SELECT ?,?,?,?,?,?,?,?,?,?,?,?,1,? WHERE NOT EXISTS
                                (SELECT 1 FROM personal_achievement WHERE profile_id = ? AND challenge_id = ?)
                            """)) {
                                insert.setLong(1, profileId);
                                insert.setString(2, definition.id());
                                insert.setString(3, definition.title());
                                insert.setString(4, definition.description());
                                insert.setString(5, definition.rewardType());
                                insert.setString(6, definition.category());
                                insert.setString(7, definition.metric().name());
                                insert.setLong(8, definition.target());
                                insert.setLong(9, definition.target());
                                insert.setString(10, definition.unit());
                                insert.setInt(11, definition.tier());
                                insert.setString(12, definition.evidenceLabel());
                                insert.setTimestamp(
                                        13,
                                        Timestamp.valueOf(LocalDateTime.of(2026, 9, 10, 12, 0)));
                                insert.setLong(14, profileId);
                                insert.setString(15, definition.id());
                                insert.executeUpdate();
                            }
                        }

                        connection.commit();
                        result.getWriter()
                                .write(
                                        "{\"success\":true,\"data\":{\"fixture\":\"semo-disposable-h2\",\"profileId\":"
                                                + profileId
                                                + "}}");
                    } catch (Exception failure) {
                        throw new ServletException(
                                "Disposable profile badge fixture failed", failure);
                    }
                };
        var registration = new FilterRegistrationBean<Filter>();

        registration.setFilter(fixture);
        registration.addUrlPatterns("/api/semo/v1/__journey-fixture/profile-badges");

        return registration;
    }
}
