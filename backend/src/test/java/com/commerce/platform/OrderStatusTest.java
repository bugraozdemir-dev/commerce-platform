package com.commerce.platform;

import com.commerce.platform.orders.domain.OrderStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OrderStatusTest {

    @Test
    void theHappyPathIsAllowed() {
        assertThat(OrderStatus.PENDING_PAYMENT.canTransitionTo(OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStatus.CONFIRMED.canTransitionTo(OrderStatus.PROCESSING)).isTrue();
        assertThat(OrderStatus.PROCESSING.canTransitionTo(OrderStatus.PARTIALLY_FULFILLED)).isTrue();
        assertThat(OrderStatus.PROCESSING.canTransitionTo(OrderStatus.FULFILLED)).isTrue();
        assertThat(OrderStatus.PARTIALLY_FULFILLED.canTransitionTo(OrderStatus.FULFILLED)).isTrue();
        assertThat(OrderStatus.FULFILLED.canTransitionTo(OrderStatus.COMPLETED)).isTrue();
    }

    @Test
    void unpaidOrdersCanBeCancelledButCannotSkipAhead() {
        assertThat(OrderStatus.PENDING_PAYMENT.canTransitionTo(OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStatus.PENDING_PAYMENT.canTransitionTo(OrderStatus.PROCESSING)).isFalse();
        assertThat(OrderStatus.PENDING_PAYMENT.canTransitionTo(OrderStatus.FULFILLED)).isFalse();
        assertThat(OrderStatus.CONFIRMED.canTransitionTo(OrderStatus.COMPLETED)).isFalse();
    }

    @Test
    void shippedGoodsCannotBeCancelledWholesale() {
        assertThat(OrderStatus.PARTIALLY_FULFILLED.canTransitionTo(OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStatus.FULFILLED.canTransitionTo(OrderStatus.CANCELLED)).isFalse();
    }

    @Test
    void terminalStatesGoNowhere() {
        for (OrderStatus terminal : new OrderStatus[] {OrderStatus.CANCELLED, OrderStatus.COMPLETED}) {
            assertThat(terminal.isTerminal()).isTrue();
            for (OrderStatus next : OrderStatus.values()) {
                assertThat(terminal.canTransitionTo(next)).as(terminal + " -> " + next).isFalse();
            }
        }
        assertThat(OrderStatus.PENDING_PAYMENT.isTerminal()).isFalse();
    }

    @Test
    void preparationCanBeRolledBackBeforeAnythingShips() {
        assertThat(OrderStatus.PROCESSING.canTransitionTo(OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStatus.PARTIALLY_FULFILLED.canTransitionTo(OrderStatus.CONFIRMED)).isFalse();
        assertThat(OrderStatus.FULFILLED.canTransitionTo(OrderStatus.PROCESSING)).isFalse();
    }
}
