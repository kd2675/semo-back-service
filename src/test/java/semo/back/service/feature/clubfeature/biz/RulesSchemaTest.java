package semo.back.service.feature.clubfeature.biz;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import static org.assertj.core.api.Assertions.*;

class RulesSchemaTest {
    @Test
    void additiveMigration_repeated_preservesPublishedVersionAndConfirmation() throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:rules_schema_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                        "sa",
                        "")) {
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE club(club_id BIGINT PRIMARY KEY)");
                statement.execute("CREATE TABLE club_profile(club_profile_id BIGINT PRIMARY KEY)");
                statement.execute("INSERT INTO club VALUES(1), (2)");
                statement.execute("INSERT INTO club_profile VALUES(11), (12)");

                for (String table : List.of("feature_catalog", "feature_permission_catalog")) {
                    var match =
                            Pattern.compile(
                                            "CREATE TABLE IF NOT EXISTS " + table + " \\(.*?;",
                                            Pattern.DOTALL)
                                    .matcher(read("db/ddl/semo_ddl_all.sql"));

                    if (!match.find()) {
                        throw new IllegalStateException(table);
                    }

                    statement.execute(match.group());
                }
            }

            ScriptUtils.executeSqlScript(
                    connection, new ClassPathResource("db/ddl/semo_rules_apply.sql"));
            ScriptUtils.executeSqlScript(
                    connection, new ClassPathResource("db/seed/semo_rules_seed.sql"));

            try (var statement = connection.createStatement()) {
                statement.execute(
                        "INSERT INTO club_rule(rule_id,club_id,request_key,draft_title,draft_content,draft_reason,draft_effective_date,draft_acknowledgement_required,draft_pending,last_version,updated_by_club_profile_id) VALUES(1,1,'req-1','draft','draft','reason','2026-09-16',TRUE,FALSE,1,11)");
                statement.execute(
                        "INSERT INTO club_rule_version(rule_version_id,rule_id,club_id,version_number,title,content,change_reason,effective_date,acknowledgement_required,published_by_club_profile_id,publisher_name) VALUES(1,1,1,1,'published','original text','reason','2026-09-16',TRUE,11,'owner')");
                statement.execute(
                        "INSERT INTO club_rule_acknowledgement(club_id,rule_version_id,club_profile_id,member_name,acknowledged_at) VALUES(1,1,12,'member','2026-09-16 10:00:00')");

                assertThatThrownBy(
                                () ->
                                        statement.execute(
                                                "INSERT INTO club_rule_acknowledgement(club_id,rule_version_id,club_profile_id,member_name,acknowledged_at) VALUES(1,1,12,'duplicate','2026-09-16 11:00:00')"))
                        .isInstanceOf(java.sql.SQLException.class);
                assertThatThrownBy(
                                () ->
                                        statement.execute(
                                                "INSERT INTO club_rule_acknowledgement(club_id,rule_version_id,club_profile_id,member_name,acknowledged_at) VALUES(2,1,11,'wrong club','2026-09-16 11:00:00')"))
                        .isInstanceOf(java.sql.SQLException.class);
            }

            ScriptUtils.executeSqlScript(
                    connection, new ClassPathResource("db/ddl/semo_rules_apply.sql"));
            ScriptUtils.executeSqlScript(
                    connection, new ClassPathResource("db/seed/semo_rules_seed.sql"));

            try (var statement = connection.createStatement();
                    var row =
                            statement.executeQuery(
                                    "SELECT v.content, a.member_name FROM club_rule_version v JOIN club_rule_acknowledgement a ON v.rule_version_id = a.rule_version_id")) {
                assertThat(row.next()).isTrue();
                assertThat(row.getString(1)).isEqualTo("original text");
                assertThat(row.getString(2)).isEqualTo("member");
                assertThat(row.next()).isFalse();
            }
        }
    }

    @Test
    void additiveMigration_matchesCanonicalSchemaAndSeed() throws Exception {
        assertThat(read("db/ddl/semo_ddl_all.sql")).contains(read("db/ddl/semo_rules_apply.sql"));
        assertThat(read("db/seed/semo_seed_all.sql")).contains(read("db/seed/semo_rules_seed.sql"));
    }

    private String read(String path) throws Exception {
        try (var stream = new ClassPathResource(path).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
