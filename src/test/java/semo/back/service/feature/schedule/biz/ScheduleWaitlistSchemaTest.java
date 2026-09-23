package semo.back.service.feature.schedule.biz;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScheduleWaitlistSchemaTest {
    @Test
    void incrementalMigration_existingParticipant_preservesResponse() throws Exception {
        try (var connection =
                        DriverManager.getConnection(
                                "jdbc:h2:mem:schedule_waitlist_ddl;MODE=MySQL", "sa", "");
                var statement = connection.createStatement()) {
            statement.execute(
                    "CREATE TABLE club_event_participant(club_event_participant_id BIGINT PRIMARY KEY, event_id BIGINT, participation_status VARCHAR(20))");
            statement.execute("INSERT INTO club_event_participant VALUES(1, 1, 'GOING')");

            var sql =
                    Files.readString(
                                    Path.of(
                                            "src/main/resources/db/ddl/semo_schedule_waitlist_apply.sql"))
                            .replaceAll("(?m)^--.*$", "");

            for (String command : sql.split(";")) {
                if (!command.isBlank()) {
                    statement.execute(command);
                }
            }

            try (var rows =
                    statement.executeQuery(
                            "SELECT participation_status, waitlist_order, waitlisted_at FROM club_event_participant WHERE club_event_participant_id=1")) {
                rows.next();

                assertThat(
                                Arrays.asList(
                                        rows.getString(1), rows.getObject(2), rows.getTimestamp(3)))
                        .containsExactly("GOING", null, null);
            }
        }
    }
}
