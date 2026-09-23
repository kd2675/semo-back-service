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

class BenefitsSchemaTest {
    @Test
    void benefitsMigration_runTwice_preservesOriginalUsageAndCorrection() throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:benefits_schema_"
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
                    connection, new ClassPathResource("db/ddl/semo_benefits_apply.sql"));
            ScriptUtils.executeSqlScript(
                    connection, new ClassPathResource("db/seed/semo_benefits_seed.sql"));

            try (var statement = connection.createStatement()) {
                statement.execute(
                        "INSERT INTO membership_benefit (membership_benefit_id, club_id, title, description, redemption_instructions, starts_on, ends_on, total_quantity, per_member_limit, status_code, row_version, create_date, update_date) VALUES (1, 1, '기존 혜택', '장비 점검', '발급 내역 확인', '2026-09-01', '2026-09-30', 2, 1, 'ACTIVE', 7, NOW(), NOW())");
                statement.execute(
                        "INSERT INTO benefit_issuance (benefit_issuance_id, club_id, membership_benefit_id, club_profile_id, member_name, note, status_code, create_date, update_date) VALUES (1, 1, 1, 12, '회원', '비공개 발급 메모', 'ISSUED', NOW(), NOW())");
                statement.execute(
                        "INSERT INTO benefit_event (benefit_event_id, club_id, membership_benefit_id, benefit_issuance_id, source_event_id, action_code, from_status_code, to_status_code, note, actor_club_profile_id, beneficiary_club_profile_id, actor_name, member_name, row_version, create_date, update_date) VALUES (1, 1, 1, 1, NULL, 'REDEEM', 'ISSUED', 'REDEEMED', '최초 사용 확인', 11, 12, '운영자', '회원', 6, NOW(), NOW()), (2, 1, 1, 1, 1, 'REVERSE_REDEMPTION', 'REDEEMED', 'ISSUED', '대상 착오 정정', 11, 12, '운영자', '회원', 7, NOW(), NOW())");
            }

            for (int pass = 0; pass < 2; pass++) {
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/ddl/semo_benefits_apply.sql"));
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/seed/semo_benefits_seed.sql"));
            }

            try (var statement = connection.createStatement();
                    var result =
                            statement.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM feature_catalog), (SELECT COUNT(*) FROM feature_permission_catalog), "
                                            + "(SELECT row_version FROM membership_benefit WHERE title = '기존 혜택'), "
                                            + "(SELECT COUNT(*) FROM benefit_event correction JOIN benefit_event original ON original.benefit_event_id = correction.source_event_id WHERE correction.action_code = 'REVERSE_REDEMPTION' AND original.action_code = 'REDEEM' AND original.note = '최초 사용 확인'), "
                                            + "(SELECT COUNT(*) FROM benefit_issuance WHERE club_profile_id = 12 AND note = '비공개 발급 메모' AND status_code = 'ISSUED')")) {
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
    void benefitsMigration_fullSchema_containsSameDefinitions() throws Exception {
        assertThat(read("db/ddl/semo_ddl_all.sql"))
                .contains(read("db/ddl/semo_benefits_apply.sql"));
    }

    private String read(String resource) throws Exception {
        try (var stream = new ClassPathResource(resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
