package semo.back.service.feature.help.biz;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.UUID;

import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.core.io.ByteArrayResource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class HelpMigrationTest {
    private ByteArrayResource resource(String sql) {
        return new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void additiveSchema_repeated_preservesExistingRecordsAndActivation() throws Exception {
        try (var connection =
                        DriverManager.getConnection(
                                "jdbc:h2:mem:help_migration_"
                                        + UUID.randomUUID()
                                        + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                                "sa",
                                "");
                var ddl = getClass().getResourceAsStream("/db/ddl/semo_help_requests_apply.sql")) {
            ScriptUtils.executeSqlScript(
                    connection,
                    resource(
                            "create table club(club_id bigint primary key); create table club_profile(club_profile_id bigint primary key); insert into club values(1); insert into club_profile values(2); create table feature_activation(club_id bigint,feature_key varchar(50),enabled boolean); insert into feature_activation values(1,'TODO',true);"));

            String sql = new String(ddl.readAllBytes(), StandardCharsets.UTF_8);

            ScriptUtils.executeSqlScript(connection, resource(sql));
            ScriptUtils.executeSqlScript(
                    connection,
                    resource(
                            "insert into help_request(club_id,author_profile_id,author_name,title,body,location,status_code,offers_started,revision,request_key,request_hash,create_date,update_date) values(1,2,'member','title','body','','OPEN',false,0,'request','hash',current_timestamp,current_timestamp);"));
            ScriptUtils.executeSqlScript(connection, resource(sql));

            try (var statement = connection.createStatement();
                    var rows =
                            statement.executeQuery(
                                    "select count(*) from help_request h join club c on c.club_id=h.club_id join feature_activation f on f.club_id=c.club_id and f.feature_key='TODO' and f.enabled=true")) {
                rows.next();

                assertThat(rows.getInt(1)).isEqualTo(1);
            }
        }
    }

    @Test
    void additiveSeed_repeated_onlyAddsCatalogWithoutOverwritingExistingValues() throws Exception {
        try (var connection =
                        DriverManager.getConnection(
                                "jdbc:h2:mem:help_seed_"
                                        + UUID.randomUUID()
                                        + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                                "sa",
                                "");
                var source =
                        getClass().getResourceAsStream("/db/seed/semo_help_requests_seed.sql")) {
            ScriptUtils.executeSqlScript(
                    connection,
                    resource(
                            "create table feature_catalog(feature_key varchar(50) primary key,display_name varchar(100),description varchar(500),icon_name varchar(100),navigation_scope varchar(30),active boolean,sort_order int,create_date timestamp,update_date timestamp); create table feature_permission_catalog(permission_key varchar(50) primary key,feature_key varchar(50),display_name varchar(100),description varchar(500),ownership_scope varchar(30),active boolean,sort_order int,create_date timestamp,update_date timestamp);"));

            String sql = new String(source.readAllBytes(), StandardCharsets.UTF_8);

            ScriptUtils.executeSqlScript(connection, resource(sql));
            ScriptUtils.executeSqlScript(
                    connection,
                    resource(
                            "update feature_catalog set sort_order=999 where feature_key='HELP_REQUEST';"));
            ScriptUtils.executeSqlScript(connection, resource(sql));

            try (var statement = connection.createStatement();
                    var rows =
                            statement.executeQuery(
                                    "select sort_order,(select count(*) from feature_permission_catalog) as permissions from feature_catalog where feature_key='HELP_REQUEST'")) {
                rows.next();

                assertThat(java.util.List.of(rows.getInt(1), rows.getInt(2)))
                        .containsExactly(999, 2);
            }
        }
    }
}
