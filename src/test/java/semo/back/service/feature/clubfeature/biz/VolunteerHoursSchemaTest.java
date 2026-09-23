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

class VolunteerHoursSchemaTest {
    @Test
    void volunteerHoursMigration_runTwice_preservesOriginalCreditAndRevocation() throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:volunteer_hours_schema_"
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
                    connection, new ClassPathResource("db/ddl/semo_volunteer_hours_apply.sql"));
            ScriptUtils.executeSqlScript(
                    connection, new ClassPathResource("db/seed/semo_volunteer_hours_seed.sql"));

            try (var statement = connection.createStatement()) {
                statement.execute(
                        "INSERT INTO volunteer_time_claim (volunteer_time_claim_id, club_id, club_profile_id, member_name, activity_title, description, starts_at, ends_at, break_minutes, recorded_minutes, evidence_text, evidence_url, status_code, row_version, previous_claim_id, submitted_at) VALUES (1, 1, 12, '회원', '기존 봉사 활동', '활동 내용', '2026-09-01 09:00:00', '2026-09-01 11:00:00', 30, 90, '최초 활동 증빙', 'https://example.com/proof', 'REVOKED', 3, NULL, '2026-09-02 09:00:00'), (2, 1, 12, '회원', '정정 초안', '정정 활동 내용', '2026-09-01 09:00:00', '2026-09-01 11:00:00', 20, 100, '정정 증빙', NULL, 'DRAFT', 0, 1, NULL)");

                String columns =
                        " (volunteer_time_event_id, club_id, volunteer_time_claim_id, source_event_id, actor_club_profile_id, club_profile_id, actor_name, member_name, activity_title, description, starts_at, ends_at, break_minutes, recorded_minutes, evidence_text, evidence_url, action_code, from_status_code, to_status_code, note, credit_delta_minutes, credited_minutes_after, row_version) ";
                String snapshot =
                        "12, '처리자', '회원', '기존 봉사 활동', '활동 내용', '2026-09-01 09:00:00', '2026-09-01 11:00:00', 30, 90, '최초 활동 증빙', 'https://example.com/proof', ";

                statement.execute(
                        "INSERT INTO volunteer_time_event"
                                + columns
                                + "VALUES (1, 1, 1, NULL, 12, "
                                + snapshot
                                + "'SUBMIT', 'DRAFT', 'SUBMITTED', '최초 제출', 0, 0, 1), (2, 1, 1, 1, 11, "
                                + snapshot
                                + "'APPROVE', 'SUBMITTED', 'APPROVED', '활동 확인', 90, 90, 2), (3, 1, 1, 2, 12, "
                                + snapshot
                                + "'REVOKE', 'APPROVED', 'REVOKED', '휴게 시간 정정', -90, 0, 3)");
                statement.execute(
                        "INSERT INTO volunteer_time_operation (club_id, operation_key, payload_hash, actor_club_profile_id, volunteer_time_event_id) VALUES (1, '03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6', 'hash-preserved', 12, 3)");
            }

            for (int pass = 0; pass < 2; pass++) {
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/ddl/semo_volunteer_hours_apply.sql"));
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/seed/semo_volunteer_hours_seed.sql"));
            }

            try (var statement = connection.createStatement();
                    var result =
                            statement.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM feature_catalog), (SELECT COUNT(*) FROM feature_permission_catalog), "
                                            + "(SELECT row_version FROM volunteer_time_claim WHERE activity_title = '기존 봉사 활동' AND status_code = 'REVOKED'), "
                                            + "(SELECT COUNT(*) FROM volunteer_time_event reversal JOIN volunteer_time_event approval ON approval.volunteer_time_event_id = reversal.source_event_id JOIN volunteer_time_event submission ON submission.volunteer_time_event_id = approval.source_event_id WHERE reversal.action_code = 'REVOKE' AND approval.action_code = 'APPROVE' AND submission.action_code = 'SUBMIT' AND submission.evidence_text = '최초 활동 증빙' AND submission.break_minutes = 30), "
                                            + "(SELECT SUM(credit_delta_minutes) FROM volunteer_time_event), "
                                            + "(SELECT COUNT(*) FROM volunteer_time_claim WHERE previous_claim_id = 1 AND status_code = 'DRAFT' AND recorded_minutes = 100), "
                                            + "(SELECT COUNT(*) FROM volunteer_time_operation WHERE volunteer_time_event_id = 3 AND payload_hash = 'hash-preserved')")) {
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
                        .containsExactly(1, 2, 3, 1, 0, 1, 1);
            }
        }
    }

    @Test
    void volunteerHoursMigration_fullSchema_containsSameDefinitions() throws Exception {
        assertThat(read("db/ddl/semo_ddl_all.sql"))
                .contains(read("db/ddl/semo_volunteer_hours_apply.sql"));
    }

    private String read(String resource) throws Exception {
        try (var stream = new ClassPathResource(resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
