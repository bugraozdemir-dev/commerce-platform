package com.commerce.platform.payments.application;

import com.commerce.platform.orders.OrderPayments;
import com.commerce.platform.payments.api.PaymentView;
import com.commerce.platform.payments.domain.PaymentProvider;
import com.commerce.platform.payments.infrastructure.PaymentProviders;
import com.commerce.platform.payments.infrastructure.PaymentStore;
import com.commerce.platform.shared.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Ödeme başlatma (ADR-0021). Sağlayıcı çağrısı veritabanı işleminin DIŞINDADIR: Tx1 (kayıt) -> sağlayıcı -> Tx2 (sonuç).
 * Belirsiz sonuçta (zaman aşımı) ödeme INITIATED kalır ve ikinci tahsilat başlatılmaz.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final Pattern KEY = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");

    /** customerId doluysa müşteri (oturum), değilse misafir (sipariş numarası + erişim anahtarı). */
    public record Payer(UUID customerId, String orderNumber, String guestToken) {}

    /** created: bu çağrıda yeni ödeme açıldı; uncertain: sağlayıcıdan yanıt alınamadı (ödeme INITIATED, aynı anahtarla tekrar denenir). */
    public record Initiated(PaymentView payment, boolean created, boolean uncertain) {}

    private record Prepared(PaymentStore.Row payment, boolean created, OrderPayments.PayableOrder order) {}

    private final PaymentStore store;
    private final OrderPayments orders;
    private final PaymentProviders providers;
    private final TransactionTemplate tx;
    private final String returnUrl;
    private final int maxAttempts;

    PaymentService(PaymentStore store, OrderPayments orders, PaymentProviders providers, PlatformTransactionManager transactionManager,
                   @Value("${app.payments.return-url}") String returnUrl, @Value("${app.payments.max-attempts:5}") int maxAttempts) {
        this.store = store;
        this.orders = orders;
        this.providers = providers;
        this.tx = new TransactionTemplate(transactionManager);
        this.returnUrl = returnUrl;
        this.maxAttempts = maxAttempts;
    }

    public Initiated initiate(Payer payer, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_REQUIRED", "Idempotency-Key başlığı zorunlu.");
        }
        if (!KEY.matcher(idempotencyKey).matches()) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key 16-64 karakter olmalı (harf, rakam, _ ve -).");
        }

        Prepared prepared = tx.execute(status -> prepare(payer, idempotencyKey)); // Tx1
        PaymentStore.Row payment = prepared.payment();
        if (!"INITIATED".equals(payment.status())) { // aynı anahtarla yapılmış, sonuçlanmış bir deneme: sonucu aynen döner
            return new Initiated(view(payment), false, false);
        }

        PaymentProvider provider = providers.byCode(payment.provider()).orElseThrow(() -> new IllegalStateException("Sağlayıcı yok: " + payment.provider()));
        PaymentProvider.CreateResult result;
        try { // dış çağrı: açık veritabanı işlemi YOK
            result = provider.create(new PaymentProvider.CreateRequest(payment.id(), payment.amountMinor(), payment.currency(),
                prepared.order().orderNumber(), prepared.order().contactEmail(), returnUrl + "?order=" + prepared.order().orderNumber()));
        } catch (PaymentProvider.ProviderUnavailableException e) {
            log.warn("Sağlayıcı yanıt vermedi (ödeme {}): {}; ödeme INITIATED kalır, aynı anahtarla tekrar denenebilir", payment.id(), e.getMessage());
            PaymentStore.Row current = store.find(payment.id()).orElseThrow();
            return new Initiated(view(current), prepared.created(), "INITIATED".equals(current.status()));
        }

        PaymentStore.Row settled = tx.execute(status -> settle(payment, result, prepared.order().id())); // Tx2
        return new Initiated(view(settled), prepared.created(), false);
    }

    @Transactional(readOnly = true)
    public List<PaymentView> list(Payer payer) {
        return store.listForOrder(resolve(payer).id()).stream().map(PaymentService::view).toList();
    }

    // ---------- Tx1
    private Prepared prepare(Payer payer, String key) {
        OrderPayments.PayableOrder order = resolve(payer);
        store.lockOrder(order.id());

        var same = store.findByOrderAndKey(order.id(), key); // idempotent tekrar: koşullar yeniden denetlenmez
        if (same.isPresent()) {
            return new Prepared(same.get(), false, order);
        }
        if (store.hasSucceeded(order.id())) {
            throw ApiException.conflict("ALREADY_PAID", "Bu sipariş için ödeme zaten alındı.");
        }
        if (!"PENDING_PAYMENT".equals(order.status())) {
            throw ApiException.conflict("ORDER_NOT_PAYABLE", "Bu sipariş için ödeme alınamaz.");
        }
        if (store.findActive(order.id()).isPresent()) { // belirsiz ödeme varken ikinci tahsilat başlamaz
            throw ApiException.conflict("PAYMENT_IN_PROGRESS", "Bu sipariş için devam eden bir ödeme var. Sonuçlanmasını bekleyin.");
        }
        if (order.reservationExpiresAt() == null || !order.reservationExpiresAt().isAfter(Instant.now())) {
            throw ApiException.conflict("PAYMENT_WINDOW_CLOSED", "Ödeme süresi doldu. Lütfen yeni bir sipariş oluşturun.");
        }
        if (order.totalMinor() <= 0) {
            throw ApiException.conflict("NOTHING_TO_PAY", "Ödenecek tutar yok.");
        }
        if (store.countForOrder(order.id()) >= maxAttempts) {
            throw ApiException.conflict("TOO_MANY_ATTEMPTS", "Bu sipariş için çok sayıda ödeme denemesi yapıldı.");
        }

        orders.startPayment(order.id()); // sipariş otomatik iptalden muaf olur, rezervasyon hold edilir
        UUID id = store.insert(order.id(), providers.active().code(), key, order.totalMinor(), order.currency());
        return new Prepared(store.find(id).orElseThrow(), true, order);
    }

    // ---------- Tx2
    private PaymentStore.Row settle(PaymentStore.Row payment, PaymentProvider.CreateResult result, UUID orderId) {
        if (result instanceof PaymentProvider.Created created) {
            store.markPending(payment.id(), created.providerReference(), created.redirectUrl());
            store.setProviderReferenceIfNull(payment.id(), created.providerReference()); // webhook daha önce ilerlettiyse
        } else if (result instanceof PaymentProvider.Rejected rejected) {
            if (store.transition(payment.id(), com.commerce.platform.payments.domain.PaymentStatus.INITIATED,
                com.commerce.platform.payments.domain.PaymentStatus.FAILED, rejected.code()) == 1) {
                orders.endPaymentAttempt(orderId); // bekleme kalkar; süre dolunca normal iptal, süre içinde yeniden denenebilir
            }
        }
        return store.find(payment.id()).orElseThrow();
    }

    private OrderPayments.PayableOrder resolve(Payer payer) {
        var order = payer.customerId() != null
            ? orders.forCustomer(payer.customerId(), payer.orderNumber())
            : orders.forGuest(payer.orderNumber(), payer.guestToken());
        return order.orElseThrow(() -> ApiException.notFound("Sipariş"));
    }

    static PaymentView view(PaymentStore.Row p) {
        boolean pending = "PENDING".equals(p.status());
        boolean retryable = "FAILED".equals(p.status()) || "CANCELLED".equals(p.status());
        return new PaymentView(p.id(), p.status(), p.amountMinor(), p.currency(), pending ? p.redirectUrl() : null,
            p.failureCode(), p.createdAt(), retryable);
    }
}
