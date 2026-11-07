package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider.RefundBehavior;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class AdminOrderIT extends PaymentFlowSupport {

    private static final String URL = "/api/v1/admin/orders";

    AdminPrincipal owner;

    @BeforeEach
    void setUp() {
        owner = admin(AdminRole.OWNER);
    }

    @Test
    void theListFiltersByStatusAndSearchesNumbersAndEmailsLiterally() throws Exception {
        Order unpaid = placeOrder(10000, 1);
        Order paid = paidOrder(10000, 1);

        mvc.perform(get(URL).param("status", "CONFIRMED").param("q", paid.number()).with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].orderNumber").value(paid.number()))
            .andExpect(jsonPath("$.items[0].status").value("CONFIRMED"))
            .andExpect(jsonPath("$.items[0].registered").value(false))
            .andExpect(jsonPath("$.items[0].itemCount").value(1));
        mvc.perform(get(URL).param("status", "CONFIRMED").param("q", unpaid.number()).with(user(owner)))
            .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(URL).param("status", "PENDING_PAYMENT").param("q", unpaid.number()).with(user(owner)))
            .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(URL).param("q", unpaid.number().toLowerCase()).with(user(owner))).andExpect(jsonPath("$.totalElements").value(1));

        mvc.perform(get(URL).param("q", "MISAFIR@example").with(user(owner))).andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(2)));
        mvc.perform(get(URL).param("q", "misafir@example.com").param("size", "1").with(user(owner)))
            .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages", greaterThanOrEqualTo(2)));
        mvc.perform(get(URL).param("q", "%").with(user(owner))).andExpect(jsonPath("$.totalElements").value(0)); // özel karakter kaçırılır
        mvc.perform(get(URL).param("q", "_").with(user(owner))).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(URL).param("status", "BOZUK").with(user(owner))).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_STATUS"));
    }

    @Test
    void theDetailCarriesTheSnapshotItemIdsHistoryAndConsent() throws Exception {
        Order o = paidOrder(19990, 2);
        UUID item = orderItemId(o.id());

        mvc.perform(get(URL + "/" + o.number()).with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.orderNumber").value(o.number()))
            .andExpect(jsonPath("$.status").value("CONFIRMED"))
            .andExpect(jsonPath("$.contactEmail").value("misafir@example.com"))
            .andExpect(jsonPath("$.items[0].id").value(item.toString()))
            .andExpect(jsonPath("$.items[0].quantity").value(2))
            .andExpect(jsonPath("$.items[0].lineTotalMinor").value(39980))
            .andExpect(jsonPath("$.totals.totalMinor").value(o.total()))
            .andExpect(jsonPath("$.shipping.carrierCode").value("ARAS"))
            .andExpect(jsonPath("$.shippingAddress.recipientName").value("Ayşe Yılmaz"))
            .andExpect(jsonPath("$.history.length()").value(2))
            .andExpect(jsonPath("$.history[0].toStatus").value("PENDING_PAYMENT"))
            .andExpect(jsonPath("$.history[1].toStatus").value("CONFIRMED"))
            .andExpect(jsonPath("$.history[1].reason").value("PAYMENT_SUCCEEDED"))
            .andExpect(jsonPath("$.history[1].actorType").value("SYSTEM"))
            .andExpect(jsonPath("$.consent.distanceSalesVersion").value("draft-1"))
            .andExpect(jsonPath("$.consent.acceptedAt").exists());
    }

    @Test
    void aCancelledOrderShowsTheCancelReasonAndTheAdminInTheHistory() throws Exception {
        Order o = paidOrder(10000, 1);
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        cancelAndRefund(owner, o.number(), key()).andExpect(status().isCreated());

        mvc.perform(get(URL + "/" + o.number()).with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.cancelReason").value("ADMIN"))
            .andExpect(jsonPath("$.history[2].toStatus").value("CANCELLED"))
            .andExpect(jsonPath("$.history[2].actorType").value("ADMIN"))
            .andExpect(jsonPath("$.history[2].actorId").value(owner.getId().toString()));
    }

    @Test
    void unknownOrMalformedNumbersAre404() throws Exception {
        mvc.perform(get(URL + "/SP-2026-9999999").with(user(owner))).andExpect(status().isNotFound());
        mvc.perform(get(URL + "/abc").with(user(owner))).andExpect(status().isNotFound());
    }

    @Test
    void supportMayReadOrdersButNotPaymentsAndOtherRolesNothing() throws Exception {
        Order o = paidOrder(10000, 1);
        mvc.perform(get(URL + "/" + o.number()).with(user(admin(AdminRole.SUPPORT)))).andExpect(status().isOk());
        mvc.perform(get(URL).with(user(admin(AdminRole.ORDER_MANAGER)))).andExpect(status().isOk());
        mvc.perform(get(URL).with(user(admin(AdminRole.CATALOG_MANAGER)))).andExpect(status().isForbidden());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL + "/" + o.number() + "/payments").with(user(admin(AdminRole.SUPPORT)))).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/" + o.number() + "/refunds").with(user(admin(AdminRole.SUPPORT)))).andExpect(status().isForbidden());
    }

    @Test
    void thePaymentsOfAnOrderAreListedWithRefundAmounts() throws Exception {
        Order o = paidOrder(10000, 2);
        mvc.perform(get(URL + "/" + o.number() + "/payments").with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].status").value("SUCCEEDED"))
            .andExpect(jsonPath("$[0].amountMinor").value(o.total()))
            .andExpect(jsonPath("$[0].refundedMinor").value(0))
            .andExpect(jsonPath("$[0].needsReview").value(false))
            .andExpect(jsonPath("$[0].provider").value("sandbox"));
        mvc.perform(get(URL + "/SP-2026-9999999/payments").with(user(owner))).andExpect(status().isNotFound());
        assertThat(paymentOf(o.id())).isNotNull();
    }

    @Test
    void warehousesAreReadableByTheOrderManagerForRestocking() throws Exception {
        mvc.perform(get("/api/v1/admin/inventory/warehouses").with(user(admin(AdminRole.ORDER_MANAGER)))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/inventory/warehouses").with(user(admin(AdminRole.SUPPORT)))).andExpect(status().isForbidden());
    }
}
