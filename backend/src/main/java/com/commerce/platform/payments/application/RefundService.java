package com.commerce.platform.payments.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.inventory.ReturnedStock;
import com.commerce.platform.orders.OrderPayments;
import com.commerce.platform.payments.api.AdminPaymentView;
import com.commerce.platform.payments.api.RefundItemView;
import com.commerce.platform.payments.api.RefundView;
import com.commerce.platform.payments.api.ReviewPaymentView;
import com.commerce.platform.payments.domain.PaymentProvider;
import com.commerce.platform.payments.domain.RefundReason;
import com.commerce.platform.payments.infrastructure.PaymentProviders;
import com.commerce.platform.payments.infrastructure.PaymentStore;
import com.commerce.platform.payments.infrastructure.RefundStore;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.PageResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.regex.Pattern;

/**
 * İade başlatma (ADR-0022). Sağlayıcı çağrısı veritabanı işleminin DIŞINDADIR: Tx1 (kilit, kurallar, tutar ayırma, INITIATED kaydı) -> sağlayıcı -> Tx2 (sonuç).
 * Kilit sırası: ÖNCE ödeme satırı. Belirsiz sonuçta (zaman aşımı) iade INITIATED kalır; ikinci iade başlatılamaz.
 */
@Service
public class RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);
    private static final Pattern KEY = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");
    private static final Set<String> REMAINDER_REASONS = Set.of("DUPLICATE_PAYMENT", "PAID_CANCELLED_ORDER", "PAID_ORDER_NOT_CONFIRMABLE");

    /** created: bu çağrıda yeni iade açıldı; uncertain: sağlayıcıdan yanıt alınamadı (iade INITIATED, aynı anahtarla devam edilir). */
    public record Initiated(RefundView refund, boolean created, boolean uncertain) {}

    /** refund null olabilir: iade edilecek tutar kalmamışsa yalnızca sipariş iptal edilir. */
    public record CancelResult(String orderStatus, Initiated refund) {}

    public record RestockLine(UUID orderItemId, UUID warehouseId, int quantity) {}

    private record Prepared(RefundStore.Row refund, boolean created, PaymentStore.Row payment) {}

    private final RefundStore refunds;
    private final PaymentStore payments;
    private final PaymentProviders providers;
    private final OrderPayments orders;
    private final RefundOutcomes outcomes;
    private final ReturnedStock returnedStock;
    private final AdminAuditService audit;
    private final TransactionTemplate tx;

    RefundService(RefundStore refunds, PaymentStore payments, PaymentProviders providers, OrderPayments orders, RefundOutcomes outcomes,
                  ReturnedStock returnedStock, AdminAuditService audit, PlatformTransactionManager transactionManager) {
        this.refunds = refunds;
        this.payments = payments;
        this.providers = providers;
        this.orders = orders;
        this.outcomes = outcomes;
        this.returnedStock = returnedStock;
        this.audit = audit;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ---------- kalem iadesi
    public Initiated refundItems(AdminPrincipal admin, String orderNumber, List<RefundCalculator.Request> lines, boolean includeShipping,
                                 RefundReason reason, String note, String key) {
        requireKey(key);
        Prepared prepared = tx.execute(status -> prepareItems(admin, orderNumber, lines == null ? List.of() : lines, includeShipping, reason, note, key));
        return dispatch(prepared);
    }

    private Prepared prepareItems(AdminPrincipal admin, String orderNumber, List<RefundCalculator.Request> lines, boolean includeShipping,
                                  RefundReason reason, String note, String key) {
        OrderPayments.PayableOrder order = orders.forAdmin(orderNumber).orElseThrow(() -> ApiException.notFound("Sipariş"));
        if ("PENDING_PAYMENT".equals(order.status())) {
            throw ApiException.conflict("ORDER_NOT_PAID", "Ödemesi alınmamış sipariş için iade yapılamaz.");
        }
        PaymentStore.Row payment = lockRefundTarget(order);
        Optional<RefundStore.Row> same = refunds.findByPaymentAndKey(payment.id(), key);
        if (same.isPresent()) { // idempotent tekrar: koşullar yeniden denetlenmez
            return new Prepared(same.get(), false, payment);
        }
        requireNoOpenRefund(payment.id());

        Plan plan = plan(order, lines, includeShipping);
        if (plan.total() <= 0) {
            throw ApiException.conflict("NOTHING_TO_REFUND", "İade edilecek tutar yok.");
        }
        return create(admin, payment, order, "ITEMS", plan, reason, note, key);
    }

    // ---------- ödenmiş siparişin iptali ve iadesi
    public CancelResult cancelAndRefund(AdminPrincipal admin, String orderNumber, String note, String key) {
        requireKey(key);
        Prepared prepared = tx.execute(status -> prepareCancel(admin, orderNumber, note, key));
        Initiated initiated = prepared.refund() == null ? null : dispatch(prepared);
        String orderStatus = orders.forAdmin(orderNumber).map(OrderPayments.PayableOrder::status).orElse("CANCELLED");
        return new CancelResult(orderStatus, initiated);
    }

    private Prepared prepareCancel(AdminPrincipal admin, String orderNumber, String note, String key) {
        OrderPayments.PayableOrder order = orders.forAdmin(orderNumber).orElseThrow(() -> ApiException.notFound("Sipariş"));
        PaymentStore.Row payment = lockRefundTarget(order); // ÖNCE ödeme satırı (webhook akışıyla aynı kilit sırası), sonra sipariş
        Optional<RefundStore.Row> same = refunds.findByPaymentAndKey(payment.id(), key);
        if (same.isPresent()) {
            return new Prepared(same.get(), false, payment);
        }
        if (!"CONFIRMED".equals(order.status())) {
            throw ApiException.conflict("ORDER_NOT_CANCELLABLE",
                "Yalnızca onaylanmış (ödemesi alınmış, henüz kargolanmamış) sipariş iptal edilip iade edilebilir.");
        }
        requireNoOpenRefund(payment.id());

        List<OrderPayments.ItemRef> items = orders.items(order.id());
        Map<UUID, Integer> already = refunds.refundedQuantities(order.id());
        List<RefundCalculator.Request> remaining = items.stream()
            .filter(i -> i.quantity() - already.getOrDefault(i.id(), 0) > 0)
            .map(i -> new RefundCalculator.Request(i.id(), i.quantity() - already.getOrDefault(i.id(), 0))).toList();
        boolean shipping = order.shippingMinor() > 0 && !refunds.shippingRefunded(order.id());
        Plan plan = plan(order, remaining, shipping);

        orders.cancelConfirmed(order.id(), admin.getId()); // sipariş CANCELLED, rezervasyon serbest, e-posta
        audit.record(admin, "ORDER_CANCELLED_PAID", "ORDER", order.id().toString(), Map.of("orderNumber", order.orderNumber()));
        if (plan.total() <= 0) { // her şey zaten iade edilmiş: yalnızca iptal
            return new Prepared(null, false, payment);
        }
        return create(admin, payment, order, "ITEMS", plan, RefundReason.ORDER_CANCELLED, note, key);
    }

    // ---------- incelemedeki ödemenin kalanı
    public Initiated refundRemainder(AdminPrincipal admin, UUID paymentId, RefundReason reason, String note, String key) {
        requireKey(key);
        Prepared prepared = tx.execute(status -> {
            PaymentStore.Row payment = payments.findForUpdate(paymentId).orElseThrow(() -> ApiException.notFound("Ödeme"));
            Optional<RefundStore.Row> same = refunds.findByPaymentAndKey(paymentId, key);
            if (same.isPresent()) {
                return new Prepared(same.get(), false, payment);
            }
            if (!payment.needsReview() || !REMAINDER_REASONS.contains(payment.reviewReason())) {
                throw ApiException.conflict("REMAINDER_REFUND_NOT_ALLOWED",
                    "Kalan tutar iadesi yalnızca mükerrer ya da iptal edilmiş siparişe gelen, incelemedeki ödemeler için yapılır.");
            }
            if (!Set.of("SUCCEEDED", "PARTIALLY_REFUNDED").contains(payment.status())) {
                throw ApiException.conflict("PAYMENT_NOT_REFUNDABLE", "Bu ödeme şu an iade edilemez.");
            }
            requireNoOpenRefund(paymentId);
            long remaining = payment.amountMinor() - payment.refundedMinor() - payment.refundPendingMinor();
            if (remaining <= 0) {
                throw ApiException.conflict("NOTHING_TO_REFUND", "İade edilecek tutar yok.");
            }
            OrderPayments.PayableOrder order = orders.byId(payment.orderId()).orElseThrow(() -> ApiException.notFound("Sipariş"));
            return create(admin, payment, order, "REMAINDER", new Plan(List.of(), 0, remaining), reason, note, key);
        });
        return dispatch(prepared);
    }

    // ---------- stoğa alma (otomatik değil)
    @Transactional
    public RefundView restock(AdminPrincipal admin, UUID refundId, List<RestockLine> lines) {
        RefundStore.Row refund = refunds.findForUpdate(refundId).orElseThrow(() -> ApiException.notFound("İade"));
        if (!"SUCCEEDED".equals(refund.status())) {
            throw ApiException.conflict("REFUND_NOT_COMPLETED", "Yalnızca tamamlanmış iadedeki ürünler stoğa alınabilir.");
        }
        Map<UUID, OrderPayments.ItemRef> byItem = new java.util.HashMap<>();
        orders.items(refund.orderId()).forEach(i -> byItem.put(i.id(), i));
        for (RestockLine line : lines) {
            if (refunds.addRestocked(refundId, line.orderItemId(), line.quantity()) != 1) {
                throw ApiException.conflict("RESTOCK_NOT_ALLOWED", "Bu iade kaleminde stoğa alınabilecek miktar yok.");
            }
            returnedStock.add(admin, byItem.get(line.orderItemId()).variantId(), line.warehouseId(), line.quantity(), "İade " + refundId);
            audit.record(admin, "REFUND_RESTOCKED", "REFUND", refundId.toString(),
                Map.of("orderItemId", line.orderItemId().toString(), "quantity", line.quantity(), "warehouseId", line.warehouseId().toString()));
        }
        return view(refunds.find(refundId).orElseThrow());
    }

    // ---------- okuma ve inceleme
    @Transactional(readOnly = true)
    public List<RefundView> listForOrder(String orderNumber) {
        OrderPayments.PayableOrder order = orders.forAdmin(orderNumber).orElseThrow(() -> ApiException.notFound("Sipariş"));
        return refunds.listForOrder(order.id()).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public List<AdminPaymentView> paymentsForOrder(String orderNumber) {
        OrderPayments.PayableOrder order = orders.forAdmin(orderNumber).orElseThrow(() -> ApiException.notFound("Sipariş"));
        return payments.listForOrder(order.id()).stream()
            .map(p -> new AdminPaymentView(p.id(), p.provider(), p.status(), p.amountMinor(), p.refundedMinor(), p.refundPendingMinor(),
                p.currency(), p.providerReference(), p.failureCode(), p.needsReview(), p.reviewReason(), p.createdAt())).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<ReviewPaymentView> reviewQueue(int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<ReviewPaymentView> items = payments.reviewQueue(safeSize, safePage * safeSize).stream()
            .map(r -> new ReviewPaymentView(r.id(), r.orderNumber(), r.provider(), r.status(), r.amountMinor(), r.refundedMinor(),
                r.reviewReason(), r.createdAt())).toList();
        long total = payments.countReview();
        return new PageResponse<>(items, safePage, safeSize, total, (int) Math.ceil(total / (double) safeSize));
    }

    @Transactional
    public void resolveReview(AdminPrincipal admin, UUID paymentId, String note) {
        if (payments.resolveReview(paymentId, note.trim()) != 1) {
            throw payments.find(paymentId).isEmpty() ? ApiException.notFound("Ödeme")
                : ApiException.conflict("NOT_UNDER_REVIEW", "Bu ödeme incelemede değil.");
        }
        audit.record(admin, "PAYMENT_REVIEW_RESOLVED", "PAYMENT", paymentId.toString(), Map.of("note", note.trim()));
    }

    // ---------- ortak iç işlemler
    private record Plan(List<RefundCalculator.Line> lines, long shippingMinor, long total) {}

    private Plan plan(OrderPayments.PayableOrder order, List<RefundCalculator.Request> requests, boolean includeShipping) {
        Map<UUID, Integer> already = refunds.refundedQuantities(order.id());
        List<RefundCalculator.ItemState> states = orders.items(order.id()).stream()
            .map(i -> new RefundCalculator.ItemState(i.id(), i.quantity(), i.lineTotalMinor(), already.getOrDefault(i.id(), 0))).toList();
        List<RefundCalculator.Line> computed = requests.isEmpty() ? List.of() : RefundCalculator.compute(states, requests);
        long shipping = 0;
        if (includeShipping) {
            if (order.shippingMinor() <= 0) {
                throw ApiException.conflict("NO_SHIPPING_FEE", "Bu siparişte iade edilecek kargo ücreti yok.");
            }
            if (refunds.shippingRefunded(order.id())) {
                throw ApiException.conflict("SHIPPING_ALREADY_REFUNDED", "Kargo ücreti zaten iade edilmiş.");
            }
            shipping = order.shippingMinor();
        }
        return new Plan(computed, shipping, computed.stream().mapToLong(RefundCalculator.Line::amountMinor).sum() + shipping);
    }

    private PaymentStore.Row lockRefundTarget(OrderPayments.PayableOrder order) {
        PaymentStore.Row target = payments.findRefundTarget(order.id())
            .orElseThrow(() -> ApiException.conflict("NO_REFUNDABLE_PAYMENT", "Bu sipariş için iade edilebilir bir ödeme yok."));
        return payments.findForUpdate(target.id()).orElseThrow(() -> ApiException.notFound("Ödeme"));
    }

    private void requireNoOpenRefund(UUID paymentId) {
        if (refunds.findOpen(paymentId).isPresent()) { // belirsiz iade varken ikinci iade başlamaz
            throw ApiException.conflict("REFUND_IN_PROGRESS", "Bu ödeme için devam eden bir iade var. Sonuçlanmasını bekleyin.");
        }
    }

    private Prepared create(AdminPrincipal admin, PaymentStore.Row payment, OrderPayments.PayableOrder order, String kind, Plan plan,
                            RefundReason reason, String note, String key) {
        if (payments.reserveRefund(payment.id(), plan.total()) != 1) {
            throw ApiException.conflict("REFUND_EXCEEDS_PAYMENT", "İade tutarı ödenen tutarı aşıyor ya da ödeme iade edilebilir durumda değil.");
        }
        UUID id = refunds.insert(payment.id(), order.id(), kind, plan.total(), plan.shippingMinor(), payment.currency(), key, reason.name(),
            note == null || note.isBlank() ? null : note.trim(), admin.getId());
        for (RefundCalculator.Line line : plan.lines()) {
            refunds.insertItem(id, line.orderItemId(), line.quantity(), line.amountMinor());
        }
        payments.recomputeStatus(payment.id());
        audit.record(admin, "REFUND_REQUESTED", "REFUND", id.toString(),
            Map.of("orderNumber", order.orderNumber(), "amountMinor", plan.total(), "reason", reason.name(), "kind", kind));
        return new Prepared(refunds.find(id).orElseThrow(), true, payments.find(payment.id()).orElseThrow());
    }

    private Initiated dispatch(Prepared prepared) {
        RefundStore.Row refund = prepared.refund();
        if (!"INITIATED".equals(refund.status())) { // aynı anahtarla yapılmış, ilerlemiş bir iade: sonucu aynen döner
            return new Initiated(view(refund), prepared.created(), false);
        }
        PaymentStore.Row payment = prepared.payment();
        PaymentProvider provider = providers.byCode(payment.provider()).orElseThrow(() -> new IllegalStateException("Sağlayıcı yok: " + payment.provider()));
        PaymentProvider.RefundResult result;
        try { // dış çağrı: açık veritabanı işlemi YOK
            result = provider.refund(new PaymentProvider.RefundRequest(refund.id(), payment.id(), payment.providerReference(),
                refund.amountMinor(), refund.currency()));
        } catch (PaymentProvider.ProviderUnavailableException e) {
            log.warn("Sağlayıcı iade çağrısına yanıt vermedi (iade {}): {}; iade INITIATED kalır, aynı anahtarla devam edilir", refund.id(), e.getMessage());
            RefundStore.Row current = refunds.find(refund.id()).orElseThrow();
            return new Initiated(view(current), prepared.created(), "INITIATED".equals(current.status()));
        }
        tx.executeWithoutResult(status -> {  // Tx2
            if (result instanceof PaymentProvider.RefundAccepted accepted) {
                if (accepted.completed()) {
                    outcomes.succeed(refund.id(), accepted.providerRefundReference());
                } else {
                    refunds.markPending(refund.id(), accepted.providerRefundReference());
                }
            } else if (result instanceof PaymentProvider.RefundRejected rejected) {
                outcomes.fail(refund.id(), rejected.code());
            }
        });
        return new Initiated(view(refunds.find(refund.id()).orElseThrow()), prepared.created(), false);
    }

    private RefundView view(RefundStore.Row r) {
        List<RefundItemView> items = refunds.items(r.id()).stream()
            .map(i -> new RefundItemView(i.orderItemId(), i.quantity(), i.amountMinor(), i.restockedQuantity())).toList();
        return new RefundView(r.id(), r.paymentId(), r.orderId(), r.kind(), r.status(), r.amountMinor(), r.shippingMinor(), r.currency(),
            r.reason(), r.note(), r.failureCode(), r.createdAt(), items);
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_REQUIRED", "Idempotency-Key başlığı zorunlu.");
        }
        if (!KEY.matcher(key).matches()) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key 16-64 karakter olmalı (harf, rakam, _ ve -).");
        }
    }
}
