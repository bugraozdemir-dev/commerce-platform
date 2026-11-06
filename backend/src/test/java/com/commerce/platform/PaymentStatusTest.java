package com.commerce.platform;

import com.commerce.platform.payments.domain.PaymentStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentStatusTest {

    @Test
    void theNormalFlowIsAllowed() {
        assertThat(PaymentStatus.INITIATED.canTransitionTo(PaymentStatus.PENDING)).isTrue();
        assertThat(PaymentStatus.PENDING.canTransitionTo(PaymentStatus.SUCCEEDED)).isTrue();
        assertThat(PaymentStatus.PENDING.canTransitionTo(PaymentStatus.FAILED)).isTrue();
        assertThat(PaymentStatus.PENDING.canTransitionTo(PaymentStatus.CANCELLED)).isTrue();
        // sağlayıcı yanıtı kaybolsa da webhook doğrudan sonuçlandırabilir
        assertThat(PaymentStatus.INITIATED.canTransitionTo(PaymentStatus.SUCCEEDED)).isTrue();
    }

    @Test
    void aLateProviderResultCanOverrideAFailureButNothingElse() {
        assertThat(PaymentStatus.FAILED.canTransitionTo(PaymentStatus.SUCCEEDED)).isTrue();
        assertThat(PaymentStatus.CANCELLED.canTransitionTo(PaymentStatus.SUCCEEDED)).isTrue();
        assertThat(PaymentStatus.FAILED.canTransitionTo(PaymentStatus.PENDING)).isFalse();
        assertThat(PaymentStatus.SUCCEEDED.canTransitionTo(PaymentStatus.FAILED)).isFalse();
        assertThat(PaymentStatus.SUCCEEDED.canTransitionTo(PaymentStatus.PENDING)).isFalse();
    }

    @Test
    void refundStatesFormTheirOwnPath() {
        assertThat(PaymentStatus.SUCCEEDED.canTransitionTo(PaymentStatus.REFUND_PENDING)).isTrue();
        assertThat(PaymentStatus.REFUND_PENDING.canTransitionTo(PaymentStatus.PARTIALLY_REFUNDED)).isTrue();
        assertThat(PaymentStatus.REFUND_PENDING.canTransitionTo(PaymentStatus.REFUNDED)).isTrue();
        assertThat(PaymentStatus.REFUND_PENDING.canTransitionTo(PaymentStatus.SUCCEEDED)).isTrue(); // iade başarısız
        assertThat(PaymentStatus.PARTIALLY_REFUNDED.canTransitionTo(PaymentStatus.REFUNDED)).isTrue();
        assertThat(PaymentStatus.REFUNDED.canTransitionTo(PaymentStatus.SUCCEEDED)).isFalse();
        assertThat(PaymentStatus.INITIATED.canTransitionTo(PaymentStatus.REFUNDED)).isFalse();
    }

    @Test
    void onlyInitiatedAndPendingCountAsActive() {
        for (PaymentStatus s : PaymentStatus.values()) {
            assertThat(s.isActive()).as(s.name()).isEqualTo(s == PaymentStatus.INITIATED || s == PaymentStatus.PENDING);
        }
    }
}
