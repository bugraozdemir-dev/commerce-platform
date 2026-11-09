package com.commerce.platform.orders;

import com.commerce.platform.inventory.StockReservations;
import com.commerce.platform.notifications.EmailOutbox;
import com.commerce.platform.orders.application.OrderNumbers;
import com.commerce.platform.orders.application.OrderService;
import com.commerce.platform.orders.infrastructure.OrderStore;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.Hashing;
import com.commerce.platform.shared.MoneyFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Ödeme ve iade modüllerinin sipariş tarafı. Sipariş yalnızca bu sınıf üzerinden ödenmiş sayılır (ADR-0021). */
@Service
public class OrderPayments {

    public record PayableOrder(UUID id, String orderNumber, String status, long totalMinor, long shippingMinor, String currency,
                               String contactEmail, UUID customerId, Instant reservationExpiresAt) {}

    public record ItemRef(UUID id, UUID variantId, String sku, String productName, String variantName, int quantity, long lineTotalMinor) {}

    public enum ConfirmOutcome { CONFIRMED, ALREADY_CONFIRMED, ORDER_CANCELLED, RESERVATION_LOST }

    private final OrderStore store;
    private final StockReservations reservations;
    private final EmailOutbox emails;
    private final String storeName;
    private final OrderService orderService;
    private final ApplicationEventPublisher events;
    OrderPayments(OrderStore store, StockReservations reservations, EmailOutbox emails, OrderService orderService, ApplicationEventPublisher events,
                  @Value("${app.public.store-name}") String storeName) {
        this.store = store;
        this.reservations = reservations;
        this.emails = emails;
        this.storeName = storeName;
        this.orderService = orderService;
        this.events = events;
    }

    /** Yalnızca müşterinin KENDİ siparişi. */
    @Transactional(readOnly = true)
    public Optional<PayableOrder> forCustomer(UUID customerId, String number) {
        if (!OrderNumbers.isValid(number)) {
            return Optional.empty();
        }
        return store.findForCustomer(number, customerId).map(OrderPayments::toPayable);
    }

    /** Numara ve erişim anahtarı birlikte eşleşmeli. */
    @Transactional(readOnly = true)
    public Optional<PayableOrder> forGuest(String number, String token) {
        if (!OrderNumbers.isValid(number) || token == null || !token.matches("^[A-Za-z0-9_-]{43}$")) {
            return Optional.empty();
        }
        return store.findForGuest(number, Hashing.sha256Hex(token)).map(OrderPayments::toPayable);
    }

    /** Yönetici erişimi (numara ile). Yetki kontrolü çağıranındır. */
    @Transactional(readOnly = true)
    public Optional<PayableOrder> forAdmin(String number) {
        if (!OrderNumbers.isValid(number)) {
            return Optional.empty();
        }
        return store.findByNumber(number).map(OrderPayments::toPayable);
    }

    @Transactional(readOnly = true)
    public Optional<PayableOrder> byId(UUID id) {
        return store.findById(id).map(OrderPayments::toPayable);
    }

    @Transactional(readOnly = true)
    public List<ItemRef> items(UUID orderId) {
        return store.itemRefs(orderId).stream()
            .map(i -> new ItemRef(i.id(), i.variantId(), i.sku(), i.productName(), i.variantName(), i.quantity(), i.lineTotalMinor())).toList();
    }

    /** Ödeme denemesi başlarken: sipariş otomatik iptalden muaf olur ve rezervasyon süre dolumundan korunur (hold). */
    @Transactional
    public void startPayment(UUID orderId) {
        OrderStore.Row row = store.lockById(orderId).orElseThrow(() -> ApiException.notFound("Sipariş"));
        if (!"PENDING_PAYMENT".equals(row.status())) {
            throw ApiException.conflict("ORDER_NOT_PAYABLE", "Bu sipariş için ödeme alınamaz.");
        }
        store.markPaymentStarted(orderId);
        reservations.hold(orderId); // rezervasyon artık ACTIVE değilse 409 RESERVATION_NOT_ACTIVE ve her şey geri alınır
    }

