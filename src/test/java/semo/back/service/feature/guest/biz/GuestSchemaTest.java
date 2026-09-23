package semo.back.service.feature.guest.biz;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.DriverManager;
import java.util.UUID;

class GuestSchemaTest {
    @Test
    void schema_applyTwice_preservesFiveTables() throws Exception {
        try (var c =
                DriverManager.getConnection(
                        "jdbc:h2:mem:guest_schema_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                        "sa",
                        "")) {
            for (int i = 0; i < 2; i++) {
                ScriptUtils.executeSqlScript(
                        c, new ClassPathResource("db/ddl/semo_guests_apply.sql"));
            }

            try (var r = c.getMetaData().getTables(null, null, "%", new String[] {"TABLE"})) {
                int count = 0;

                while (r.next()) {
                    if (java.util.Set.of(
                                    "guest_setting",
                                    "guest_session",
                                    "guest_application",
                                    "guest_invite",
                                    "guest_audit")
                            .contains(r.getString("TABLE_NAME"))) {
                        count++;
                    }
                }

                assertThat(count).isEqualTo(5);
            }
        }
    }
}
