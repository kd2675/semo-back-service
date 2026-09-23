package semo.back.service.feature.clubfeature.biz;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class CarpoolSchemaTest {
    @Test
    void carpoolMigration_runTwice_preservesApprovedSeatAndPrivateDetails() throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:carpool_schema_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                        "sa",
                        "")) {
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE SCHEMA SEMO");
                statement.execute("SET SCHEMA SEMO");
                statement.execute("CREATE TABLE club (club_id BIGINT PRIMARY KEY)");
                statement.execute("CREATE TABLE club_profile (club_profile_id BIGINT PRIMARY KEY)");
                statement.execute("INSERT INTO club VALUES (1)");
                statement.execute("INSERT INTO club_profile VALUES (11), (12)");

                String full = read("db/ddl/semo_ddl_all.sql");

                for (String table : List.of("feature_catalog", "feature_permission_catalog")) {
                    var matcher =
                            Pattern.compile(
                                            "CREATE TABLE IF NOT EXISTS " + table + " \\(.*?;",
                                            Pattern.DOTALL)
                                    .matcher(full);

                    if (!matcher.find()) {
                        throw new IllegalStateException("Missing table " + table);
                    }

                    statement.execute(matcher.group());
                }
            }

            ScriptUtils.executeSqlScript(
                    connection, new ClassPathResource("db/ddl/semo_carpool_apply.sql"));

            try (var statement = connection.createStatement()) {
                statement.execute(
                        "INSERT INTO carpool_ride (carpool_ride_id, club_id, driver_club_profile_id, driver_name, title, origin_area, destination_area, instructions, meeting_details, departs_at, arrives_at, passenger_seats, status_code, row_version, create_date, update_date) VALUES (1, 1, 11, '기존 운전자', '기존 이동', '출발 지역', '도착 지역', '공개 안내', '승인자 전용 기존 집결 안내', '2026-09-09 09:00:00', '2026-09-09 10:00:00', 2, 'OPEN', 7, NOW(), NOW())");
                statement.execute(
                        "INSERT INTO carpool_request (club_id, carpool_ride_id, rider_club_profile_id, rider_name, note, status_code, create_date, update_date) VALUES (1, 1, 12, '기존 승객', '승차 신청', 'APPROVED', NOW(), NOW())");
            }

            for (int pass = 0; pass < 2; pass++) {
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/ddl/semo_carpool_apply.sql"));
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/seed/semo_carpool_seed.sql"));
            }

            try (var statement = connection.createStatement();
                    var result =
                            statement.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM feature_catalog), (SELECT COUNT(*) FROM feature_permission_catalog), "
                                            + "(SELECT row_version FROM carpool_ride WHERE title = '기존 이동' AND meeting_details = '승인자 전용 기존 집결 안내'), (SELECT COUNT(*) FROM carpool_request WHERE rider_name = '기존 승객' AND status_code = 'APPROVED')")) {
                result.next();

                assertThat(
                                List.of(
                                        result.getInt(1),
                                        result.getInt(2),
                                        result.getInt(3),
                                        result.getInt(4)))
                        .containsExactly(1, 2, 7, 1);
            }
        }
    }

    @Test
    void carpoolMigration_fullSchema_containsSameDefinitions() throws Exception {
        assertThat(read("db/ddl/semo_ddl_all.sql")).contains(read("db/ddl/semo_carpool_apply.sql"));
    }

    private String read(String resource) throws Exception {
        try (var stream = new ClassPathResource(resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
