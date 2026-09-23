package semo.back.service.common.datasource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SchemaGenerationGuardTest {
    @Test
    void schema_createDropOnMysql_refusesDestructiveGeneration() {
        assertThatThrownBy(
                        () ->
                                SchemaGenerationGuard.validate(
                                        "create-drop",
                                        "jdbc:mysql://localhost/SEMO",
                                        "jdbc:mysql://localhost/SEMO"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void schema_createOnMemoryDatabase_allowsDisposableTest() {
        assertThatCode(
                        () ->
                                SchemaGenerationGuard.validate(
                                        "create", "jdbc:h2:mem:test", "jdbc:h2:mem:test"))
                .doesNotThrowAnyException();
    }

    @Test
    void schema_validateOnMysql_allowsNormalStartup() {
        assertThatCode(
                        () ->
                                SchemaGenerationGuard.validate(
                                        "validate",
                                        "jdbc:mysql://localhost/SEMO",
                                        "jdbc:mysql://localhost/SEMO"))
                .doesNotThrowAnyException();
    }

    @Test
    void schema_persistentReplicaWithMemoryMaster_refusesDestructiveGeneration() {
        assertThatThrownBy(
                        () ->
                                SchemaGenerationGuard.validate(
                                        "create-drop", "jdbc:h2:mem:test", "jdbc:h2:file:./data"))
                .isInstanceOf(IllegalStateException.class);
    }
}
