package semo.back.service.feature.notice.biz;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import org.hibernate.Session;
import org.springframework.stereotype.Component;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.publiccontent.biz.PublicContentSource;
import semo.back.service.feature.publiccontent.vo.PublicContentFeed;
import semo.back.service.feature.publiccontent.vo.PublicContentItem;

/** One ordered board stream; feature records remain in their original tables. */
@Component
public class ClubBoardTimelineQuery {
    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager em;

    public record Entry(Long boardItemId, PublicContentItem featureItem) {}

    public record Page(
            List<Entry> entries, String nextCursor, List<PublicContentFeed.Kind> kinds) {}

    private record Source(
            String feature,
            String label,
            String type,
            String table,
            String id,
            String condition,
            String summary) {}

    private static final List<Source> CORE =
            List.of(
                    new Source(
                            "NOTICE",
                            "공지",
                            "NOTICE",
                            "club_notice",
                            "notice_id",
                            "r.deleted = false",
                            "r.content"),
                    new Source(
                            "SCHEDULE_MANAGE",
                            "일정",
                            "SCHEDULE_EVENT",
                            "club_schedule_event",
                            "event_id",
                            "r.event_status <> 'CANCELLED'",
                            "''"),
                    new Source(
                            "POLL",
                            "투표",
                            "SCHEDULE_VOTE",
                            "club_schedule_vote",
                            "vote_id",
                            "1=1",
                            "''"),
                    new Source(
                            "TOURNAMENT_RECORD",
                            "대회",
                            "TOURNAMENT",
                            "tournament_record",
                            "tournament_record_id",
                            "r.deleted = false and r.approval_status = 'APPROVED'",
                            "r.summary_text"));

    /**
     * 게시판 공유 원장과 기능별 항목을 같은 정렬·커서 기준으로 조회한다.
     *
     * 처리 규칙: 발행 시각 내림차순, 종류 오름차순, 콘텐츠·게시판 ID 내림차순의 복합 키를 사용해 같은 시각에 등록된 항목도 이어 탐색한다.
     *
     * 주의: 호출자가 모임 회원 접근을 검증하고 활성 기능 집합을 전달해야 한다.
     */
    public Page find(
            Long clubId,
            Set<String> enabled,
            String kind,
            String search,
            boolean pinnedOnly,
            String cursor,
            int size) {
        var kinds = new LinkedHashMap<String, String>();

        CORE.forEach(
                s -> {
                    if (enabled.contains(s.feature())) {
                        kinds.put(s.feature(), s.label());
                    }
                });
        PublicContentSource.ALL.forEach(
                s -> {
                    if (enabled.contains(s.key())) {
                        kinds.put(s.key(), s.label());
                    }
                });

        final String selectedKind = kind == null ? "ALL" : kind;

        if (!selectedKind.equals("ALL")
                && CORE.stream().noneMatch(s -> s.feature().equals(selectedKind))
                && PublicContentSource.ALL.stream().noneMatch(s -> s.key().equals(selectedKind))) {
            throw new SemoException.ValidationException("게시글 종류를 확인해주세요.");
        }
        if (search != null && search.length() > 100) {
            throw new SemoException.ValidationException("검색어는 100자 이하로 입력해주세요.");
        }

        var after = decode(cursor);
        List<String> parts = new ArrayList<>();

        for (var source : CORE) {
            if (enabled.contains(source.feature())
                    && (selectedKind.equals("ALL") || selectedKind.equals(source.feature()))) {
                parts.add(
                        "select '"
                                + source.feature()
                                + "' kind, r."
                                + source.id()
                                + " content_id, r.title title, "
                                + "substring(coalesce("
                                + source.summary()
                                + ", ''),1,300) summary, 'PUBLISHED' status, cast(null as date) start_date, cast(null as date) end_date, "
                                + "bi.create_date published_at, bi.board_item_id board_item_id from club_board_item bi join "
                                + source.table()
                                + " r on r."
                                + source.id()
                                + "=bi.content_id and r.club_id=bi.club_id where bi.club_id=:clubId and bi.content_type='"
                                + source.type()
                                + "' and ("
                                + source.condition()
                                + ")"
                                + (pinnedOnly ? " and r.pinned=true" : ""));
            }
        }

        for (var source : PublicContentSource.ALL) {
            if (enabled.contains(source.key())
                    && (selectedKind.equals("ALL") || selectedKind.equals(source.key()))
                    && (!pinnedOnly || source.key().equals("TOURNAMENT_RECORD"))) {
                parts.add(
                        "select source.*, cast(0 as signed) board_item_id from ("
                                + source.boardSql()
                                + (pinnedOnly ? " and pinned = true" : "")
                                + ") source");
            }
        }

        var labels =
                kinds.entrySet().stream()
                        .map(e -> new PublicContentFeed.Kind(e.getKey(), e.getValue()))
                        .toList();

        if (parts.isEmpty()) {
            return new Page(List.of(), null, labels);
        }

        String sql =
                "select * from ("
                        + String.join(" union all ", parts)
                        + ") feed where "
                        + "(:search='' or locate(:search, lower(title))>0 or locate(:search,lower(summary))>0) "
                        + (after == null
                                ? ""
                                : "and (published_at < :at or (published_at = :at and (kind > :kind or (kind = :kind and (content_id < :id or (content_id = :id and board_item_id < :boardId)))))) ")
                        + "order by published_at desc, kind asc, content_id desc, board_item_id desc";
        var query =
                em.unwrap(Session.class)
                        .createNativeQuery(sql, Tuple.class)
                        .addScalar("kind", String.class)
                        .addScalar("content_id", Long.class)
                        .addScalar("title", String.class)
                        .addScalar("summary", String.class)
                        .addScalar("status", String.class)
                        .addScalar("start_date", java.time.LocalDate.class)
                        .addScalar("end_date", java.time.LocalDate.class)
                        .addScalar("published_at", LocalDateTime.class)
                        .addScalar("board_item_id", Long.class)
                        .setParameter("clubId", clubId)
                        .setParameter(
                                "search",
                                search == null ? "" : search.trim().toLowerCase(Locale.ROOT))
                        .setMaxResults(size + 1);

        if (after != null) {
            query.setParameter("at", after.at())
                    .setParameter("kind", after.kind())
                    .setParameter("id", after.id())
                    .setParameter("boardId", after.boardId());
        }

        var rows = query.getResultList();
        var page = rows.stream().limit(size).toList();

        return new Page(
                page.stream().map(row -> toEntry(clubId, row)).toList(),
                rows.size() > size ? encode(page.getLast()) : null,
                labels);
    }

