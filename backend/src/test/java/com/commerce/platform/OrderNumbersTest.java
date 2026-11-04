package com.commerce.platform;

import com.commerce.platform.orders.application.OrderNumbers;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderNumbersTest {

    @Test
    void formatsWithPrefixYearAndPaddedSequence() {
        assertThat(OrderNumbers.format("SP", 2026, 123)).isEqualTo("SP-2026-000123");
        assertThat(OrderNumbers.format("MGZ", 2026, 1)).isEqualTo("MGZ-2026-000001".replace("MGZ", "MGZ"));
    }

    @Test
    void sequencesBeyondSixDigitsStillValidate() {
        String number = OrderNumbers.format("SP", 2026, 12_345_678);
        assertThat(number).isEqualTo("SP-2026-12345678");
        assertThat(OrderNumbers.isValid(number)).isTrue();
    }

    @Test
    void invalidPrefixOrSequenceIsRejected() {
        assertThatThrownBy(() -> OrderNumbers.format("s", 2026, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OrderNumbers.format("ABCDEF", 2026, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OrderNumbers.format("SP", 2026, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void validationAcceptsOnlyTheNumberShape() {
        assertThat(OrderNumbers.isValid("SP-2026-000123")).isTrue();
        assertThat(OrderNumbers.isValid("sp-2026-000123")).isFalse();
        assertThat(OrderNumbers.isValid("SP-26-000123")).isFalse();
        assertThat(OrderNumbers.isValid("SP-2026-123")).isFalse();
        assertThat(OrderNumbers.isValid("SP-2026-000123; drop table orders")).isFalse();
        assertThat(OrderNumbers.isValid(null)).isFalse();
    }
}
