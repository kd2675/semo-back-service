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

class LockersSchemaTest {
    @Test
    void lockersMigration_runTwice_preservesHeldResourceAndOriginalEventChain() throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:lockers_schema_"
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
                    connection, new ClassPathResource("db/ddl/semo_lockers_apply.sql"));
            ScriptUtils.executeSqlScript(
                    connection, new ClassPathResource("db/seed/semo_lockers_seed.sql"));

            try (var statement = connection.createStatement()) {
                statement.execute(
                        "INSERT INTO locker_resource (locker_resource_id, club_id, resource_label, location, description, pickup_instructions, active, row_version) VALUES (1, 1, 'A-01', '모임방', '기존 설명', '열쇠 수령·반환 안내', TRUE, 2)");
                statement.execute(
                        "INSERT INTO locker_allocation (locker_allocation_id, club_id, claimant_club_profile_id, member_name, request_note, queued_at, status_code, row_version, locker_resource_id, resource_label, location, pickup_instructions, offer_due_at, proposed_ends_on, assigned_at, ends_on) VALUES (1, 1, 12, '회원', '장기 사용 신청', '2026-09-01 09:00:00', 'ASSIGNED', 2, 1, 'A-01', '모임방', '열쇠 수령·반환 안내', '2026-09-04 09:00:00', '2026-10-01', '2026-09-02 10:00:00', '2026-10-01')");

                String columns =
                        " (locker_event_id, club_id, locker_allocation_id, locker_resource_id, source_event_id, actor_club_profile_id, claimant_club_profile_id, action_code, from_status_code, to_status_code, note, actor_name, member_name, resource_label, location, description, pickup_instructions, resource_active, resource_version, offer_due_at, proposed_ends_on, assigned_at, after_ends_on, row_version) ";

                statement.execute(
                        "INSERT INTO locker_event"
                                + columns
                                + "VALUES (1, 1, 1, NULL, NULL, 12, 12, 'REQUEST', '', 'WAITING', '장기 사용 신청', '회원', '회원', '', '', '', '', NULL, NULL, NULL, NULL, NULL, NULL, 0)");
                statement.execute(
                        "INSERT INTO locker_event"
                                + columns
                                + "VALUES (2, 1, 1, 1, 1, 11, 12, 'OFFER', 'WAITING', 'OFFERED', '최초 배정 제안', '운영자', '회원', 'A-01', '모임방', '기존 설명', '열쇠 수령·반환 안내', TRUE, 1, '2026-09-04 09:00:00', '2026-10-01', NULL, NULL, 1)");
                statement.execute(
                        "INSERT INTO locker_event"
                                + columns
                                + "VALUES (3, 1, 1, 1, 2, 12, 12, 'ACCEPT', 'OFFERED', 'ASSIGNED', '배정 수락', '회원', '회원', 'A-01', '모임방', '기존 설명', '열쇠 수령·반환 안내', TRUE, 2, '2026-09-04 09:00:00', '2026-10-01', '2026-09-02 10:00:00', '2026-10-01', 2)");
                statement.execute(
                        "INSERT INTO locker_operation (club_id, operation_key, payload_hash, actor_club_profile_id, locker_event_id) VALUES (1, '03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6', 'hash-preserved', 12, 3)");
            }

            for (int pass = 0; pass < 2; pass++) {
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/ddl/semo_lockers_apply.sql"));
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/seed/semo_lockers_seed.sql"));
            }

            try (var statement = connection.createStatement();
                    var result =
                            statement.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM feature_catalog), (SELECT COUNT(*) FROM feature_permission_catalog), "
                                            + "(SELECT row_version FROM locker_resource WHERE resource_label = 'A-01'), "
                                            + "(SELECT row_version FROM locker_allocation WHERE status_code = 'ASSIGNED' AND locker_resource_id = 1 AND ends_on = '2026-10-01'), "
                                            + "(SELECT COUNT(*) FROM locker_event acceptance JOIN locker_event offer ON offer.locker_event_id = acceptance.source_event_id JOIN locker_event original ON original.locker_event_id = offer.source_event_id WHERE acceptance.action_code = 'ACCEPT' AND offer.action_code = 'OFFER' AND original.action_code = 'REQUEST' AND offer.note = '최초 배정 제안' AND offer.resource_version = 1), "
                                            + "(SELECT COUNT(*) FROM locker_event), "
                                            + "(SELECT COUNT(*) FROM locker_operation WHERE locker_event_id = 3 AND payload_hash = 'hash-preserved')")) {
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
                        .containsExactly(1, 2, 2, 2, 1, 3, 1);
            }
        }
    }

    @Test
    void lockersMigration_fullSchema_containsSameDefinitions() throws Exception {
        assertThat(read("db/ddl/semo_ddl_all.sql")).contains(read("db/ddl/semo_lockers_apply.sql"));
    }

    private String read(String resource) throws Exception {
        try (var stream = new ClassPathResource(resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
