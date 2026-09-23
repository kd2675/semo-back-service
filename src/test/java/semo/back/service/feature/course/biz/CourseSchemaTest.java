package semo.back.service.feature.course.biz;

import java.sql.DriverManager;
import java.util.UUID;

import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.core.io.ClassPathResource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class CourseSchemaTest {
    @Test
    void additiveSchema_canApplyTwiceAndHasFourTablesAndForeignKeys() throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        "jdbc:h2:mem:course_schema_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                        "sa",
                        "")) {
            try (var statement = connection.createStatement()) {
                statement.execute("create table club(club_id bigint primary key)");
                statement.execute("create table club_profile(club_profile_id bigint primary key)");
            }

            for (int i = 0; i < 2; i++) {
                ScriptUtils.executeSqlScript(
                        connection, new ClassPathResource("db/ddl/semo_courses_apply.sql"));
            }

            try (var tables =
                    connection
                            .getMetaData()
                            .getTables(null, null, "course_%", new String[] {"TABLE"})) {
                int count = 0;

                while (tables.next()) {
                    count++;
                }

                assertThat(count).isEqualTo(4);
            }

            try (var columns =
                    connection
                            .getMetaData()
                            .getColumns(null, null, "course_instructor", "public_contact_text")) {
                assertThat(columns.next()).isTrue();
            }

            try (var statement = connection.createStatement()) {
                assertThatThrownBy(
                                () ->
                                        statement.executeUpdate(
                                                "insert into course_operation(club_id,cohort_id,request_key,payload_hash,actor_profile_id) values (999,999,'request','hash',999)"))
                        .isInstanceOf(java.sql.SQLException.class);
            }
        }
    }
}
