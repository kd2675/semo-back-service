package semo.back.service.support;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Set;
import java.util.regex.Pattern;

import javax.sql.DataSource;

import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;

/** Historical records in the disposable H2 only; never packaged with the application. */
@TestConfiguration(proxyBeanMethods = false)
public class StatisticsJourneyFixture {
    @Bean
    FilterRegistrationBean<Filter> statisticsHistoryFixture(
            @Qualifier("pubMasterDatasource") DataSource source) {
        Filter fixture =
                (request, response, chain) -> {
                    var http = (HttpServletRequest) request;
                    var result = (HttpServletResponse) response;
                    var path =
                            Pattern.compile(
                                            "/api/semo/v1/__journey-fixture/statistics/([1-9][0-9]*)")
                                    .matcher(http.getRequestURI());

                    if (!"POST".equals(http.getMethod())
                            || !path.matches()
                            || !"semo-disposable-h2".equals(http.getHeader("X-Journey-Fixture"))
                            || !Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1")
                                    .contains(http.getRemoteAddr())) {
                        result.setStatus(404);

                        return;
                    }

                    long clubId = Long.parseLong(path.group(1));

                    try (var connection = source.getConnection()) {
                        if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                            result.setStatus(403);

                            return;
                        }

                        connection.setAutoCommit(false);

                        try (var owner =
                                connection.prepareStatement(
                                        "SELECT 1 FROM club_member m JOIN profile_user p ON p.profile_id=m.profile_id WHERE m.club_id=? AND p.user_key=? AND m.role_code='OWNER'")) {
                            owner.setLong(1, clubId);
                            owner.setString(2, http.getHeader("X-User-Key"));

                            try (var found = owner.executeQuery()) {
                                if (!found.next()) {
                                    result.setStatus(403);

                                    return;
                                }
                            }
                        }

                        var now =
                                LocalDateTime.now(ZoneId.of("Asia/Seoul"))
                                        .withSecond(0)
                                        .withNano(0);
                        var memberIds = new ArrayList<Long>();

                        try (var query =
                                connection.prepareStatement(
                                        "SELECT club_member_id FROM club_member WHERE club_id=? ORDER BY club_member_id")) {
                            query.setLong(1, clubId);

                            try (var rows = query.executeQuery()) {
                                while (rows.next()) {
                                    memberIds.add(rows.getLong(1));
                                }
                            }
                        }

                        for (int i = 0; i < memberIds.size(); i++) {
                            try (var update =
                                    connection.prepareStatement(
                                            "UPDATE club_member SET joined_at=? WHERE club_member_id=?")) {
                                update.setTimestamp(
                                        1, Timestamp.valueOf(now.minusDays(3L + i * 11L)));
                                update.setLong(2, memberIds.get(i));
                                update.executeUpdate();
                            }
                        }

                        try (var insert =
                                connection.prepareStatement(
                                        "INSERT INTO club_activity_log (club_id,actor_club_member_id,actor_display_name,subject,detail_text,status_code,create_date,update_date) VALUES (?,?,?,?,?,?,?,?)")) {
                            for (int day = 1; day <= 65; day++) {
                                for (int entry = 0; entry < day % 4 + 1; entry++) {
                                    insert.setLong(1, clubId);
                                    insert.setLong(2, memberIds.get(day % memberIds.size()));
                                    insert.setString(3, "Statistics fixture");
                                    insert.setString(4, "운영 기록");
                                    insert.setString(5, "통계 HTTP 검증용 기록");
                                    insert.setString(6, day % 13 == 0 ? "FAIL" : "SUCCESS");
                                    insert.setTimestamp(7, Timestamp.valueOf(now.minusDays(day)));
                                    insert.setTimestamp(8, Timestamp.valueOf(now.minusDays(day)));
                                    insert.addBatch();
                                }
                            }

                            insert.executeBatch();
                        }

                        for (String sql :
                                new String[] {
                                    "UPDATE todo_item SET completed_at=? WHERE club_id=? AND status_code='COMPLETED'",
                                    "UPDATE finance_payment SET paid_at=? WHERE club_id=? AND payment_status_code='PAID'"
                                }) {
                            try (var update = connection.prepareStatement(sql)) {
                                update.setTimestamp(1, Timestamp.valueOf(now.minusDays(2)));
                                update.setLong(2, clubId);
                                update.executeUpdate();
                            }
                        }

                        connection.commit();
                        result.setContentType("application/json");
                        result.getWriter()
                                .write(
                                        "{\"fixture\":\"semo-disposable-h2\",\"clubId\":"
                                                + clubId
                                                + "}");
                    } catch (Exception failure) {
                        throw new ServletException("Disposable statistics fixture failed", failure);
                    }
                };
        var registration = new FilterRegistrationBean<Filter>();

        registration.setFilter(fixture);
        registration.addUrlPatterns("/api/semo/v1/__journey-fixture/statistics/*");

        return registration;
    }
}
