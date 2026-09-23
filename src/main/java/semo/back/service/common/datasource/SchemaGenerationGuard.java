package semo.back.service.common.datasource;

import java.util.Locale;
import java.util.Set;

/** Destructive Hibernate schema generation is restricted to disposable in-memory tests. */
public final class SchemaGenerationGuard {
    private SchemaGenerationGuard() {}

    /**
     * 폐기 가능한 메모리 DB 밖에서 파괴적 스키마 생성을 차단한다.
     *
     * 처리 규칙: create·create-drop·create-only·drop 설정은 master와 replica가 모두 H2 메모리 주소일 때만 허용한다.
     *
     * 주의: 이 검사는 애플리케이션 시작 시의 스키마 생성 보호이며 수동 SQL 실행을 검증하는 기능은 아니다.
     */
    public static void validate(String ddlAuto, String masterUrl, String replicaUrl) {
        if (!Set.of("create", "create-drop", "create-only", "drop")
                .contains(ddlAuto.trim().toLowerCase(Locale.ROOT))) {
            return;
        }

        if (!masterUrl.startsWith("jdbc:h2:mem:") || !replicaUrl.startsWith("jdbc:h2:mem:")) {
            throw new IllegalStateException(
                    "Destructive schema generation is permitted only for disposable H2 memory databases. Apply reviewed SQL migrations to persistent databases.");
        }
    }
}
