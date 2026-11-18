package com.commerce.platform;

import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.maintenance.MaintenanceService;
import com.commerce.platform.maintenance.OpsMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class MaintenanceIT extends PaymentFlowSupport {

    @Autowired MaintenanceService maintenance;
    @Autowired OpsMetrics metrics;
    @Autowired MeterRegistry registry;

    private static String hex64() {
        return (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private UUID guestCart(String expiresAtExpression) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into carts (id, guest_key_hash, status, expires_at) values (?, ?, 'ACTIVE', " + expiresAtExpression + ")", id, hex64());
        return id;
    }

    private void outbox(String status, String processedExpression, String createdExpression) {
        jdbc.update("insert into outbox_events (id, event_type, payload, status, processed_at, created_at) values (?, 'EMAIL', '{}'::jsonb, ?, "
            + processedExpression + ", " + createdExpression + ")", UUID.randomUUID(), status);
    }

    @Test
    void expiredGuestCartsAreRemovedWithTheirItemsButActiveAndCustomerCartsStay() throws Exception {
        UUID variant = variant(10, 1000);
        UUID old = guestCart("now() - interval '3 days'");
        UUID fresh = guestCart("now() + interval '10 days'");
        UUID justExpired = guestCart("now() - interval '2 hours'"); // 1 günlük toleransın içinde
        for (UUID cart : new UUID[] {old, fresh}) {
            jdbc.update("insert into cart_items (id, cart_id, variant_id, quantity) values (?, ?, ?, 1)", UUID.randomUUID(), cart, variant);
        }

        Map<String, Integer> result = maintenance.runAll();

        assertThat(result.get("guest_carts")).isGreaterThanOrEqualTo(1);
        assertThat(count("select count(*) from carts where id = ?", old)).isZero();
        assertThat(count("select count(*) from cart_items where cart_id = ?", old)).isZero();   // zincirleme silindi
        assertThat(count("select count(*) from carts where id = ?", fresh)).isEqualTo(1);
        assertThat(count("select count(*) from cart_items where cart_id = ?", fresh)).isEqualTo(1);
        assertThat(count("select count(*) from carts where id = ?", justExpired)).isEqualTo(1);
    }

    @Test
    void sentAndDeadEmailsAreKeptForDifferentPeriodsAndPendingOnesAreNeverTouched() {
        outbox("SENT", "now() - interval '40 days'", "now() - interval '40 days'");
        outbox("SENT", "now() - interval '5 days'", "now() - interval '5 days'");
        outbox("DEAD", "null", "now() - interval '40 days'");   // pes edilmiş ama 90 günden genç: inceleme için saklanır
        outbox("DEAD", "null", "now() - interval '100 days'");
        outbox("PENDING", "null", "now() - interval '200 days'");
        int sentBefore = count("select count(*) from outbox_events where status = 'SENT'");
        int pendingBefore = count("select count(*) from outbox_events where status = 'PENDING'");
        int deadBefore = count("select count(*) from outbox_events where status = 'DEAD'");

        maintenance.runAll();

        assertThat(count("select count(*) from outbox_events where status = 'SENT'")).isEqualTo(sentBefore - count0(sentBefore, 1));
        assertThat(count("select count(*) from outbox_events where status = 'PENDING'")).isEqualTo(pendingBefore); // hiç silinmez
        assertThat(count("select count(*) from outbox_events where status = 'DEAD' and created_at < now() - interval '90 days'")).isZero();
        assertThat(count("select count(*) from outbox_events where status = 'DEAD'")).isLessThanOrEqualTo(deadBefore);
        assertThat(count("select count(*) from outbox_events where status = 'SENT' and created_at < now() - interval '30 days'")).isZero();
        assertThat(count("select count(*) from outbox_events where status = 'SENT' and created_at >= now() - interval '30 days'")).isGreaterThanOrEqualTo(1);
    }

    private static int count0(int before, int atLeastGone) {
        return atLeastGone; // yalnızca bu testin eklediği eski SENT kaydı silinmiş olmalı; diğer testlerin kalıntıları da silinmiş olabilir
    }

    @Test
    void usedAndExpiredTokensGoButLiveOnesStay() throws Exception {
        String email = "mt-" + UUID.randomUUID() + "@example.com";
        mvc.perform(post("/api/v1/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
            {"email":"%s","password":"uzun-bir-parola-123","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"draft-1","marketingConsent":false}""".formatted(email))).andExpect(status().isCreated());
        UUID customer = jdbc.queryForObject("select id from customers where email = ?", UUID.class, email);
        assertThat(count("select count(*) from customer_tokens where customer_id = ?", customer)).isEqualTo(1);

        maintenance.runAll();
        assertThat(count("select count(*) from customer_tokens where customer_id = ?", customer)).isEqualTo(1); // taze token kalır

        jdbc.update("update customer_tokens set expires_at = now() - interval '10 days' where customer_id = ?", customer);
        maintenance.runAll();
        assertThat(count("select count(*) from customer_tokens where customer_id = ?", customer)).isZero();

        AdminUser admin = adminUsers.save(new AdminUser("mt-" + UUID.randomUUID() + "@example.com", encoder.encode("not-used-password-1"), AdminRole.SUPPORT));
        jdbc.update("insert into admin_tokens (id, admin_user_id, purpose, token_hash, expires_at, consumed_at) values (?, ?, 'INVITE', ?, now() + interval '1 day', now() - interval '10 days')",
            UUID.randomUUID(), admin.getId(), hex64());
        jdbc.update("insert into admin_tokens (id, admin_user_id, purpose, token_hash, expires_at) values (?, ?, 'RESET', ?, now() + interval '1 hour')",
            UUID.randomUUID(), admin.getId(), hex64());
        maintenance.runAll();
        assertThat(count("select count(*) from admin_tokens where admin_user_id = ?", admin.getId())).isEqualTo(1); // yalnızca canlı olan kalır
        assertThat(count("select count(*) from admin_tokens where admin_user_id = ? and purpose = 'RESET'", admin.getId())).isEqualTo(1);
    }

    @Test
    void onlyCheckoutSessionsWithoutAnOrderAreRemoved() throws Exception {
        Order withOrder = placeOrder(10000, 1);
        jdbc.update("update checkout_sessions set created_at = now() - interval '60 days' where id = (select checkout_session_id from orders where id = ?)", withOrder.id());

        UUID orphanOld = UUID.randomUUID();
        UUID orphanFresh = UUID.randomUUID();
        for (UUID id : new UUID[] {orphanOld, orphanFresh}) {
            jdbc.update("""
                insert into checkout_sessions (id, guest_key_hash, status, contact_email, shipping_address, billing_address, shipping_method_code,
                    quote, quote_hash, total_minor, currency, expires_at, created_at)
                values (?, ?, 'EXPIRED', 'x@example.com', '{}'::jsonb, '{}'::jsonb, 'ARAS_STD', '{}'::jsonb, ?, 1000, 'TRY', now() - interval '1 day',
                        case when ? then now() - interval '60 days' else now() - interval '2 days' end)""",
                id, hex64(), hex64(), id.equals(orphanOld));
        }

        maintenance.runAll();

        assertThat(count("select count(*) from checkout_sessions where id = ?", orphanOld)).isZero();
        assertThat(count("select count(*) from checkout_sessions where id = ?", orphanFresh)).isEqualTo(1);
        assertThat(count("select count(*) from checkout_sessions where id = (select checkout_session_id from orders where id = ?)", withOrder.id())).isEqualTo(1);
        assertThat(count("select count(*) from orders where id = ?", withOrder.id())).isEqualTo(1);
    }

    @Test
    void closedReservationsAreRemovedAfterTheRetentionAndCommittedOnesNever() throws Exception {
        Order o = placeOrder(10000, 1);
        UUID item = jdbc.queryForObject("select id from inventory_items where variant_id = (select variant_id from order_items where order_id = ? limit 1) and warehouse_id = ?",
            UUID.class, o.id(), warehouseId);
        UUID oldReleased = UUID.randomUUID();
        UUID oldCommitted = UUID.randomUUID();
        jdbc.update("insert into stock_reservations (id, reference_id, inventory_item_id, quantity, status, closed_at, created_at) "
            + "values (?, ?, ?, 1, 'RELEASED', now() - interval '100 days', now() - interval '100 days')", oldReleased, UUID.randomUUID(), item);
        jdbc.update("insert into stock_reservations (id, reference_id, inventory_item_id, quantity, status, created_at) "
            + "values (?, ?, ?, 1, 'COMMITTED', now() - interval '100 days')", oldCommitted, UUID.randomUUID(), item);

        maintenance.runAll();

        assertThat(count("select count(*) from stock_reservations where id = ?", oldReleased)).isZero();
        assertThat(count("select count(*) from stock_reservations where id = ?", oldCommitted)).isEqualTo(1);
        assertThat(count("select count(*) from stock_reservations where reference_id = ?", o.id())).isGreaterThanOrEqualTo(1); // açık rezervasyon
    }

    @Test
    void runningTwiceIsHarmlessAndLargeBacklogsAreDrainedInBatches() {
        for (int i = 0; i < 1500; i++) {
            guestCart("now() - interval '5 days'");
        }
        Map<String, Integer> first = maintenance.runAll();
        assertThat(first.get("guest_carts")).isGreaterThanOrEqualTo(1500);
        assertThat(count("select count(*) from carts where customer_id is null and expires_at < now() - interval '1 day'")).isZero();
        assertThat(maintenance.runAll().get("guest_carts")).isZero();
    }

    private double gauge(String name) {
        return registry.get(name).gauge().value();
    }

    @Test
    void opsMetricsReflectDeadEmailsReviewsAndStaleOpenPayments() throws Exception {
        metrics.refreshNow();
        double deadBefore = gauge("commerce.outbox.dead");
        double reviewBefore = gauge("commerce.payments.needs.review");
        double staleBefore = gauge("commerce.payments.stale.open");

        outbox("DEAD", "null", "now()");
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());                       // PENDING ödeme
        jdbc.update("update payments set created_at = now() - interval '2 hours', needs_review = true, review_reason = 'STALE_PENDING' where order_id = ?", o.id());
        jdbc.update("insert into outbox_events (id, event_type, payload, status, next_attempt_at) values (?, 'EMAIL', '{}'::jsonb, 'PENDING', now() - interval '10 minutes')", UUID.randomUUID());

        metrics.refreshNow();

        assertThat(gauge("commerce.outbox.dead")).isEqualTo(deadBefore + 1);
        assertThat(gauge("commerce.payments.needs.review")).isEqualTo(reviewBefore + 1);
        assertThat(gauge("commerce.payments.stale.open")).isEqualTo(staleBefore + 1);
        assertThat(gauge("commerce.outbox.overdue.seconds")).isGreaterThanOrEqualTo(590);
        assertThat(gauge("commerce.refunds.stale.open")).isGreaterThanOrEqualTo(0);
    }
}
