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

class DutySchemaTest {
    @Test
    void dutyMigration_runTwice_preservesExistingAssignmentsAndCatalogRows() throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:duty_schema_"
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
                statement.execute("INSERT INTO club_profile VALUES (11)");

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
                    connection, new ClassPathResource("db/ddl/semo_duties_apply.sql"));

            try (var statement = connection.createStatement()) {
                statement.execute(
                        "INSERT INTO duty_shift (duty_shift_id, club_id, title, location, instructions, starts_at, ends_at, capacity, status_code, row_version, create_date, update_date) VALUES (1, 1, '기존 당번', '운영실', '문을 열고 인계 사항 확인', '2026-09-09 09:00:00', '2026-09-09 10:00:00', 2, 'OPEN', 7, NOW(), NOW())");
                statement.execute(
                        "INSERT INTO duty_assignment (club_id, duty_shift_id, club_profile_id, display_name, status_code, create_date, update_date) VALUES (1, 1, 11, '기존 담당자', 'ACTIVE', NOW(), NOW())");
            }

            for (int pass = 0; pass < 2; pass++) {
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/ddl/semo_duties_apply.sql"));
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/seed/semo_duties_seed.sql"));
            }

            try (var statement = connection.createStatement();
                    var result =
                            statement.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM feature_catalog), (SELECT COUNT(*) FROM feature_permission_catalog), "
                                            + "(SELECT row_version FROM duty_shift WHERE title = '기존 당번'), (SELECT COUNT(*) FROM duty_assignment WHERE display_name = '기존 담당자' AND status_code = 'ACTIVE')")) {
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
    void dutyMigration_fullSchema_containsSameDefinitions() throws Exception {
        assertThat(read("db/ddl/semo_ddl_all.sql")).contains(read("db/ddl/semo_duties_apply.sql"));
    }

    private String read(String resource) throws Exception {
        try (var stream = new ClassPathResource(resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
