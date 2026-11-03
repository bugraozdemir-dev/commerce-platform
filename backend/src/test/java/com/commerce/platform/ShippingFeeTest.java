package com.commerce.platform;

import com.commerce.platform.fulfillment.ShippingQuotes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ShippingFeeTest {

    @Test
    void belowThresholdPaysBaseFee() {
        assertThat(ShippingQuotes.feeFor(5990, 50000L, 49999)).isEqualTo(5990);
        assertThat(ShippingQuotes.feeFor(5990, 50000L, 0)).isEqualTo(5990);
    }

    @Test
    void atOrAboveThresholdIsFree() {
        assertThat(ShippingQuotes.feeFor(5990, 50000L, 50000)).isZero();
        assertThat(ShippingQuotes.feeFor(5990, 50000L, 120000)).isZero();
    }

    @Test
    void noThresholdMeansNeverFree() {
        assertThat(ShippingQuotes.feeFor(5990, null, 10_000_000)).isEqualTo(5990);
    }
}
