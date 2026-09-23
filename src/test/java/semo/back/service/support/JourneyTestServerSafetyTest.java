package semo.back.service.support;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class JourneyTestServerSafetyTest {
    @Test
    void startup_memoryDatabase_allowsFixture() {
        assertThatCode(() -> JourneyTestServer.validateDatabase(memory()))
                .doesNotThrowAnyException();
    }

    @Test
    void startup_mysqlOverride_failsBeforeDatabaseConnection() {
        var environment =
                memory().withProperty(
                                "database.datasource.pub.master.url",
                                "jdbc:mysql://example.invalid/SEMO");

        assertThatThrownBy(() -> JourneyTestServer.validateDatabase(environment))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void startup_externalReadReplica_failsBeforeDatabaseConnection() {
        var environment =
                memory().withProperty(
                                "database.datasource.pub.slave1.url",
                                "jdbc:mysql://example.invalid/SEMO");

        assertThatThrownBy(() -> JourneyTestServer.validateDatabase(environment))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void startup_fileDatabase_failsBeforeDatabaseConnection() {
        var environment =
                memory().withProperty(
                                "database.datasource.pub.master.url", "jdbc:h2:file:./existing");

        assertThatThrownBy(() -> JourneyTestServer.validateDatabase(environment))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void startup_wrongDriver_failsBeforeDatabaseConnection() {
        var environment =
                memory().withProperty(
                                "database.datasource.pub.master.driver-class-name",
                                "com.mysql.cj.jdbc.Driver");

        assertThatThrownBy(() -> JourneyTestServer.validateDatabase(environment))
                .isInstanceOf(IllegalStateException.class);
    }

    private MockEnvironment memory() {
        var environment = new MockEnvironment();

        for (String source : java.util.List.of("master", "slave1")) {
            environment
                    .withProperty(
                            "database.datasource.pub." + source + ".url", "jdbc:h2:mem:disposable")
                    .withProperty(
                            "database.datasource.pub." + source + ".driver-class-name",
                            "org.h2.Driver");
        }

        return environment;
    }
}
