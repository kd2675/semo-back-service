package semo.back.service.support;

import java.time.Clock;
import java.time.ZoneId;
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

import semo.back.service.feature.poll.biz.ClubVoteReminderService;

/** Explicit reminder dispatch in the disposable H2; never included in the production jar. */
@TestConfiguration(proxyBeanMethods = false)
public class PollReminderJourneyFixture {
    @Bean
    FilterRegistrationBean<Filter> pollReminderFixture(
            @Qualifier("pubMasterDatasource") DataSource source, ClubVoteReminderService service) {
        Filter fixture =
                (request, response, chain) -> {
                    var http = (HttpServletRequest) request;
                    var result = (HttpServletResponse) response;
                    var path =
                            Pattern.compile(
                                            "/api/semo/v1/__journey-fixture/poll-reminder/([1-9][0-9]*)/([1-9][0-9]*)")
                                    .matcher(http.getRequestURI());
                    if (!"POST".equals(http.getMethod())
                            || !path.matches()
                            || !"semo-disposable-h2".equals(http.getHeader("X-Journey-Fixture"))
                            || !Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1")
                                    .contains(http.getRemoteAddr())) {
                        result.setStatus(404);
                        return;
                    }
                    long clubId = Long.parseLong(path.group(1)),
                            voteId = Long.parseLong(path.group(2));
                    try (var connection = source.getConnection()) {
                        if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                            result.setStatus(403);
                            return;
                        }
                        try (var owner =
                                connection.prepareStatement(
                                        "SELECT 1 FROM club_member m JOIN profile_user p ON"
                                            + " p.profile_id=m.profile_id WHERE m.club_id=? AND"
                                            + " m.role_code='OWNER' AND"
                                            + " m.membership_status='ACTIVE' AND p.user_key=?")) {
                            owner.setLong(1, clubId);
                            owner.setString(2, http.getHeader("X-User-Key"));
                            try (var rows = owner.executeQuery()) {
                                if (!rows.next()) {
                                    result.setStatus(403);
                                    return;
                                }
                            }
                        }
                        service.dispatch(
                                clubId, voteId, Clock.system(ZoneId.of("Asia/Seoul")));
                        result.setContentType("application/json");
                        result.getWriter().write("{\"fixture\":\"semo-disposable-h2\"}");
                    } catch (Exception e) {
                        throw new ServletException("Disposable poll reminder fixture failed", e);
                    }
                };
        var registration = new FilterRegistrationBean<Filter>();
        registration.setFilter(fixture);
        registration.addUrlPatterns("/api/semo/v1/__journey-fixture/poll-reminder/*");
        return registration;
    }
}
