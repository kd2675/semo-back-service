package semo.back.service.support;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Set;
import java.util.regex.Pattern;

import javax.sql.DataSource;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import jakarta.servlet.Filter;

import semo.back.service.SemoBackServiceApplication;
import semo.back.service.database.pub.repository.DashboardWidgetCatalogRepository;
import semo.back.service.database.pub.repository.FeatureCatalogRepository;

/** Disposable H2 server for HTTP/browser journeys. Never included in the production jar. */
public final class JourneyTestServer {
    public static void main(String[] args) {
        SpringApplication application =
                new SpringApplication(
                        SemoBackServiceApplication.class,
                        JourneyConfiguration.class,
                        ProfileBadgeJourneyFixture.class,
                        StatisticsJourneyFixture.class,
                        PollReminderJourneyFixture.class);

        application.addInitializers(context -> validateDatabase(context.getEnvironment()));
        application.addListeners(
                (ApplicationListener<ApplicationReadyEvent>)
                        event -> {
                            var context = event.getApplicationContext();

                            TestCatalogSeeder.seedFeatureCatalogs(
                                    context.getBean(FeatureCatalogRepository.class));
                            TestCatalogSeeder.seedDashboardWidgetCatalogs(
                                    context.getBean(DashboardWidgetCatalogRepository.class));
                            TestCatalogSeeder.seedPositionPermissions(
                                    context.getBean(
                                            semo.back.service.database.pub.repository
                                                    .FeaturePermissionCatalogRepository.class));
                        });

        String[] safeArgs =
                java.util.stream.Stream.concat(
                                java.util.Arrays.stream(args),
                                java.util.stream.Stream.of("--spring.profiles.active=test"))
                        .toArray(String[]::new);

        application.run(safeArgs);
    }

