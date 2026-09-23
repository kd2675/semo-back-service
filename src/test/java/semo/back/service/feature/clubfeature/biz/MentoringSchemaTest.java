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

class MentoringSchemaTest {
    @Test
    void mentoringMigration_runTwice_preservesConsentAndPrivateEnrollment() throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:mentoring_schema_"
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
                    connection, new ClassPathResource("db/ddl/semo_mentoring_apply.sql"));
            ScriptUtils.executeSqlScript(
                    connection, new ClassPathResource("db/seed/semo_mentoring_seed.sql"));

            try (var statement = connection.createStatement()) {
                statement.execute(
                        "INSERT INTO mentoring_program (mentoring_program_id, club_id, title, description, pair_capacity, mentor_capacity, status_code, row_version, create_date, update_date) VALUES (1, 1, '기존 멘토링', '함께 배우기', 2, 1, 'OPEN', 7, NOW(), NOW())");
                statement.execute(
                        "INSERT INTO mentoring_enrollment (mentoring_enrollment_id, club_id, mentoring_program_id, club_profile_id, member_name, role_code, note, status_code, create_date, update_date) VALUES (1, 1, 1, 11, '멘토', 'MENTOR', '비공개 경험', 'ENROLLED', NOW(), NOW()), (2, 1, 1, 12, '멘티', 'MENTEE', '비공개 학습 목표', 'ENROLLED', NOW(), NOW())");
                statement.execute(
                        "INSERT INTO mentoring_match (club_id, mentoring_program_id, mentor_enrollment_id, mentee_enrollment_id, mentor_club_profile_id, mentee_club_profile_id, mentor_name, mentee_name, note, status_code, mentor_accepted, mentee_accepted, response_due_date, create_date, update_date) VALUES (1, 1, 1, 2, 11, 12, '멘토', '멘티', '함께 볼 목표', 'ACTIVE', 1, 1, '2026-09-15', NOW(), NOW())");
            }

            for (int pass = 0; pass < 2; pass++) {
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/ddl/semo_mentoring_apply.sql"));
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/seed/semo_mentoring_seed.sql"));
            }

            try (var statement = connection.createStatement();
                    var result =
                            statement.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM feature_catalog), (SELECT COUNT(*) FROM feature_permission_catalog), "
                                            + "(SELECT row_version FROM mentoring_program WHERE title = '기존 멘토링'), "
                                            + "(SELECT COUNT(*) FROM mentoring_match WHERE status_code = 'ACTIVE' AND mentor_accepted = 1 AND mentee_accepted = 1), "
                                            + "(SELECT COUNT(*) FROM mentoring_enrollment WHERE club_profile_id = 12 AND note = '비공개 학습 목표')")) {
                result.next();

                assertThat(
                                List.of(
                                        result.getInt(1),
                                        result.getInt(2),
                                        result.getInt(3),
                                        result.getInt(4),
                                        result.getInt(5)))
                        .containsExactly(1, 2, 7, 1, 1);
            }
        }
    }

    @Test
    void mentoringMigration_fullSchema_containsSameDefinitions() throws Exception {
        assertThat(read("db/ddl/semo_ddl_all.sql"))
                .contains(read("db/ddl/semo_mentoring_apply.sql"));
    }

    private String read(String resource) throws Exception {
        try (var stream = new ClassPathResource(resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
