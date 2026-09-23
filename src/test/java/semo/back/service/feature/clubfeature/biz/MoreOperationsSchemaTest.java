package semo.back.service.feature.clubfeature.biz;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/** Executes additive migration SQL separately from Hibernate-generated test tables. */
class MoreOperationsSchemaTest {
    private static final List<String> APPLY_FILES =
            List.of(
                    "semo_equipment_reservation_apply.sql",
                    "semo_documents_lostfound_apply.sql",
                    "semo_groupbuy_apply.sql");

    @Test
    void applySql_twice_preservesCatalogAndExistingRows() throws Exception {
        try (Connection connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:more_schema_"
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

                String fullSchema = read("db/ddl/semo_ddl_all.sql");

                for (String table :
                        List.of(
                                "feature_catalog",
                                "feature_permission_catalog",
                                "dashboard_widget_catalog")) {
                    var matcher =
                            Pattern.compile(
                                            "CREATE TABLE IF NOT EXISTS " + table + " \\(.*?;",
                                            Pattern.DOTALL)
                                    .matcher(fullSchema);

                    if (!matcher.find()) {
                        throw new IllegalStateException("Missing catalog DDL: " + table);
                    }

                    statement.execute(matcher.group());
                }
            }

            for (int pass = 0; pass < 2; pass++) {
                for (String file : APPLY_FILES) {
                    ScriptUtils.executeSqlScript(
                            connection, new ClassPathResource("db/ddl/" + file));
                }

                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/seed/semo_more_operations_seed.sql"));
            }

            try (var statement = connection.createStatement();
                    var result =
                            statement.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM feature_catalog), (SELECT COUNT(*) FROM feature_permission_catalog), "
                                            + "(SELECT COUNT(*) FROM dashboard_widget_catalog), (SELECT COUNT(*) FROM club)")) {
                result.next();

                assertThat(
                                List.of(
                                        result.getInt(1),
                                        result.getInt(2),
                                        result.getInt(3),
                                        result.getInt(4)))
                        .containsExactly(5, 10, 4, 1);
            }
        }
    }

    @Test
    void fullSchema_newDomains_containsExactAdditiveMigrationDefinitions() throws Exception {
        String fullSchema = read("db/ddl/semo_ddl_all.sql");

        for (String file : APPLY_FILES) {
            assertThat(fullSchema).contains(read("db/ddl/" + file));
        }
    }

    private static String read(String resource) throws Exception {
        try (var stream = new ClassPathResource(resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
