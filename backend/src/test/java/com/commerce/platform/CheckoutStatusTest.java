package com.commerce.platform;

import com.commerce.platform.checkout.domain.CheckoutStatus;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.assertj.core.api.Assertions.assertThat;

class CheckoutStatusTest {

    @Test
    void allowedTransitionsAreExplicit() {
        assertThat(CheckoutStatus.QUOTED.canTransitionTo(CheckoutStatus.PROCESSING)).isTrue();
        assertThat(CheckoutStatus.QUOTED.canTransitionTo(CheckoutStatus.EXPIRED)).isTrue();
        assertThat(CheckoutStatus.PROCESSING.canTransitionTo(CheckoutStatus.ACTION_REQUIRED)).isTrue();
        assertThat(CheckoutStatus.PROCESSING.canTransitionTo(CheckoutStatus.COMPLETED)).isTrue();
        assertThat(CheckoutStatus.PROCESSING.canTransitionTo(CheckoutStatus.FAILED)).isTrue();
        assertThat(CheckoutStatus.ACTION_REQUIRED.canTransitionTo(CheckoutStatus.PROCESSING)).isTrue();
    }

    @Test
    void forbiddenTransitionsAreRejected() {
        assertThat(CheckoutStatus.QUOTED.canTransitionTo(CheckoutStatus.COMPLETED)).isFalse();
        assertThat(CheckoutStatus.QUOTED.canTransitionTo(CheckoutStatus.FAILED)).isFalse();
        assertThat(CheckoutStatus.PROCESSING.canTransitionTo(CheckoutStatus.QUOTED)).isFalse();
        assertThat(CheckoutStatus.PROCESSING.canTransitionTo(CheckoutStatus.EXPIRED)).isFalse();
    }

    @Test
    void terminalStatesGoNowhere() {
        for (CheckoutStatus terminal : EnumSet.of(CheckoutStatus.COMPLETED, CheckoutStatus.FAILED, CheckoutStatus.EXPIRED)) {
            assertThat(terminal.isTerminal()).isTrue();
            for (CheckoutStatus next : CheckoutStatus.values()) {
                assertThat(terminal.canTransitionTo(next)).as(terminal + " -> " + next).isFalse();
            }
        }
        assertThat(CheckoutStatus.QUOTED.isTerminal()).isFalse();
    }
}
