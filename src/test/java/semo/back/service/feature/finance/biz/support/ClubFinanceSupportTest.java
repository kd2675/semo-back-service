package semo.back.service.feature.finance.biz.support;

import java.math.BigDecimal;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import semo.back.service.common.exception.SemoException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClubFinanceSupportTest {
    private final ClubFinanceSupport support = new ClubFinanceSupport();

    @ParameterizedTest
    @ValueSource(strings = {"0.001", "10000.125", "9999999999.999", "10000000000", "1E+20"})
    void normalizeAmount_valueCannotBeStoredExactly_rejectsInput(String value) {
        assertThatThrownBy(() -> support.normalizeAmount(new BigDecimal(value)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @ParameterizedTest
    @CsvSource({"0.01,0.01", "10000.1200,10000.12", "1E+3,1000.00", "9999999999.99,9999999999.99"})
    void normalizeAmount_storableValue_preservesAmount(String value, String expected) {
        assertThat(support.normalizeAmount(new BigDecimal(value)))
                .isEqualTo(new BigDecimal(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.001", "10000.125", "999999999999.999", "1000000000000"})
    void normalizeNonNegativeAmount_valueCannotBeStoredExactly_rejectsInput(String value) {
        assertThatThrownBy(() -> support.normalizeNonNegativeAmount(new BigDecimal(value), "음수 금액"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @ParameterizedTest
    @CsvSource({"0,0.00", "0.0000,0.00", "10000.1200,10000.12", "999999999999.99,999999999999.99"})
    void normalizeNonNegativeAmount_storableValue_preservesAmount(String value, String expected) {
        assertThat(support.normalizeNonNegativeAmount(new BigDecimal(value), "음수 금액"))
                .isEqualTo(new BigDecimal(expected));
    }
}