    static void validateDatabase(org.springframework.core.env.Environment environment) {
        for (String source : java.util.List.of("master", "slave1")) {
            String url = environment.getProperty("database.datasource.pub." + source + ".url", "");
            String driver =
                    environment.getProperty(
                            "database.datasource.pub." + source + ".driver-class-name", "");

            if (!url.startsWith("jdbc:h2:mem:") || !"org.h2.Driver".equals(driver)) {
                throw new IllegalStateException(
                        "Journey server requires an isolated H2 memory database: " + source);
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class JourneyConfiguration {
        // Time passage for one disposable journey row; never changes the server clock.
        @Bean
        FilterRegistrationBean<Filter> journeyTimeFixture(
                @Qualifier("pubMasterDatasource") DataSource dataSource) {
            Filter fixture =
                    (request, response, chain) -> {
                        var http = (HttpServletRequest) request;
                        var result = (HttpServletResponse) response;

                        result.setContentType("application/json");

                        var path =
                                Pattern.compile(
                                                "/api/semo/v1/__journey-fixture/(duties|carpool)/([1-9][0-9]*)/elapsed")
                                        .matcher(http.getRequestURI());

                        if (!"POST".equals(http.getMethod())
                                || !"semo-disposable-h2".equals(http.getHeader("X-Journey-Fixture"))
                                || !Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1")
                                        .contains(http.getRemoteAddr())
                                || !path.matches()) {
                            result.setStatus(404);
                            result.getWriter().write("{\"fixture\":\"unavailable\"}");

                            return;
                        }

                        String phase = http.getParameter("phase");
                        long clubId;
                        long recordId;

                        try {
                            clubId = Long.parseLong(http.getParameter("clubId"));
                            recordId = Long.parseLong(path.group(2));

                            if (clubId <= 0
                                    || phase == null
                                    || !Set.of("STARTED", "ENDED").contains(phase)) {
                                throw new IllegalArgumentException();
                            }
                        } catch (IllegalArgumentException invalid) {
                            result.setStatus(400);
                            result.getWriter().write("{\"fixture\":\"invalid phase or club\"}");

                            return;
                        }

                        try (var connection = dataSource.getConnection()) {
                            if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                                result.setStatus(403);
                                result.getWriter()
                                        .write("{\"fixture\":\"H2 memory database required\"}");

                                return;
                            }

                            LocalDateTime now =
                                    LocalDateTime.now(ZoneId.of("Asia/Seoul"))
                                            .withSecond(0)
                                            .withNano(0);
                            String updateSql =
                                    "duties".equals(path.group(1))
                                            ? "UPDATE duty_shift SET starts_at = ?, ends_at = ? WHERE duty_shift_id = ? AND club_id = ?"
                                            : "UPDATE carpool_ride SET departs_at = ?, arrives_at = ? WHERE carpool_ride_id = ? AND club_id = ?";

                            try (var statement = connection.prepareStatement(updateSql)) {
                                statement.setTimestamp(
                                        1,
                                        Timestamp.valueOf(
                                                now.minusHours("ENDED".equals(phase) ? 2 : 1)));
                                statement.setTimestamp(
                                        2,
                                        Timestamp.valueOf(
                                                "ENDED".equals(phase)
                                                        ? now.minusHours(1)
                                                        : now.plusHours(1)));
                                statement.setLong(3, recordId);
                                statement.setLong(4, clubId);

                                int updated = statement.executeUpdate();

                                result.setStatus(updated == 1 ? 200 : 404);
                                result.getWriter()
                                        .write(
                                                "{\"fixture\":\"semo-disposable-h2\",\"updated\":"
                                                        + updated
                                                        + ",\"phase\":\""
                                                        + phase
                                                        + "\"}");
                            }
                        } catch (SQLException failure) {
                            throw new ServletException(
                                    "Disposable journey time fixture failed", failure);
                        }
                    };
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();

            registration.setFilter(fixture);
            registration.addUrlPatterns(
                    "/api/semo/v1/__journey-fixture/duties/*",
                    "/api/semo/v1/__journey-fixture/carpool/*");

            return registration;
        }

        @Bean
        FilterRegistrationBean<Filter> mentoringDeadlineFixture(
                @Qualifier("pubMasterDatasource") DataSource dataSource) {
            Filter fixture =
                    (request, response, chain) -> {
                        var http = (HttpServletRequest) request;
                        var result = (HttpServletResponse) response;

                        result.setContentType("application/json");

                        var path =
                                Pattern.compile(
                                                "/api/semo/v1/__journey-fixture/mentoring/([1-9][0-9]*)/expired")
                                        .matcher(http.getRequestURI());

                        if (!"POST".equals(http.getMethod())
                                || !"semo-disposable-h2".equals(http.getHeader("X-Journey-Fixture"))
                                || !Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1")
                                        .contains(http.getRemoteAddr())
                                || !path.matches()) {
                            result.setStatus(404);
                            result.getWriter().write("{\"fixture\":\"unavailable\"}");

                            return;
                        }

                        String phase =
                                http.getParameter("phase") == null
                                        ? "EXPIRED"
                                        : http.getParameter("phase");
                        long clubId;
                        long matchId;

                        try {
                            clubId = Long.parseLong(http.getParameter("clubId"));
                            matchId = Long.parseLong(path.group(1));

                            if (clubId <= 0 || !Set.of("DUE", "EXPIRED").contains(phase)) {
                                throw new IllegalArgumentException();
                            }
                        } catch (IllegalArgumentException invalid) {
                            result.setStatus(400);
                            result.getWriter().write("{\"fixture\":\"invalid phase or club\"}");

                            return;
                        }

                        try (var connection = dataSource.getConnection()) {
                            if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                                result.setStatus(403);
                                result.getWriter()
                                        .write("{\"fixture\":\"H2 memory database required\"}");

                                return;
                            }

                            try (var statement =
                                    connection.prepareStatement(
                                            "UPDATE mentoring_match SET response_due_date = ? WHERE mentoring_match_id = ? AND club_id = ?")) {
                                var today = java.time.LocalDate.now(ZoneId.of("Asia/Seoul"));

                                statement.setDate(
                                        1,
                                        java.sql.Date.valueOf(
                                                "DUE".equals(phase) ? today : today.minusDays(1)));
                                statement.setLong(2, matchId);
                                statement.setLong(3, clubId);

                                int updated = statement.executeUpdate();

                                result.setStatus(updated == 1 ? 200 : 404);
                                result.getWriter()
                                        .write(
                                                "{\"fixture\":\"semo-disposable-h2\",\"updated\":"
                                                        + updated
                                                        + ",\"phase\":\""
                                                        + phase
                                                        + "\"}");
                            }
                        } catch (SQLException failure) {
                            throw new ServletException(
                                    "Disposable mentoring deadline fixture failed", failure);
                        }
                    };
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();

            registration.setFilter(fixture);
            registration.addUrlPatterns("/api/semo/v1/__journey-fixture/mentoring/*");

            return registration;
        }

        @Bean
        FilterRegistrationBean<Filter> benefitDeadlineFixture(
                @Qualifier("pubMasterDatasource") DataSource dataSource) {
            Filter fixture =
                    (request, response, chain) -> {
                        var http = (HttpServletRequest) request;
                        var result = (HttpServletResponse) response;

                        result.setContentType("application/json");

                        var path =
                                Pattern.compile(
                                                "/api/semo/v1/__journey-fixture/benefits/([1-9][0-9]*)/expired")
                                        .matcher(http.getRequestURI());

                        if (!"POST".equals(http.getMethod())
                                || !"semo-disposable-h2".equals(http.getHeader("X-Journey-Fixture"))
                                || !Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1")
                                        .contains(http.getRemoteAddr())
                                || !path.matches()) {
                            result.setStatus(404);
                            result.getWriter().write("{\"fixture\":\"unavailable\"}");

                            return;
                        }

                        String phase =
                                http.getParameter("phase") == null
                                        ? "EXPIRED"
                                        : http.getParameter("phase");
                        long clubId;
                        long benefitId;

                        try {
                            clubId = Long.parseLong(http.getParameter("clubId"));
                            benefitId = Long.parseLong(path.group(1));

                            if (clubId <= 0 || !Set.of("DUE", "EXPIRED").contains(phase)) {
                                throw new IllegalArgumentException();
                            }
                        } catch (IllegalArgumentException invalid) {
                            result.setStatus(400);
                            result.getWriter().write("{\"fixture\":\"invalid phase or club\"}");

                            return;
                        }

                        try (var connection = dataSource.getConnection()) {
                            if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                                result.setStatus(403);
                                result.getWriter()
                                        .write("{\"fixture\":\"H2 memory database required\"}");

                                return;
                            }

                            try (var statement =
                                    connection.prepareStatement(
                                            "UPDATE membership_benefit SET ends_on = ?, starts_on = LEAST(starts_on, ?) WHERE membership_benefit_id = ? AND club_id = ?")) {
                                var today = java.time.LocalDate.now(ZoneId.of("Asia/Seoul"));

                                statement.setDate(
                                        1,
                                        java.sql.Date.valueOf(
                                                "DUE".equals(phase) ? today : today.minusDays(1)));
                                statement.setDate(2, java.sql.Date.valueOf(today.minusDays(1)));
                                statement.setLong(3, benefitId);
                                statement.setLong(4, clubId);

                                int updated = statement.executeUpdate();

                                result.setStatus(updated == 1 ? 200 : 404);
                                result.getWriter()
                                        .write(
                                                "{\"fixture\":\"semo-disposable-h2\",\"updated\":"
                                                        + updated
                                                        + ",\"phase\":\""
                                                        + phase
                                                        + "\"}");
                            }
                        } catch (SQLException failure) {
                            throw new ServletException(
                                    "Disposable benefits deadline fixture failed", failure);
                        }
                    };
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();

            registration.setFilter(fixture);
            registration.addUrlPatterns("/api/semo/v1/__journey-fixture/benefits/*");

            return registration;
        }

        @Bean
        FilterRegistrationBean<Filter> sponsorshipDeadlineFixture(
                @Qualifier("pubMasterDatasource") DataSource dataSource) {
            Filter fixture =
                    (request, response, chain) -> {
                        var http = (HttpServletRequest) request;
                        var result = (HttpServletResponse) response;

                        result.setContentType("application/json");

                        var path =
                                Pattern.compile(
                                                "/api/semo/v1/__journey-fixture/sponsorships/([1-9][0-9]*)/expired")
                                        .matcher(http.getRequestURI());

                        if (!"POST".equals(http.getMethod())
                                || !"semo-disposable-h2".equals(http.getHeader("X-Journey-Fixture"))
                                || !Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1")
                                        .contains(http.getRemoteAddr())
                                || !path.matches()) {
                            result.setStatus(404);
                            result.getWriter().write("{\"fixture\":\"unavailable\"}");

                            return;
                        }

                        String phase =
                                http.getParameter("phase") == null
                                        ? "EXPIRED"
                                        : http.getParameter("phase");
                        long clubId;
                        long agreementId;

                        try {
                            clubId = Long.parseLong(http.getParameter("clubId"));
                            agreementId = Long.parseLong(path.group(1));

                            if (clubId <= 0 || !Set.of("DUE", "EXPIRED").contains(phase)) {
                                throw new IllegalArgumentException();
                            }
                        } catch (IllegalArgumentException invalid) {
                            result.setStatus(400);
                            result.getWriter().write("{\"fixture\":\"invalid phase or club\"}");

                            return;
                        }

                        try (var connection = dataSource.getConnection()) {
                            if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                                result.setStatus(403);
                                result.getWriter()
                                        .write("{\"fixture\":\"H2 memory database required\"}");

                                return;
                            }

                            connection.setAutoCommit(false);

                            try {
                                var today = java.time.LocalDate.now(ZoneId.of("Asia/Seoul"));
                                var newEnd =
                                        java.sql.Date.valueOf(
                                                "DUE".equals(phase) ? today : today.minusDays(1));
                                int updated;

                                try (var statement =
                                        connection.prepareStatement(
                                                "UPDATE sponsorship_agreement SET ends_on = ?, starts_on = LEAST(starts_on, ?) WHERE sponsorship_agreement_id = ? AND club_id = ?")) {
                                    statement.setDate(1, newEnd);
                                    statement.setDate(2, java.sql.Date.valueOf(today.minusDays(1)));
                                    statement.setLong(3, agreementId);
                                    statement.setLong(4, clubId);
                                    updated = statement.executeUpdate();
                                }

                                if (updated == 1) {
                                    try (var statement =
                                            connection.prepareStatement(
                                                    "UPDATE sponsorship_obligation SET due_on = LEAST(due_on, ?) WHERE sponsorship_agreement_id = ? AND club_id = ?")) {
                                        statement.setDate(1, newEnd);
                                        statement.setLong(2, agreementId);
                                        statement.setLong(3, clubId);
                                        statement.executeUpdate();
                                    }

                                    connection.commit();
                                } else {
                                    connection.rollback();
                                }

                                result.setStatus(updated == 1 ? 200 : 404);
                                result.getWriter()
                                        .write(
                                                "{\"fixture\":\"semo-disposable-h2\",\"updated\":"
                                                        + updated
                                                        + ",\"phase\":\""
                                                        + phase
                                                        + "\"}");
                            } catch (SQLException | RuntimeException failure) {
                                connection.rollback();

                                throw failure;
                            }
                        } catch (SQLException failure) {
                            throw new ServletException(
                                    "Disposable sponsorships deadline fixture failed", failure);
                        }
                    };
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();

            registration.setFilter(fixture);
            registration.addUrlPatterns("/api/semo/v1/__journey-fixture/sponsorships/*");

            return registration;
        }

