package semo.back.service.feature.album.biz;

import java.sql.DriverManager;
import java.util.UUID;

import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.core.io.ClassPathResource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class AlbumSchemaTest {
    @Test
    void schema_applyTwice_preservesThreeTables() throws Exception {
        try (var c =
                DriverManager.getConnection(
                        "jdbc:h2:mem:album_schema_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                        "sa",
                        "")) {
            for (int i = 0; i < 2; i++) {
                ScriptUtils.executeSqlScript(
                        c, new ClassPathResource("db/ddl/semo_albums_apply.sql"));
            }

            try (var r = c.getMetaData().getTables(null, null, "%", new String[] {"TABLE"})) {
                int count = 0;

                while (r.next()) {
                    if (java.util.Set.of("album_photo", "album_audit", "activity_album")
                            .contains(r.getString("TABLE_NAME"))) {
                        count++;
                    }
                }

                assertThat(count).isEqualTo(3);
            }
        }
    }
}
