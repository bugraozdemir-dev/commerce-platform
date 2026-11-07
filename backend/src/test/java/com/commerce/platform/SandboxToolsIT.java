package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider.Behavior;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class SandboxToolsIT extends PaymentFlowSupport {

    private static final String TOOLS = "/api/v1/admin/sandbox";

    AdminPrincipal owner;

    @BeforeEach
    void setUp() {
        owner = admin(AdminRole.OWNER);
    }

    private ResultActions tool(String path, String json) throws Exception {
        return mvc.perform(post(TOOLS + path).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private UUID refundIdFrom(ResultActions r) throws Exception {
        return UUID.fromString(body(r.andReturn()).get("id").asText());
    }

    @Test
    void theOverviewListsRecentPaymentsAndTheNextBehaviours() throws Exception {
        Order o = paidOrder(10000, 2);
        sandbox.behaveNext(Behavior.REJECT);

        mvc.perform(get(TOOLS + "/overview").with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.paymentBehavior").value("REJECT"))
            .andExpect(jsonPath("$.refundBehavior").value("NORMAL"))
            .andExpect(jsonPath("$.paymentCount", greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.payments[?(@.orderNumber=='" + o.number() + "')].status").value("SUCCEEDED"))
            .andExpect(jsonPath("$.payments[?(@.orderNumber=='" + o.number() + "')].amountMinor").value((int) o.total()));
    }

    @Test
    void theBehaviourAppliesToExactlyTheNextCreateCall() throws Exception {
        Order o = placeOrder(10000, 1);
        mvc.perform(put(TOOLS + "/behavior").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"payment\":\"REJECT\"}")).andExpect(status().isNoContent());

        pay(o, key()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("FAILED"));
        pay(o, key()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING")); // davranış tek seferlikti

        mvc.perform(put(TOOLS + "/behavior").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"payment\":\"YOK_BOYLE_BIR_DAVRANIS\"}")).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void aRefundBehaviourCanCompleteTheRefundInstantly() throws Exception {
        Order o = paidOrder(10000, 2);
        mvc.perform(put(TOOLS + "/behavior").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"refund\":\"INSTANT\"}")).andExpect(status().isNoContent());
        refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));
    }

    @Test
    void aSentEventGoesThroughTheRealWebhookPathIncludingDuplicatesAndMismatches() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        String eventId = "evt-test-" + UUID.randomUUID();

        tool("/payments/" + paymentId + "/events", "{\"type\":\"SUCCEEDED\",\"eventId\":\"" + eventId + "\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.result").value("APPLIED")).andExpect(jsonPath("$.eventId").value(eventId));
        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
        tool("/payments/" + paymentId + "/events", "{\"type\":\"SUCCEEDED\",\"eventId\":\"" + eventId + "\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.result").value("DUPLICATE"));

        Order second = placeOrder(10000, 1);
        pay(second, key()).andExpect(status().isCreated());
        UUID secondPayment = paymentOf(second.id());
        tool("/payments/" + secondPayment + "/events", "{\"type\":\"SUCCEEDED\",\"amountMinor\":" + (second.total() - 1) + "}")
            .andExpect(status().isOk()).andExpect(jsonPath("$.result").value("IGNORED"));
        assertThat(paymentStatus(secondPayment)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("select review_reason from payments where id = ?", String.class, secondPayment)).isEqualTo("AMOUNT_MISMATCH");
    }

    @Test
    void eventTypesAreCheckedPerKindAndUnknownIdsAre404() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        tool("/payments/" + paymentOf(o.id()) + "/events", "{\"type\":\"REFUND_SUCCEEDED\"}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_EVENT_TYPE"));
        tool("/refunds/" + UUID.randomUUID() + "/events", "{\"type\":\"REFUND_SUCCEEDED\"}").andExpect(status().isNotFound());
        tool("/payments/" + UUID.randomUUID() + "/events", "{\"type\":\"SUCCEEDED\"}").andExpect(status().isNotFound());
        tool("/payments/" + paymentOf(o.id()) + "/events", "{\"type\":\"SUCCEEDED\",\"amountMinor\":0}").andExpect(status().isBadRequest());
    }

    @Test
    void aRefundEventCompletesAPendingRefund() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID refundId = refundIdFrom(refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andExpect(status().isCreated()));
        assertThat(refundStatus(refundId)).isEqualTo("PENDING");

        tool("/refunds/" + refundId + "/events", "{\"type\":\"REFUND_SUCCEEDED\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.result").value("APPLIED"));
        assertThat(refundStatus(refundId)).isEqualTo("SUCCEEDED");
    }

    @Test
    void remoteStatusAgeAndTheReconcileJobResolveALostPayment() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());

        tool("/payments/" + paymentId + "/remote-status", "{\"status\":\"SUCCEEDED\"}").andExpect(status().isNoContent());
        tool("/payments/" + paymentId + "/age", "{}").andExpect(status().isNoContent());
        tool("/jobs/reconcile", "{}").andExpect(status().isOk()).andExpect(jsonPath("$.payments", greaterThanOrEqualTo(1)));

        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
        tool("/payments/" + UUID.randomUUID() + "/remote-status", "{\"status\":\"SUCCEEDED\"}").andExpect(status().isNotFound());
    }

    @Test
    void closingTheWindowAndRunningTheExpiryJobCancelsAnUnpaidOrder() throws Exception {
        Order unpaid = placeOrder(10000, 1);
        Order paid = paidOrder(10000, 1);

        tool("/orders/" + paid.number() + "/expire-window", "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_APPLICABLE"));
        tool("/orders/" + unpaid.number() + "/expire-window", "{}").andExpect(status().isNoContent());
        tool("/jobs/expire", "{}").andExpect(status().isOk()).andExpect(jsonPath("$.ordersCancelled", greaterThanOrEqualTo(1)));

        assertThat(orderStatus(unpaid.id())).isEqualTo("CANCELLED");
        assertThat(orderStatus(paid.id())).isEqualTo("CONFIRMED");
    }

    @Test
    void onlyTheOwnerMayUseTheToolsAndWritesNeedCsrf() throws Exception {
        for (AdminRole role : new AdminRole[] {AdminRole.ORDER_MANAGER, AdminRole.SUPPORT, AdminRole.CATALOG_MANAGER}) {
            mvc.perform(get(TOOLS + "/overview").with(user(admin(role)))).andExpect(status().isForbidden());
        }
        mvc.perform(get(TOOLS + "/overview")).andExpect(status().isUnauthorized());
        mvc.perform(post(TOOLS + "/jobs/expire").with(user(owner)).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        MvcResult r = mvc.perform(get(TOOLS + "/overview").with(user(owner))).andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
    }
}