        @Bean
        FilterRegistrationBean<Filter> volunteerHoursAgeFixture(
                @Qualifier("pubMasterDatasource") DataSource dataSource) {
            Filter fixture =
                    (request, response, chain) -> {
                        var http = (HttpServletRequest) request;
                        var result = (HttpServletResponse) response;

                        result.setContentType("application/json");

                        var path =
                                Pattern.compile(
                                                "/api/semo/v1/__journey-fixture/volunteer-hours/([1-9][0-9]*)/aged")
                                        .matcher(http.getRequestURI());

                        if (!"POST".equals(http.getMethod())
                                || !"semo-disposable-h2".equals(http.getHeader("X-Journey-Fixture"))
                                || !Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1")
                                        .contains(http.getRemoteAddr())
                                || !path.matches()) {
                            result.setStatus(404);
                            result.getWriter().write("{\"fixture\":\"unavailable\"}");

                            return;
                        }

                        long clubId;
                        long claimId;

                        try {
                            clubId = Long.parseLong(http.getParameter("clubId"));
                            claimId = Long.parseLong(path.group(1));

                            if (clubId <= 0) {
                                throw new IllegalArgumentException();
                            }
                        } catch (IllegalArgumentException invalid) {
                            result.setStatus(400);
                            result.getWriter().write("{\"fixture\":\"invalid club\"}");

                            return;
                        }

                        try (var connection = dataSource.getConnection()) {
                            if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                                result.setStatus(403);
                                result.getWriter()
                                        .write("{\"fixture\":\"H2 memory database required\"}");

                                return;
                            }

                            try (var statement =
                                    connection.prepareStatement(
                                            "UPDATE volunteer_time_claim SET submitted_at = ? WHERE volunteer_time_claim_id = ? AND club_id = ?")) {
                                var cutoff =
                                        LocalDateTime.now(ZoneId.of("Asia/Seoul"))
                                                .withSecond(0)
                                                .withNano(0)
                                                .minusDays(8);

                                statement.setTimestamp(1, Timestamp.valueOf(cutoff));
                                statement.setLong(2, claimId);
                                statement.setLong(3, clubId);

                                int updated = statement.executeUpdate();

                                result.setStatus(updated == 1 ? 200 : 404);
                                result.getWriter()
                                        .write(
                                                "{\"fixture\":\"semo-disposable-h2\",\"updated\":"
                                                        + updated
                                                        + "}");
                            }
                        } catch (SQLException failure) {
                            throw new ServletException(
                                    "Disposable volunteer-hours age fixture failed", failure);
                        }
                    };
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();

