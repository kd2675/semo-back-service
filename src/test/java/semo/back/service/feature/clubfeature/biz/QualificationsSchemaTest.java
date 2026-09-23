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

class QualificationsSchemaTest {
    @Test
    void qualificationsMigration_runTwice_preservesCriteriaAndSupersededRevokedChain()
            throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:qualifications_schema_"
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

            apply(connection);

            try (var statement = connection.createStatement()) {
                statement.execute(
                        "INSERT INTO qualification_type (qualification_type_id, club_id, title, description, accepting_applications, row_version, current_revision_number) VALUES (1, 1, '수료 개정본', '설명', TRUE, 1, 2)");
                statement.execute(
                        "INSERT INTO qualification_criterion (qualification_criterion_id, club_id, qualification_type_id, revision_number, title, description, criteria_text, validity_days, actor_club_profile_id, actor_name) VALUES (1, 1, 1, 1, '수료 원본', '설명', '기존 이수 기준', 30, 11, '운영자'), (2, 1, 1, 2, '수료 개정본', '설명', '갱신 이수 기준', 365, 11, '운영자')");

                String claimColumns =
                        " (qualification_claim_id, club_id, qualification_type_id, qualification_criterion_id, claimant_club_profile_id, member_name, previous_claim_id, application_kind, completed_on, evidence_text, status_code, row_version, submitted_at, recognized_at, valid_from, valid_until) ";

                statement.execute(
                        "INSERT INTO qualification_claim"
                                + claimColumns
                                + "VALUES (1, 1, 1, 1, 12, '회원', NULL, 'NEW', '2026-09-01', '기존 증빙', 'SUPERSEDED', 3, '2026-09-01 09:00:00', '2026-09-01 10:00:00', '2026-09-01', '2026-09-30')");
                statement.execute(
                        "INSERT INTO qualification_claim"
                                + claimColumns
                                + "VALUES (2, 1, 1, 2, 12, '회원', 1, 'RENEWAL', '2026-09-09', '갱신 증빙', 'REVOKED', 3, '2026-09-09 09:00:00', '2026-09-09 10:00:00', '2026-09-09', '2027-09-08')");

                String eventColumns =
                        " (qualification_event_id, club_id, qualification_type_id, qualification_claim_id, qualification_criterion_id, criterion_revision_number, source_event_id, actor_club_profile_id, claimant_club_profile_id, action_code, from_status_code, to_status_code, note, actor_name, member_name, title, description, criteria_text, validity_days, previous_claim_id, application_kind, completed_on, evidence_text, recognized_at, valid_from, valid_until, row_version) ";

                statement.execute(
                        "INSERT INTO qualification_event"
                                + eventColumns
                                + "VALUES (1, 1, 1, NULL, 1, 1, NULL, 11, NULL, 'CREATE_TYPE', '', '', '유형 등록', '운영자', '', '수료 원본', '설명', '기존 이수 기준', 30, NULL, NULL, NULL, '', NULL, NULL, NULL, 0)");
                statement.execute(
                        "INSERT INTO qualification_event"
                                + eventColumns
                                + "VALUES (2, 1, 1, 1, 1, 1, NULL, 12, 12, 'SUBMIT', 'DRAFT', 'SUBMITTED', '최초 제출', '회원', '회원', '수료 원본', '설명', '기존 이수 기준', 30, NULL, 'NEW', '2026-09-01', '기존 증빙', NULL, NULL, NULL, 1)");
                statement.execute(
                        "INSERT INTO qualification_event"
                                + eventColumns
                                + "VALUES (3, 1, 1, 1, 1, 1, 2, 11, 12, 'APPROVE', 'SUBMITTED', 'APPROVED', '최초 인정', '운영자', '회원', '수료 원본', '설명', '기존 이수 기준', 30, NULL, 'NEW', '2026-09-01', '기존 증빙', '2026-09-01 10:00:00', '2026-09-01', '2026-09-30', 2)");
                statement.execute(
                        "INSERT INTO qualification_event"
                                + eventColumns
                                + "VALUES (4, 1, 1, 2, 2, 2, NULL, 12, 12, 'SUBMIT', 'DRAFT', 'SUBMITTED', '갱신 제출', '회원', '회원', '수료 개정본', '설명', '갱신 이수 기준', 365, 1, 'RENEWAL', '2026-09-09', '갱신 증빙', NULL, NULL, NULL, 1)");
                statement.execute(
                        "INSERT INTO qualification_event"
                                + eventColumns
                                + "VALUES (5, 1, 1, 1, 1, 1, 3, 11, 12, 'SUPERSEDE', 'APPROVED', 'SUPERSEDED', '새 인정으로 대체', '운영자', '회원', '수료 원본', '설명', '기존 이수 기준', 30, NULL, 'NEW', '2026-09-01', '기존 증빙', '2026-09-01 10:00:00', '2026-09-01', '2026-09-30', 3)");
                statement.execute(
                        "INSERT INTO qualification_event"
                                + eventColumns
                                + "VALUES (6, 1, 1, 2, 2, 2, 4, 11, 12, 'APPROVE', 'SUBMITTED', 'APPROVED', '갱신 인정', '운영자', '회원', '수료 개정본', '설명', '갱신 이수 기준', 365, 1, 'RENEWAL', '2026-09-09', '갱신 증빙', '2026-09-09 10:00:00', '2026-09-09', '2027-09-08', 2)");
                statement.execute(
                        "INSERT INTO qualification_event"
                                + eventColumns
                                + "VALUES (7, 1, 1, 2, 2, 2, 6, 12, 12, 'REVOKE', 'APPROVED', 'REVOKED', '인정 포기', '회원', '회원', '수료 개정본', '설명', '갱신 이수 기준', 365, 1, 'RENEWAL', '2026-09-09', '갱신 증빙', '2026-09-09 10:00:00', '2026-09-09', '2027-09-08', 3)");
                statement.execute(
                        "INSERT INTO qualification_operation (club_id, operation_key, payload_hash, actor_club_profile_id, qualification_event_id) VALUES (1, '03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6', 'hash-preserved', 11, 6)");
            }

