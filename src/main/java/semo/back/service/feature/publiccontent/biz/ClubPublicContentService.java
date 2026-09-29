package semo.back.service.feature.publiccontent.biz;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import lombok.RequiredArgsConstructor;
import org.hibernate.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.publiccontent.vo.PublicContentFeed;
import semo.back.service.feature.publiccontent.vo.PublicContentItem;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubPublicContentService {
    private static final int PAGE_SIZE = 12;

    private final ClubAccessResolver accessResolver;
    private final ClubFeatureService features;

    @PersistenceContext(unitName = "pubEntityManager")
    private EntityManager entityManager;

    /**
     * 활성 더보기 기능의 회원 공개 항목을 모임 범위에서 조회한다.
     *
     * <p>처리 규칙: 활성 멤버를 확인하고 허용된 원본 정의의 공개 조건·필드만 합쳐 검색한다.
     *
     * <p>주의: 여기서 공개는 인터넷 전체 공개가 아니라 해당 모임 회원에게 제공 가능한 범위를 뜻한다.
     */
    public PublicContentFeed board(
            Long clubId, String userKey, String kind, String search, int page) {
        accessResolver.requireActiveMember(clubId, userKey);

        if (page < 0 || page > 100000 || search.length() > 100) {
            throw new SemoException.ValidationException("검색 조건을 확인해주세요.");
        }
        if (!"ALL".equals(kind)
                && PublicContentSource.ALL.stream().noneMatch(s -> s.key().equals(kind))) {
            throw new SemoException.ValidationException("공개 콘텐츠 종류를 확인해주세요.");
        }

        Set<String> enabled = features.getEnabledFeatureKeys(clubId);
        var sources =
                PublicContentSource.ALL.stream().filter(s -> enabled.contains(s.key())).toList();
        var rows =
                query(
                        clubId,
                        sources.stream()
                                .filter(s -> "ALL".equals(kind) || s.key().equals(kind))
                                .toList(),
                        search.trim(),
                        null,
                        null,
                        page * PAGE_SIZE,
                        PAGE_SIZE + 1);

        return new PublicContentFeed(
                rows.stream().limit(PAGE_SIZE).toList(),
                rows.size() > PAGE_SIZE,
                page,
                sources.stream().map(s -> new PublicContentFeed.Kind(s.key(), s.label())).toList());
    }

    /**
     * 활성 더보기 기능 중 날짜가 있는 회원 공개 항목을 일정에 연결한다.
     *
     * <p>처리 규칙: 모임 접근과 활성 기능을 확인하고 시작·종료 구간이 조회 기간에 겹치는 원본만 반환한다.
     */
    public List<PublicContentItem> calendar(
            Long clubId, String userKey, LocalDate start, LocalDate end) {
        accessResolver.requireActiveMember(clubId, userKey);

        Set<String> enabled = features.getEnabledFeatureKeys(clubId);

        return query(
                clubId,
                PublicContentSource.ALL.stream()
                        .filter(
                                s ->
                                        enabled.contains(s.key())
                                                && !"TRAINING_COURSE".equals(s.key())
                                                && !s.start().equals("null"))
                        .toList(),
                "",
                start,
                end,
                0,
                null);
    }

    /**
     * 검증된 원본 정의들을 통합 조회해 콘텐츠별 회원 경로로 변환한다.
     *
     * <p>처리 규칙: 원본 목록의 SQL만 결합하고 모임 ID·검색어·기간은 매개변수로 전달하며 발행일·종류·ID 순으로 정렬한다.
     *
     * <p>주의: 호출자는 회원 접근과 기능 활성 범위를 먼저 제한해야 한다.
     */
    private List<PublicContentItem> query(
            Long clubId,
            List<PublicContentSource> sources,
            String search,
            LocalDate start,
            LocalDate end,
            int offset,
            Integer limit) {
        if (sources.isEmpty()) {
            return List.of();
        }

        String sql =
                "select * from ("
                        + sources.stream()
                                .map(s -> start == null ? s.boardSql() : s.calendarSql())
                                .collect(Collectors.joining(" union all "))
                        + ") content where (:search = '' or locate(:search, lower(title)) > 0 or"
                        + " locate(:search, lower(summary)) > 0) "
                        + (start == null
                                ? ""
                                : "and start_date <= :endDate and coalesce(end_date, start_date) >="
                                      + " :startDate ")
                        + "order by published_at desc, kind asc, content_id desc";
        var query =
                entityManager
                        .unwrap(Session.class)
                        .createNativeQuery(sql, Tuple.class)
                        .setParameter("clubId", clubId)
                        .setParameter("search", search.toLowerCase(Locale.ROOT))
                        .setFirstResult(offset);

        if (limit != null) {
            query.setMaxResults(limit);
        }

        if (start != null) {
            query.setParameter("startDate", start).setParameter("endDate", end);
        }

        return query.getResultList().stream()
                .map(
                        row -> {
                            String kind = row.get("kind", String.class);
                            var source =
                                    sources.stream()
                                            .filter(s -> s.key().equals(kind))
                                            .findFirst()
                                            .orElseThrow();
                            long id = ((Number) row.get("content_id")).longValue();

                            return new PublicContentItem(
                                    kind
                                            + ":"
                                            + id
                                            + (start == null
                                                            || row.get("date_key", String.class)
                                                                    .isEmpty()
                                                    ? ""
                                                    : ":" + row.get("date_key", String.class)),
                                    kind,
                                    source.label(),
                                    id,
                                    row.get("title", String.class),
                                    row.get("summary", String.class),
                                    row.get("status", String.class),
                                    start == null
                                            ? source.dateLabel()
                                            : row.get("date_label", String.class),
                                    date(row.get("start_date")),
                                    date(row.get("end_date")),
                                    String.valueOf(row.get("published_at")),
                                    "/clubs/"
                                            + clubId
                                            + "/more/"
                                            + source.route().replace("{id}", Long.toString(id)));
                        })
                .toList();
    }

    private String date(Object value) {
        return value == null ? null : value.toString().substring(0, 10);
    }
}
