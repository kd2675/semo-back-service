package semo.back.service.feature.survey.biz;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.UUID;

import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.core.io.ByteArrayResource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class SurveyMigrationTest {
    private ByteArrayResource resource(String sql) {
        return new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void additiveSchema_repeatedApply_preservesExistingData() throws Exception {
        try (var connection =
                        DriverManager.getConnection(
                                "jdbc:h2:mem:survey_migration_"
                                        + UUID.randomUUID()
                                        + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                                "sa",
                                "");
                var ddl = getClass().getResourceAsStream("/db/ddl/semo_surveys_apply.sql")) {
            ScriptUtils.executeSqlScript(
                    connection,
                    resource(
                            "create table club(club_id bigint primary key); create table club_profile(club_profile_id bigint primary key); insert into club values(1); insert into club_profile values(2);"));

            String sql = new String(ddl.readAllBytes(), StandardCharsets.UTF_8);

            ScriptUtils.executeSqlScript(connection, resource(sql));
            ScriptUtils.executeSqlScript(
                    connection,
                    resource(
                            "insert into survey_form(club_id,request_key,request_hash,title,description,status_code,created_by_club_profile_id,deleted,revision,create_date,update_date) values(1,'request','hash','title','','DRAFT',2,false,0,current_timestamp,current_timestamp);"));
            ScriptUtils.executeSqlScript(connection, resource(sql));

            try (var statement = connection.createStatement();
                    var rows = statement.executeQuery("select count(*) from survey_form")) {
                rows.next();

                assertThat(rows.getInt(1)).isEqualTo(1);
            }

            try (var statement = connection.createStatement();
                    var rows =
                            statement.executeQuery(
                                    "select count(*) from INFORMATION_SCHEMA.TABLES where TABLE_SCHEMA='PUBLIC' and TABLE_NAME like 'survey_%'")) {
                rows.next();

                assertThat(rows.getInt(1)).isEqualTo(6);
            }
        }
    }
}
