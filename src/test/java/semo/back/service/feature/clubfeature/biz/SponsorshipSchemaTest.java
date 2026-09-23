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

class SponsorshipSchemaTest {
    @Test
    void sponsorshipMigration_runTwice_preservesProofReviewAndRenewal() throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:sponsorship_schema_"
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
                    connection, new ClassPathResource("db/ddl/semo_sponsorships_apply.sql"));
            ScriptUtils.executeSqlScript(
                    connection, new ClassPathResource("db/seed/semo_sponsorships_seed.sql"));

            try (var statement = connection.createStatement()) {
                statement.execute(
                        "INSERT INTO sponsorship_agreement (sponsorship_agreement_id, club_id, partner_name, title, public_summary, terms, starts_on, ends_on, scope_code, exclusive_flag, status_code, previous_agreement_id, row_version) VALUES (1, 1, '지역 파트너', '기존 협력', '공개 안내', '비공개 협력 조건', '2026-09-01', '2026-09-30', 'EQUIPMENT', TRUE, 'ACTIVE', NULL, 7), (2, 1, '지역 파트너', '갱신 초안', '새 안내', '새 조건', '2026-10-01', '2026-10-31', 'EQUIPMENT', TRUE, 'DRAFT', 1, 0)");
                statement.execute(
                        "INSERT INTO sponsorship_obligation (sponsorship_obligation_id, club_id, sponsorship_agreement_id, party_code, title, description, due_on, assignee_profile_id, assignee_name, status_code) VALUES (1, 1, 1, 'PARTNER', '장비 제공', '담당자 전용 내용', '2026-09-20', 12, '담당자', 'VERIFIED')");
                statement.execute(
                        "INSERT INTO sponsorship_event (sponsorship_event_id, club_id, sponsorship_agreement_id, sponsorship_obligation_id, source_event_id, action_code, from_status_code, to_status_code, note, evidence_text, evidence_url, actor_club_profile_id, assignee_profile_id, actor_name, assignee_name, row_version) VALUES (1, 1, 1, 1, NULL, 'SUBMIT_PROOF', 'OPEN', 'SUBMITTED', '제출 메모', '최초 이행 증빙', 'https://example.com/proof', 12, 12, '담당자', '담당자', 6), (2, 1, 1, 1, 1, 'VERIFY_PROOF', 'SUBMITTED', 'VERIFIED', '증빙 확인', NULL, NULL, 11, 12, '운영자', '담당자', 7)");
                statement.execute(
                        "INSERT INTO sponsorship_operation (club_id, operation_key, payload_hash, actor_club_profile_id, sponsorship_event_id) VALUES (1, '03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6', 'hash-preserved', 11, 2)");
            }

            for (int pass = 0; pass < 2; pass++) {
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/ddl/semo_sponsorships_apply.sql"));
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/seed/semo_sponsorships_seed.sql"));
            }

            try (var statement = connection.createStatement();
                    var result =
                            statement.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM feature_catalog), (SELECT COUNT(*) FROM feature_permission_catalog), "
                                            + "(SELECT row_version FROM sponsorship_agreement WHERE title = '기존 협력' AND terms = '비공개 협력 조건'), "
                                            + "(SELECT COUNT(*) FROM sponsorship_event review JOIN sponsorship_event proof ON proof.sponsorship_event_id = review.source_event_id WHERE review.action_code = 'VERIFY_PROOF' AND proof.action_code = 'SUBMIT_PROOF' AND proof.evidence_text = '최초 이행 증빙'), "
                                            + "(SELECT COUNT(*) FROM sponsorship_agreement WHERE previous_agreement_id = 1 AND status_code = 'DRAFT'), "
                                            + "(SELECT COUNT(*) FROM sponsorship_obligation WHERE sponsorship_agreement_id = 2), "
                                            + "(SELECT COUNT(*) FROM sponsorship_operation WHERE sponsorship_event_id = 2 AND payload_hash = 'hash-preserved')")) {
                result.next();

                assertThat(
                                List.of(
                                        result.getInt(1),
                                        result.getInt(2),
                                        result.getInt(3),
                                        result.getInt(4),
                                        result.getInt(5),
                                        result.getInt(6),
                                        result.getInt(7)))
                        .containsExactly(1, 2, 7, 1, 1, 0, 1);
            }
        }
    }

    @Test
    void sponsorshipMigration_fullSchema_containsSameDefinitions() throws Exception {
        assertThat(read("db/ddl/semo_ddl_all.sql"))
                .contains(read("db/ddl/semo_sponsorships_apply.sql"));
    }

    private String read(String resource) throws Exception {
        try (var stream = new ClassPathResource(resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
