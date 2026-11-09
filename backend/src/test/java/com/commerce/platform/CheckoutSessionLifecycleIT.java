package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.orders.application.OrderService;
import com.commerce.platform.payments.domain.PaymentProvider.EventType;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider.RefundBehavior;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class CheckoutSessionLifecycleIT extends PaymentFlowSupport {

    @Autowired OrderService orderService;

    private String sessionStatus(UUID orderId) {
        return jdbc.queryForObject("select s.status from checkout_sessions s join orders o on o.checkout_session_id = s.id where o.id = ?",
            String.class, orderId);
    }

    private void cancelAsGuest(Order o) throws Exception {
        mvc.perform(post("/api/v1/orders/cancel").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"orderNumber\":\"" + o.number() + "\",\"token\":\"" + o.token() + "\"}")).andExpect(status().isOk());
    }

    @Test
    void anUnpaidOrderLeavesTheSessionProcessing() throws Exception {
        Order o = placeOrder(10000, 1);
        assertThat(sessionStatus(o.id())).isEqualTo("PROCESSING");
    }

    @Test
    void aSuccessfulPaymentCompletesTheSession() throws Exception {
        Order o = paidOrder(10000, 1);
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
        assertThat(sessionStatus(o.id())).isEqualTo("COMPLETED");
    }

    @Test
    void aFailedPaymentAttemptDoesNotCloseTheSessionBecauseTheCustomerCanRetry() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        hook(paymentEvent(evt(), EventType.FAILED, paymentOf(o.id()), o.total())).andExpect(status().isOk());
        assertThat(sessionStatus(o.id())).isEqualTo("PROCESSING");
    }

    @Test
    void cancellingAnUnpaidOrderFailsTheSession() throws Exception {
        Order o = placeOrder(10000, 1);
        cancelAsGuest(o);
        assertThat(orderStatus(o.id())).isEqualTo("CANCELLED");
        assertThat(sessionStatus(o.id())).isEqualTo("FAILED");
        cancelAsGuest(o); // tekrar zararsız
        assertThat(sessionStatus(o.id())).isEqualTo("FAILED");
    }

    @Test
    void thePaymentTimeoutFailsTheSession() throws Exception {
        Order o = placeOrder(10000, 1);
        jdbc.update("update orders set reservation_expires_at = now() - interval '1 minute' where id = ?", o.id());
        orderService.autoCancelDue();
        assertThat(orderStatus(o.id())).isEqualTo("CANCELLED");
        assertThat(sessionStatus(o.id())).isEqualTo("FAILED");
    }

    @Test
    void cancellingAPaidOrderKeepsTheSessionCompleted() throws Exception {
        Order o = paidOrder(10000, 1);
        AdminPrincipal owner = admin(AdminRole.OWNER);
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        cancelAndRefund(owner, o.number(), key()).andExpect(status().isCreated());
        assertThat(orderStatus(o.id())).isEqualTo("CANCELLED");
        assertThat(sessionStatus(o.id())).isEqualTo("COMPLETED");
    }

    @Test
    void aLateSuccessAfterTheOrderWasCancelledDoesNotReopenTheSession() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        hook(paymentEvent(evt(), EventType.FAILED, paymentId, o.total())).andExpect(status().isOk());
        jdbc.update("update orders set reservation_expires_at = now() - interval '1 minute' where id = ?", o.id());
        jdbc.update("update stock_reservations set expires_at = now() - interval '1 minute' where reference_id = ?", o.id());
        orderService.autoCancelDue();
        assertThat(sessionStatus(o.id())).isEqualTo("FAILED");

        hook(paymentEvent(evt(), EventType.SUCCEEDED, paymentId, o.total())).andExpect(status().isOk());
        assertThat(sessionStatus(o.id())).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("select review_reason from payments where id = ?", String.class, paymentId)).isEqualTo("PAID_CANCELLED_ORDER");
    }
}
