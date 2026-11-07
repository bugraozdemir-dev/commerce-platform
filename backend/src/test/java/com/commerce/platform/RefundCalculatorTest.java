package com.commerce.platform;

import com.commerce.platform.payments.application.RefundCalculator;
import com.commerce.platform.payments.application.RefundCalculator.ItemState;
import com.commerce.platform.payments.application.RefundCalculator.Line;
import com.commerce.platform.payments.application.RefundCalculator.Request;
import com.commerce.platform.shared.ApiException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RefundCalculatorTest {

    private final UUID item = UUID.randomUUID();

    private long refund(long lineTotal, int quantity, int alreadyRefunded, int now) {
        List<Line> lines = RefundCalculator.compute(List.of(new ItemState(item, quantity, lineTotal, alreadyRefunded)), List.of(new Request(item, now)));
        return lines.get(0).amountMinor();
    }

    @Test
    void anUndiscountedLineRefundsItsUnitPriceExactly() {
        assertThat(refund(30000, 3, 0, 1)).isEqualTo(10000);
        assertThat(refund(30000, 3, 0, 3)).isEqualTo(30000);
    }

    @Test
    void partialRefundsOfADiscountedLineAlwaysSumToTheLineTotal() {
        long lineTotal = 10000; // 3 adet, indirim sonrası bölünemeyen tutar
        long first = refund(lineTotal, 3, 0, 1);
        long second = refund(lineTotal, 3, 1, 1);
        long third = refund(lineTotal, 3, 2, 1);
        assertThat(first).isEqualTo(3333);
        assertThat(second).isEqualTo(3333);
        assertThat(third).isEqualTo(3334);
        assertThat(first + second + third).isEqualTo(lineTotal);
    }

    @Test
    void anyPartitionOfTheQuantitySumsToTheLineTotal() {
        long lineTotal = 99999;
        int quantity = 7;
        for (int firstBatch = 1; firstBatch < quantity; firstBatch++) {
            long a = refund(lineTotal, quantity, 0, firstBatch);
            long b = refund(lineTotal, quantity, firstBatch, quantity - firstBatch);
            assertThat(a + b).as("ilk parti " + firstBatch).isEqualTo(lineTotal);
        }
    }

    @Test
    void aFreeLineRefundsNothing() {
        assertThat(refund(0, 2, 0, 2)).isZero();
    }

    @Test
    void quantitiesBeyondTheRemainderAreRejected() {
        assertThatThrownBy(() -> refund(10000, 3, 2, 2)).isInstanceOf(ApiException.class)
            .extracting(e -> ((ApiException) e).code()).isEqualTo("REFUND_QUANTITY_EXCEEDED");
        assertThatThrownBy(() -> refund(10000, 3, 3, 1)).isInstanceOf(ApiException.class);
    }

    @Test
    void unknownAndDuplicateLinesAreRejected() {
        List<ItemState> states = List.of(new ItemState(item, 3, 10000, 0));
        assertThatThrownBy(() -> RefundCalculator.compute(states, List.of(new Request(UUID.randomUUID(), 1)))).isInstanceOf(ApiException.class)
            .extracting(e -> ((ApiException) e).code()).isEqualTo("REFUND_LINE_UNKNOWN");
        assertThatThrownBy(() -> RefundCalculator.compute(states, List.of(new Request(item, 1), new Request(item, 1)))).isInstanceOf(ApiException.class)
            .extracting(e -> ((ApiException) e).code()).isEqualTo("DUPLICATE_REFUND_LINE");
    }
}
