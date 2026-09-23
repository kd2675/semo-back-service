package semo.back.service.feature.raffle.biz;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.UUID;

import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.core.io.ByteArrayResource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class RaffleMigrationTest {
    private ByteArrayResource resource(String sql) {
        return new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void additiveSchema_repeat_preservesQuestionAndExistingData() throws Exception {
        try (var connection =
                        DriverManager.getConnection(
                                "jdbc:h2:mem:raffle_migration_"
                                        + UUID.randomUUID()
                                        + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                                "sa",
                                "");
                var ddl = getClass().getResourceAsStream("/db/ddl/semo_raffles_apply.sql")) {
            ScriptUtils.executeSqlScript(
                    connection,
                    resource(
                            "create table club(club_id bigint primary key); create table club_profile(club_profile_id bigint primary key); insert into club values(1); insert into club_profile values(2);"));

            String sql = new String(ddl.readAllBytes(), StandardCharsets.UTF_8);

            ScriptUtils.executeSqlScript(connection, resource(sql));
            ScriptUtils.executeSqlScript(
                    connection,
                    resource(
                            "insert into raffle_campaign(club_id,created_by_profile_id,request_key,request_hash,title,prize_description,rules,winner_count,status_code,deleted,revision,create_date,update_date) values(1,2,'request','hash','title','prize','rules',1,'DRAFT',false,0,current_timestamp,current_timestamp);"));
            ScriptUtils.executeSqlScript(connection, resource(sql));

            try (var statement = connection.createStatement();
                    var rows =
                            statement.executeQuery(
                                    "select count(*) from raffle_campaign q join club c on c.club_id=q.club_id join club_profile p on p.club_profile_id=q.created_by_profile_id")) {
                rows.next();

                assertThat(rows.getInt(1)).isEqualTo(1);
            }
        }
    }
}
