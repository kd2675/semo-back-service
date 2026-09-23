package semo.back.service.feature.exchange.biz;

import static org.assertj.core.api.Assertions.*;

import java.sql.DriverManager;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class ExchangeSchemaTest {
    @Test
    void schema_applyTwice_preservesThreeTables() throws Exception {
        try (var c =
                DriverManager.getConnection(
                        "jdbc:h2:mem:exchange_schema_"
                                + UUID.randomUUID()
                                + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                        "sa",
                        "")) {
            for (int i = 0; i < 2; i++) {
                ScriptUtils.executeSqlScript(
                        c, new ClassPathResource("db/ddl/semo_exchanges_apply.sql"));
            }

            try (var r = c.getMetaData().getTables(null, null, "%", new String[] {"TABLE"})) {
                int count = 0;

                while (r.next()) {
                    if (java.util.Set.of(
                                    "club_exchange", "exchange_participation", "exchange_audit")
                            .contains(r.getString("TABLE_NAME"))) {
                        count++;
                    }
                }

                assertThat(count).isEqualTo(3);
            }
        }
    }
}
