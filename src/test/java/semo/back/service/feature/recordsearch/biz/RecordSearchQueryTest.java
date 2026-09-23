package semo.back.service.feature.recordsearch.biz;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import semo.back.service.common.exception.SemoException;

import static org.assertj.core.api.Assertions.*;

class RecordSearchQueryTest {
    private final LocalDate today = LocalDate.of(2026, 1, 1);

    private RecordSearchQuery parse(String q) {
        return RecordSearchQuery.parse(q, null, "ALL", null, null, 0, today);
    }

    @Test
    void lastMonth_yearBoundary_resolvesDecember() {
        assertThat(parse("지난달 체육관 정산").from()).isEqualTo(LocalDate.of(2025, 12, 1));
    }

    @Test
    void lastMonth_yearBoundary_endsDecember() {
        assertThat(parse("지난달 체육관 정산").to()).isEqualTo(LocalDate.of(2025, 12, 31));
    }

    @Test
    void period_keyword_removedFromTerms() {
        assertThat(parse("지난달 체육관 정산").terms()).containsExactly("체육관", "정산");
    }

    @Test
    void lastWeek_weekBoundary_usesMonday() {
        assertThat(parse("지난주").from()).isEqualTo(LocalDate.of(2025, 12, 22));
    }

    @Test
    void explicitDate_withPeriod_takesPrecedence() {
        assertThat(RecordSearchQuery.parse("지난달", null, "ALL", today, null, 0, today).from())
                .isEqualTo(today);
    }

    @Test
    void period_ambiguous_rejected() {
        assertThatThrownBy(() -> parse("지난달 오늘"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void period_insideWord_remainsLiteral() {
        assertThat(parse("지난달의정산").terms()).containsExactly("지난달의정산");
    }

    @Test
    void terms_duplicateAndCase_normalized() {
        assertThat(parse("ABC abc % _").terms()).containsExactly("abc", "%", "_");
    }

    @Test
    void query_long_rejected() {
        assertThatThrownBy(() -> parse("가".repeat(101)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void query_tooManyTerms_rejected() {
        assertThatThrownBy(() -> parse("a b c d e f g h i j k"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void dates_reversed_rejected() {
        assertThatThrownBy(
                        () ->
                                RecordSearchQuery.parse(
                                        "", null, "ALL", today, today.minusDays(1), 0, today))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void kind_unknown_rejected() {
        assertThatThrownBy(() -> RecordSearchQuery.parse("", null, "SECRET", null, null, 0, today))
                .isInstanceOf(SemoException.ValidationException.class);
    }
}
