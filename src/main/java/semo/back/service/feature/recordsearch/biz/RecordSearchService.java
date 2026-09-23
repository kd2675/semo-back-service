package semo.back.service.feature.recordsearch.biz;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.database.pub.repository.RecordSearchRepository;
import semo.back.service.feature.decision.biz.ClubDecisionService;
import semo.back.service.feature.finance.biz.policy.ClubFinancePermissionService;
import semo.back.service.feature.recordsearch.vo.RecordSearchContracts.ClubOption;
import semo.back.service.feature.recordsearch.vo.RecordSearchContracts.Item;
import semo.back.service.feature.recordsearch.vo.RecordSearchContracts.Result;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class RecordSearchService {
    private final ProfileUserRepository profiles;
    private final RecordSearchRepository repository;
    private final ClubDecisionService decisions;
    private final ClubFinancePermissionService finance;

    public Result search(
            String userKey,
            String query,
            Long clubId,
            String kind,
            LocalDate from,
            LocalDate to,
            int page) {
        if (userKey == null || userKey.isBlank()) {
            throw new SemoException.UnauthorizedException("로그인이 필요합니다.");
        }

        var filter =
                RecordSearchQuery.parse(
                        query,
                        clubId,
                        kind,
                        from,
                        to,
                        page,
                        LocalDate.now(ZoneId.of("Asia/Seoul")));
        var profile =
                profiles.findByUserKey(userKey)
                        .orElseThrow(() -> new SemoException.UnauthorizedException("프로필을 확인해주세요."));
        var accesses = repository.activeAccesses(profile.getProfileId());
        var clubs =
                accesses.stream()
                        .map(a -> new ClubOption(a.club().getClubId(), a.club().getName()))
                        .toList();

        if (clubId != null && clubs.stream().noneMatch(c -> c.clubId().equals(clubId))) {
            throw new SemoException.ResourceNotFoundException("Club", "clubId", clubId);
        }

        var selected =
                accesses.stream()
                        .filter(a -> clubId == null || clubId.equals(a.club().getClubId()))
                        .toList();
        var decisionClubs =
                selected.stream()
                        .filter(decisions::canViewAdmin)
                        .map(a -> a.club().getClubId())
                        .toList();
        var financeClubs =
                selected.stream()
                        .filter(finance::canViewAdminFinance)
                        .map(a -> a.club().getClubId())
                        .toList();
        var rows =
                accesses.isEmpty()
                        ? List.<Object[]>of()
                        : repository.search(
                                profile.getProfileId(), filter, decisionClubs, financeClubs);

        return new Result(
                rows.stream().limit(20).map(row -> item(row, filter.terms())).toList(),
                page,
                rows.size() > 20,
                clubs,
                filter.terms(),
                filter.from(),
                filter.to(),
                filter.periodHint());
    }

    private Item item(Object[] row, List<String> terms) {
        long id = ((Number) row[0]).longValue(), clubId = ((Number) row[1]).longValue();
        String type = (String) row[3], scope = (String) row[7], root = "/clubs/" + clubId;
        String href =
                switch (type) {
                    case "NOTICE" -> root + "/board/" + id;
                    case "SCHEDULE" -> root + "/schedule/" + id;
                    case "DECISION" ->
                            root
                                    + ("ADMIN".equals(scope) ? "/admin" : "")
                                    + "/more/decisions#decision-"
                                    + id;
                    case "FINANCE_OBLIGATION" ->
                            "ADMIN".equals(scope)
                                    ? root + "/admin/more/finance?tab=BILLING&obligationId=" + id
                                    : root
                                            + "/more/finance?view="
                                            + ("DUE".equals(scope) ? "due" : "history")
                                            + "#obligation-"
                                            + id;
                    case "FINANCE_REQUEST" ->
                            root
                                    + (scope.startsWith("ADMIN_")
                                            ? "/admin/more/finance?tab="
                                                    + ("ADMIN_SETTLEMENT_REQUEST".equals(scope)
                                                            ? "SETTLEMENTS"
                                                            : "EXPENSES")
                                            : "/more/finance?view=requests")
                                    + "#request-"
                                    + id;
                    default -> root + "/admin/more/finance?tab=EXPENSES#expense-" + id;
                };
        String label =
                switch (type) {
                    case "NOTICE" -> "공지";
                    case "SCHEDULE" -> "일정";
                    case "DECISION" -> "회의록·결정";
                    case "FINANCE_OBLIGATION" -> "재정 · 청구";
                    case "FINANCE_REQUEST" -> "재정 · 요청";
                    default -> "재정 · 지출";
                };
        String dateLabel =
                switch (type) {
                    case "SCHEDULE" -> "시작일";
                    case "DECISION" -> "적용·회의일";
                    case "FINANCE_EXPENSE" -> "지출일";
                    default -> "등록일";
                };
        LocalDateTime date =
                row[6] instanceof Timestamp timestamp
                        ? timestamp.toLocalDateTime()
                        : (LocalDateTime) row[6];

        return new Item(
                type + ":" + id,
                clubId,
                (String) row[2],
                type.startsWith("FINANCE") ? "FINANCE" : type,
                label,
                (String) row[4],
                excerpt((String) row[5], terms),
                date,
                dateLabel,
                href);
    }

    private String excerpt(String text, List<String> terms) {
        String plain =
                text == null ? "" : text.replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").strip();
        String lower = plain.toLowerCase(Locale.ROOT);
        int match = terms.stream().mapToInt(lower::indexOf).filter(i -> i >= 0).min().orElse(0);
        int start = Math.max(0, match - 35), end = Math.min(plain.length(), start + 180);

        return (start > 0 ? "…" : "")
                + plain.substring(start, end)
                + (end < plain.length() ? "…" : "");
    }
}
