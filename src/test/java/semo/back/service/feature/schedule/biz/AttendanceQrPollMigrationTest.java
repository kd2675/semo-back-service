package semo.back.service.feature.schedule.biz;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import static org.assertj.core.api.Assertions.*;

class AttendanceQrPollMigrationTest {
    private ByteArrayResource sql(String value) {
        return new ByteArrayResource(value.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void additiveMigration_repeatPreservesDataAndParentDeleteCascades() throws Exception {
        try (var c =
                        DriverManager.getConnection(
                                "jdbc:h2:mem:qr_poll_"
                                        + UUID.randomUUID()
                                        + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                                "sa",
                                "");
                var ddl =
                        getClass()
                                .getResourceAsStream(
                                        "/db/ddl/semo_attendance_qr_poll_reminder_apply.sql")) {
            ScriptUtils.executeSqlScript(
                    c,
                    sql(
                            "CREATE TABLE club_schedule_event(event_id BIGINT PRIMARY KEY);CREATE"
                                    + " TABLE club_profile(club_profile_id BIGINT PRIMARY KEY);CREATE"
                                    + " TABLE club_schedule_vote(vote_id BIGINT PRIMARY KEY);INSERT"
                                    + " INTO club_schedule_event VALUES(1);INSERT INTO club_profile"
                                    + " VALUES(2);INSERT INTO club_schedule_vote VALUES(3);"));

            String migration = new String(ddl.readAllBytes(), StandardCharsets.UTF_8);

            ScriptUtils.executeSqlScript(c, sql(migration));
            ScriptUtils.executeSqlScript(
                    c,
                    sql(
                            "INSERT INTO schedule_attendance_qr"
                                    + " VALUES(1,'hash',2,current_timestamp,current_timestamp,current_timestamp);INSERT"
                                    + " INTO schedule_vote_reminder"
                                    + " VALUES(3,true,10,1,null,0,null,current_timestamp,current_timestamp);"));
            ScriptUtils.executeSqlScript(c, sql(migration));

            try (var st = c.createStatement();
                    var rows =
                            st.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM schedule_attendance_qr)+(SELECT"
                                            + " COUNT(*) FROM schedule_vote_reminder)")) {
                rows.next();

                assertThat(rows.getInt(1)).isEqualTo(2);
            }

            ScriptUtils.executeSqlScript(
                    c, sql("DELETE FROM club_schedule_event;DELETE FROM club_schedule_vote;"));

            try (var st = c.createStatement();
                    var rows =
                            st.executeQuery(
                                    "SELECT (SELECT COUNT(*) FROM schedule_attendance_qr)+(SELECT"
                                            + " COUNT(*) FROM schedule_vote_reminder)")) {
                rows.next();

                assertThat(rows.getInt(1)).isZero();
            }
        }
    }

    @Test
    void canonicalSchema_containsExactIncrementalTables() throws Exception {
        try (var ddl =
                        getClass()
                                .getResourceAsStream(
                                        "/db/ddl/semo_attendance_qr_poll_reminder_apply.sql");
                var all = getClass().getResourceAsStream("/db/ddl/semo_ddl_all.sql")) {
            String expected =
                    new String(ddl.readAllBytes(), StandardCharsets.UTF_8)
                            .replaceAll("(?m)^--.*$", "")
                            .strip();

            assertThat(new String(all.readAllBytes(), StandardCharsets.UTF_8)).contains(expected);
        }
    }
}