            apply(connection);
            apply(connection);

            try (var statement = connection.createStatement();
                    var result =
                            statement.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM feature_catalog), (SELECT COUNT(*) FROM feature_permission_catalog), "
                                            + "(SELECT current_revision_number FROM qualification_type WHERE qualification_type_id = 1 AND row_version = 1), "
                                            + "(SELECT COUNT(*) FROM qualification_criterion), "
                                            + "(SELECT row_version FROM qualification_claim WHERE qualification_claim_id = 1 AND status_code = 'SUPERSEDED'), "
                                            + "(SELECT row_version FROM qualification_claim WHERE qualification_claim_id = 2 AND status_code = 'REVOKED' AND previous_claim_id = 1), "
                                            + "(SELECT COUNT(*) FROM qualification_event), "
                                            + "(SELECT COUNT(*) FROM qualification_event oldApproval JOIN qualification_event replacement ON replacement.source_event_id = oldApproval.qualification_event_id WHERE oldApproval.qualification_event_id = 3 AND oldApproval.criteria_text = '기존 이수 기준' AND oldApproval.validity_days = 30 AND replacement.action_code = 'SUPERSEDE'), "
                                            + "(SELECT COUNT(*) FROM qualification_operation op JOIN qualification_event outcome ON outcome.qualification_event_id = op.qualification_event_id WHERE op.payload_hash = 'hash-preserved' AND outcome.action_code = 'APPROVE' AND outcome.previous_claim_id = 1), "
                                            + "(SELECT COUNT(*) FROM qualification_claim head JOIN qualification_event approval ON approval.qualification_claim_id = head.qualification_claim_id WHERE approval.qualification_event_id = (SELECT MAX(qualification_event_id) FROM qualification_event WHERE action_code = 'APPROVE') AND head.status_code = 'APPROVED')")) {
                result.next();

                assertThat(
                                List.of(
                                        result.getInt(1),
                                        result.getInt(2),
                                        result.getInt(3),
                                        result.getInt(4),
                                        result.getInt(5),
                                        result.getInt(6),
                                        result.getInt(7),
                                        result.getInt(8),
                                        result.getInt(9),
                                        result.getInt(10)))
                        .containsExactly(1, 2, 2, 2, 3, 3, 7, 1, 1, 0);
            }
        }
    }

    @Test
    void qualificationsMigration_fullSchema_containsSameDefinitions() throws Exception {
        assertThat(read("db/ddl/semo_ddl_all.sql"))
                .contains(read("db/ddl/semo_qualifications_apply.sql"));
    }

    private void apply(Connection connection) {
        ScriptUtils.executeSqlScript(
                connection, new ClassPathResource("db/ddl/semo_qualifications_apply.sql"));
        ScriptUtils.executeSqlScript(
                connection, new ClassPathResource("db/seed/semo_qualifications_seed.sql"));
    }

    private String read(String resource) throws Exception {
        try (var stream = new ClassPathResource(resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