            registration.setFilter(fixture);
            registration.addUrlPatterns("/api/semo/v1/__journey-fixture/volunteer-hours/*");

            return registration;
        }

        @Bean
        FilterRegistrationBean<Filter> lockersPhaseFixture(
                @Qualifier("pubMasterDatasource") DataSource dataSource) {
            Filter fixture =
                    (request, response, chain) -> {
                        var http = (HttpServletRequest) request;
                        var result = (HttpServletResponse) response;

                        result.setContentType("application/json");

                        var path =
                                Pattern.compile(
                                                "/api/semo/v1/__journey-fixture/lockers/([1-9][0-9]*)/phase")
                                        .matcher(http.getRequestURI());

                        if (!"POST".equals(http.getMethod())
                                || !"semo-disposable-h2".equals(http.getHeader("X-Journey-Fixture"))
                                || !Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1")
                                        .contains(http.getRemoteAddr())
                                || !path.matches()) {
                            result.setStatus(404);
                            result.getWriter().write("{\"fixture\":\"unavailable\"}");

                            return;
                        }

                        String phase = http.getParameter("phase");
                        long clubId;
                        long allocationId;

                        try {
                            clubId = Long.parseLong(http.getParameter("clubId"));
                            allocationId = Long.parseLong(path.group(1));

                            if (clubId <= 0
                                    || phase == null
                                    || !Set.of("OFFER_DUE", "OFFER_EXPIRED", "TERM_EXPIRED")
                                            .contains(phase)) {
                                throw new IllegalArgumentException();
                            }
                        } catch (IllegalArgumentException invalid) {
                            result.setStatus(400);
                            result.getWriter().write("{\"fixture\":\"invalid club or phase\"}");

                            return;
                        }

                        try (var connection = dataSource.getConnection()) {
                            if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                                result.setStatus(403);
                                result.getWriter()
                                        .write("{\"fixture\":\"H2 memory database required\"}");

                                return;
                            }

                            String column =
                                    "TERM_EXPIRED".equals(phase) ? "ends_on" : "offer_due_at";

                            try (var statement =
                                    connection.prepareStatement(
                                            "UPDATE locker_allocation SET "
                                                    + column
                                                    + " = ? WHERE locker_allocation_id = ? AND club_id = ?")) {
                                var now =
                                        LocalDateTime.now(ZoneId.of("Asia/Seoul"))
                                                .withSecond(0)
                                                .withNano(0);

                                if ("TERM_EXPIRED".equals(phase)) {
                                    statement.setDate(
                                            1,
                                            java.sql.Date.valueOf(now.toLocalDate().minusDays(1)));
                                } else {
                                    statement.setTimestamp(
                                            1,
                                            Timestamp.valueOf(
                                                    "OFFER_EXPIRED".equals(phase)
                                                            ? now.minusMinutes(1)
                                                            : now));
                                }

                                statement.setLong(2, allocationId);
                                statement.setLong(3, clubId);

                                int updated = statement.executeUpdate();

                                result.setStatus(updated == 1 ? 200 : 404);
                                result.getWriter()
                                        .write(
                                                "{\"fixture\":\"semo-disposable-h2\",\"updated\":"
                                                        + updated
                                                        + "}");
                            }
                        } catch (SQLException failure) {
                            throw new ServletException(
                                    "Disposable lockers phase fixture failed", failure);
                        }
                    };
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();

            registration.setFilter(fixture);
            registration.addUrlPatterns("/api/semo/v1/__journey-fixture/lockers/*");

            return registration;
        }

        @Bean
        FilterRegistrationBean<Filter> qualificationsPhaseFixture(
                @Qualifier("pubMasterDatasource") DataSource dataSource) {
            Filter fixture =
                    (request, response, chain) -> {
                        var http = (HttpServletRequest) request;
                        var result = (HttpServletResponse) response;

                        result.setContentType("application/json");

                        var path =
                                Pattern.compile(
                                                "/api/semo/v1/__journey-fixture/qualifications/([1-9][0-9]*)/phase")
                                        .matcher(http.getRequestURI());

                        if (!"POST".equals(http.getMethod())
                                || !"semo-disposable-h2".equals(http.getHeader("X-Journey-Fixture"))
                                || !Set.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1")
                                        .contains(http.getRemoteAddr())
                                || !path.matches()) {
                            result.setStatus(404);
                            result.getWriter().write("{\"fixture\":\"unavailable\"}");

                            return;
                        }

                        String phase = http.getParameter("phase");
                        long clubId;
                        long claimId;

                        try {
                            clubId = Long.parseLong(http.getParameter("clubId"));
                            claimId = Long.parseLong(path.group(1));

                            if (clubId <= 0
                                    || phase == null
                                    || !Set.of("DUE", "TODAY", "EXPIRED", "OUTSIDE", "OVERDUE")
                                            .contains(phase)) {
                                throw new IllegalArgumentException();
                            }
                        } catch (IllegalArgumentException invalid) {
                            result.setStatus(400);
                            result.getWriter().write("{\"fixture\":\"invalid club or phase\"}");

                            return;
                        }

                        try (var connection = dataSource.getConnection()) {
                            if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                                result.setStatus(403);
                                result.getWriter()
                                        .write("{\"fixture\":\"H2 memory database required\"}");

                                return;
                            }

                            var now =
                                    LocalDateTime.now(ZoneId.of("Asia/Seoul"))
                                            .withSecond(0)
                                            .withNano(0);
                            boolean review = "OVERDUE".equals(phase);
                            String sql =
                                    review
                                            ? "UPDATE qualification_claim SET submitted_at = ? WHERE qualification_claim_id = ? AND club_id = ? AND status_code = 'SUBMITTED'"
                                            : "UPDATE qualification_claim SET valid_until = ?, valid_from = LEAST(valid_from, ?) WHERE qualification_claim_id = ? AND club_id = ? AND status_code = 'APPROVED' AND valid_until IS NOT NULL";

                            try (var statement = connection.prepareStatement(sql)) {
                                int parameter = 1;

                                if (review) {
                                    statement.setTimestamp(
                                            parameter++, Timestamp.valueOf(now.minusDays(8)));
                                } else {
                                    long days =
                                            switch (phase) {
                                                case "DUE" -> 30;
                                                case "OUTSIDE" -> 31;
                                                case "EXPIRED" -> -1;
                                                default -> 0;
                                            };
                                    var end =
                                            java.sql.Date.valueOf(now.toLocalDate().plusDays(days));

                                    statement.setDate(parameter++, end);
                                    statement.setDate(parameter++, end);
                                }

                                statement.setLong(parameter++, claimId);
                                statement.setLong(parameter, clubId);

                                int updated = statement.executeUpdate();

                                result.setStatus(updated == 1 ? 200 : 404);
                                result.getWriter()
                                        .write(
                                                "{\"fixture\":\"semo-disposable-h2\",\"updated\":"
                                                        + updated
                                                        + "}");
                            }
                        } catch (SQLException failure) {
                            throw new ServletException(
                                    "Disposable qualifications phase fixture failed", failure);
                        }
                    };
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();

            registration.setFilter(fixture);
            registration.addUrlPatterns("/api/semo/v1/__journey-fixture/qualifications/*");

            return registration;
        }

        @Bean
        FilterRegistrationBean<Filter> journeyFixtureMarker() {
            Filter marker =
                    (request, response, chain) -> {
                        response.setContentType("application/json");
                        response.getWriter().write("{\"fixture\":\"semo-disposable-h2\"}");
                    };
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();

            registration.setFilter(marker);
            registration.addUrlPatterns("/api/semo/v1/__journey-fixture");

            return registration;
        }
    }
}
