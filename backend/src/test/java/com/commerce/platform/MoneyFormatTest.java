package com.commerce.platform;

import com.commerce.platform.shared.MoneyFormat;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MoneyFormatTest {

    @Test
    void formatsLiraAndKurusTheTurkishWay() {
        assertThat(MoneyFormat.formatMinor(19990, "TRY")).isEqualTo("199,90 TL");
        assertThat(MoneyFormat.formatMinor(5, "TRY")).isEqualTo("0,05 TL");
        assertThat(MoneyFormat.formatMinor(0, "TRY")).isEqualTo("0,00 TL");
        assertThat(MoneyFormat.formatMinor(123456789, "TRY")).isEqualTo("1.234.567,89 TL");
        assertThat(MoneyFormat.formatMinor(-150, "TRY")).isEqualTo("-1,50 TL");
        assertThat(MoneyFormat.formatMinor(1000, "EUR")).isEqualTo("10,00 EUR");
    }
}