    /** Ödeme denemesi başarısız/iptal olunca: bekleme kalkar, süre dolumu ve otomatik iptal yeniden işler. */
    @Transactional
    public void endPaymentAttempt(UUID orderId) {
        store.clearPaymentStarted(orderId);
        reservations.releaseHold(orderId);
    }

    /** Başarılı ödeme: PENDING_PAYMENT -> CONFIRMED, rezervasyon COMMITTED. Diğer durumlar sonuç olarak döner (istisna değil), çağıran needs_review işaretler. */
    @Transactional
    public ConfirmOutcome confirmPaid(UUID orderId) {
        OrderStore.Row row = store.lockById(orderId).orElseThrow(() -> ApiException.notFound("Sipariş"));
        if ("CANCELLED".equals(row.status())) {
            return ConfirmOutcome.ORDER_CANCELLED;
        }
        if (!"PENDING_PAYMENT".equals(row.status())) {
            return ConfirmOutcome.ALREADY_CONFIRMED;
        }
        if (!reservations.tryCommit(orderId)) {
            return ConfirmOutcome.RESERVATION_LOST;
        }
        if (store.confirmIfPending(orderId) != 1) {
            throw new IllegalStateException("Sipariş satırı kilitliyken onaylanamadı (tutarsızlık)");
        }
        store.addHistory(orderId, "PENDING_PAYMENT", "CONFIRMED", "PAYMENT_SUCCEEDED", "SYSTEM", null);
        events.publishEvent(new OrderEvents.Confirmed(orderId, row.checkoutSessionId()));
        emails.enqueue(row.contactEmail(), "Ödemeniz alındı: " + row.orderNumber(),
            "Merhaba,\n\n" + storeName + " siparişiniz (" + row.orderNumber() + ") için "
                + MoneyFormat.formatMinor(row.totalMinor(), row.currency()) + " tutarındaki ödemeniz alındı ve siparişiniz onaylandı.\n\n"
                + "Siparişiniz hazırlanınca kargo bilgisi e-postayla iletilecektir.");
        return ConfirmOutcome.CONFIRMED;
    }

    /**
     * Yönetici iptali: yalnızca ödemesi alınmış (CONFIRMED) sipariş. Mal depodan çıkmadığı için rezervasyon serbest bırakılır ve stok yeniden satılabilir olur.
     * Kargolama (Faz 5) geldiğinde kargolanmış siparişler buradan reddedilecek. Çağıran, ödeme satırını ÖNCE kilitlemiş olmalı (kilit sırası, ADR-0022).
     */
    @Transactional
    public void cancelConfirmed(UUID orderId, UUID adminId) {
        OrderStore.Row row = store.lockById(orderId).orElseThrow(() -> ApiException.notFound("Sipariş"));
        if (!"CONFIRMED".equals(row.status())) {
            throw ApiException.conflict("ORDER_NOT_CANCELLABLE",
                "Yalnızca onaylanmış (ödemesi alınmış, henüz kargolanmamış) sipariş iptal edilip iade edilebilir.");
        }
        if (store.cancelConfirmed(orderId, "ADMIN") != 1) {
            throw new IllegalStateException("Sipariş satırı kilitliyken iptal edilemedi (tutarsızlık)");
        }
        store.addHistory(orderId, "CONFIRMED", "CANCELLED", "ADMIN", "ADMIN", adminId);
        reservations.release(orderId);
        emails.enqueue(row.contactEmail(), "Siparişiniz iptal edildi: " + row.orderNumber(),
            "Merhaba,\n\n" + row.orderNumber() + " numaralı siparişiniz iptal edildi. Ödemeniz iade edilecektir; "
                + "iade gerçekleştiğinde ayrıca bilgilendirileceksiniz.");
    }

    private static PayableOrder toPayable(OrderStore.Row r) {
        return new PayableOrder(r.id(), r.orderNumber(), r.status(), r.totalMinor(), r.shippingMinor(), r.currency(),
            r.contactEmail(), r.customerId(), r.reservationExpiresAt());
    }

    /** Yalnızca sandbox araçları için: ödeme süresi dolan siparişlerin otomatik iptal işini hemen çalıştırır. */
    public int runAutoCancel() {
        return orderService.autoCancelDue();
    }
}
