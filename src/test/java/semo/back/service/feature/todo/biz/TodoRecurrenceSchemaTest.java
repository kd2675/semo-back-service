package semo.back.service.feature.todo.biz;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TodoRecurrenceSchemaTest {
    @Test
    void incrementalMigration_existingTodo_keepsLegacyModeWithoutScheduling() throws Exception {
        try (var connection =
                        DriverManager.getConnection(
                                "jdbc:h2:mem:todo_recurrence_ddl;MODE=MySQL", "sa", "");
                var statement = connection.createStatement()) {
            statement.execute(
                    "CREATE TABLE todo_item(todo_item_id BIGINT PRIMARY KEY, title VARCHAR(150))");
            statement.execute("INSERT INTO todo_item VALUES(1, 'existing')");

            var sql =
                    Files.readString(
                                    Path.of(
                                            "src/main/resources/db/ddl/semo_todo_recurrence_mode_apply.sql"))
                            .replaceAll("(?m)^--.*$", "");

            for (String command : sql.split(";")) {
                if (!command.isBlank()) {
                    statement.execute(command);
                }
            }

            try (var rows =
                    statement.executeQuery(
                            "SELECT title, recurrence_mode, next_occurrence_at FROM todo_item WHERE todo_item_id=1")) {
                rows.next();

                assertThat(
                                java.util.Arrays.asList(
                                        rows.getString(1), rows.getString(2), rows.getTimestamp(3)))
                        .containsExactly("existing", "AFTER_COMPLETION", null);
            }
        }
    }
}
