package com.commerce.platform;

import com.commerce.platform.pricing.TaxMath;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class TaxMathTest {

    @Test
    void extractsIncludedTaxWithHalfUpRounding() {
        assertThat(TaxMath.netFromGross(19990, new BigDecimal("20"))).isEqualTo(16658);   // 16658.33 -> 16658
        assertThat(TaxMath.taxIncluded(19990, new BigDecimal("20"))).isEqualTo(3332);
        assertThat(TaxMath.taxIncluded(39980, new BigDecimal("20.00"))).isEqualTo(6663);  // net 33316.67 -> 33317
        assertThat(TaxMath.taxIncluded(5990, new BigDecimal("20"))).isEqualTo(998);       // net 4991.67 -> 4992
        assertThat(TaxMath.taxIncluded(11000, new BigDecimal("10"))).isEqualTo(1000);
    }

    @Test
    void roundsExactHalvesUp() {
        assertThat(TaxMath.netFromGross(3, new BigDecimal("100"))).isEqualTo(2); // 1.5 -> 2
        assertThat(TaxMath.taxIncluded(3, new BigDecimal("100"))).isEqualTo(1);
    }

    @Test
    void zeroRateAndZeroAmountHaveNoTax() {
        assertThat(TaxMath.taxIncluded(12345, BigDecimal.ZERO)).isZero();
        assertThat(TaxMath.taxIncluded(0, new BigDecimal("20"))).isZero();
    }
}
