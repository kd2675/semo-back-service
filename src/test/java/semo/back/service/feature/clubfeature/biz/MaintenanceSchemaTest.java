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

class MaintenanceSchemaTest {
    @Test
    void maintenanceMigration_runTwice_preservesExistingInspectionsAndCatalogRows()
            throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:maintenance_schema_"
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
                    connection, new ClassPathResource("db/ddl/semo_maintenance_apply.sql"));

            try (var statement = connection.createStatement()) {
                statement.execute(
                        "INSERT INTO maintenance_facility (maintenance_facility_id, club_id, name, location, checklist, inspection_interval_days, next_inspection_due_date, active, row_version, create_date, update_date) VALUES (1, 1, '기존 시설', '운영실', '창문·출입구 확인', 30, '2026-09-08', true, 7, NOW(), NOW())");
                statement.execute(
                        "INSERT INTO maintenance_inspection (club_id, maintenance_facility_id, facility_name, checklist, result_code, note, actor_club_profile_id, actor_name, inspected_at, previous_due_date, next_due_date, create_date, update_date) VALUES (1, 1, '기존 시설', '창문·출입구 확인', 'PASS', '기존 점검 원장', 11, '기존 담당자', NOW(), '2026-08-09', '2026-09-08', NOW(), NOW())");
            }

            for (int pass = 0; pass < 2; pass++) {
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/ddl/semo_maintenance_apply.sql"));
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/seed/semo_maintenance_seed.sql"));
            }

            try (var statement = connection.createStatement();
                    var result =
                            statement.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM feature_catalog), (SELECT COUNT(*) FROM feature_permission_catalog), "
                                            + "(SELECT row_version FROM maintenance_facility WHERE name = '기존 시설'), (SELECT COUNT(*) FROM maintenance_inspection WHERE note = '기존 점검 원장')")) {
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
    void maintenanceMigration_fullSchema_containsSameDefinitions() throws Exception {
        assertThat(read("db/ddl/semo_ddl_all.sql"))
                .contains(read("db/ddl/semo_maintenance_apply.sql"));
    }

    private String read(String resource) throws Exception {
        try (var stream = new ClassPathResource(resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
