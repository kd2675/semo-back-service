package semo.back.service.common.datasource;

import java.util.Locale;
import java.util.Set;

/** Destructive Hibernate schema generation is restricted to disposable in-memory tests. */
public final class SchemaGenerationGuard {
    private SchemaGenerationGuard() { }

    public static void validate(String ddlAuto, String masterUrl, String replicaUrl) {
        if (!Set.of("create", "create-drop", "create-only", "drop").contains(ddlAuto.trim().toLowerCase(Locale.ROOT))) return;
        if (!masterUrl.startsWith("jdbc:h2:mem:") || !replicaUrl.startsWith("jdbc:h2:mem:")) {
            throw new IllegalStateException("Destructive schema generation is permitted only for disposable H2 memory databases. Apply reviewed SQL migrations to persistent databases.");
        }
    }
}