    private Entry toEntry(Long clubId, Tuple row) {
        long boardId = ((Number) row.get("board_item_id")).longValue();

        if (boardId > 0) {
            return new Entry(boardId, null);
        }

        String kind = row.get("kind", String.class);
        var source =
                PublicContentSource.ALL.stream()
                        .filter(s -> s.key().equals(kind))
                        .findFirst()
                        .orElseThrow();
        long id = ((Number) row.get("content_id")).longValue();

        return new Entry(
                null,
                new PublicContentItem(
                        kind + ":" + id,
                        kind,
                        source.label(),
                        id,
                        row.get("title", String.class),
                        row.get("summary", String.class),
                        row.get("status", String.class),
                        source.dateLabel(),
                        date(row.get("start_date")),
                        date(row.get("end_date")),
                        time(row.get("published_at")).toString(),
                        "/clubs/"
                                + clubId
                                + "/more/"
                                + source.route().replace("{id}", Long.toString(id))));
    }

    private record Cursor(LocalDateTime at, String kind, long id, long boardId) {}

    /**
     * 외부에서 받은 게시판 커서를 검증된 탐색 위치로 변환한다.
     *
     * 처리 규칙: 길이·필드 수·종류 형식·양수 식별자를 검사하고 디코딩 오류를 사용자 입력 오류로 바꾼다.
     */
    private Cursor decode(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        try {
            if (value.length() > 300) {
                throw new IllegalArgumentException();
            }

            var fields =
                    new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8)
                            .split("\\|", -1);

            if (fields.length != 4 || !fields[1].matches("[A-Z_]+")) {
                throw new IllegalArgumentException();
            }

            var result =
                    new Cursor(
                            LocalDateTime.parse(fields[0]),
                            fields[1],
                            Long.parseLong(fields[2]),
                            Long.parseLong(fields[3]));

            if (result.id() < 1 || result.boardId() < 0) {
                throw new IllegalArgumentException();
            }

            return result;
        } catch (RuntimeException error) {
            throw new SemoException.ValidationException("게시판 탐색 위치를 확인해주세요.");
        }
    }

    private String encode(Tuple row) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                        (time(row.get("published_at"))
                                        + "|"
                                        + row.get("kind")
                                        + "|"
                                        + row.get("content_id")
                                        + "|"
                                        + row.get("board_item_id"))
                                .getBytes(StandardCharsets.UTF_8));
    }

    private LocalDateTime time(Object value) {
        return value instanceof java.sql.Timestamp stamp
                ? stamp.toLocalDateTime()
                : value instanceof LocalDateTime time
                        ? time
                        : LocalDateTime.parse(value.toString().replace(' ', 'T'));
    }

    private String date(Object value) {
        return value == null ? null : value.toString().substring(0, 10);
    }
}
