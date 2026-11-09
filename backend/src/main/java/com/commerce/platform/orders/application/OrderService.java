package com.commerce.platform.orders.application;

import com.commerce.platform.inventory.StockReservations;
import com.commerce.platform.notifications.EmailOutbox;
import com.commerce.platform.orders.*;
import com.commerce.platform.orders.api.OrderSummary;
import com.commerce.platform.orders.domain.OrderStatus;
import com.commerce.platform.orders.infrastructure.OrderStore;
import com.commerce.platform.shared.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");
    private static final DateTimeFormatter DEADLINE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ISTANBUL);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final TypeReference<Map<String, String>> ATTRIBUTES = new TypeReference<>() {};
    private static final TypeReference<List<OrderSnapshot.Tax>> TAXES = new TypeReference<>() {};
    private final ApplicationEventPublisher events;
    private final OrderStore store;
    private final StockReservations reservations;
    private final EmailOutbox emails;
    private final ObjectMapper mapper;
    private final TransactionTemplate tx;
    private final String prefix;
    private final Duration reservationTtl;
    private final String baseUrl;
    private final String storeName;

    OrderService(OrderStore store, StockReservations reservations, EmailOutbox emails, ObjectMapper mapper,
                 PlatformTransactionManager transactionManager, ApplicationEventPublisher events,
                 @Value("${app.orders.number-prefix:SP}") String prefix,
                 @Value("${app.orders.reservation-ttl-minutes:30}") int ttlMinutes,
                 @Value("${app.public.base-url}") String baseUrl,
                 @Value("${app.public.store-name}") String storeName) {
        this.store = store;
        this.reservations = reservations;
        this.emails = emails;
        this.mapper = mapper;
        this.tx = new TransactionTemplate(transactionManager);
        this.events = events;
        OrderNumbers.format(prefix, 2000, 1); // geçersiz önek uygulama başlarken hata verir
        this.prefix = prefix;
        this.reservationTtl = Duration.ofMinutes(ttlMinutes);
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.storeName = storeName;
    }

    // ---------- oluşturma
    @Transactional
    public PlaceResult place(PlaceOrder cmd) {
        UUID id = UUID.randomUUID();
        String number = OrderNumbers.format(prefix, LocalDate.now(ISTANBUL).getYear(), store.nextNumber());
        try {
            store.insertOrder(id, number, cmd, mapper.writeValueAsString(cmd.totals().taxBreakdown()),
                mapper.writeValueAsString(cmd.shippingAddress()), mapper.writeValueAsString(cmd.billingAddress()));
            int lineNo = 1;
            for (OrderSnapshot.Item item : cmd.items()) {
                store.insertItem(id, lineNo++, item, mapper.writeValueAsString(item.attributes()));
            }

            int seq = 1;
            for (OrderSnapshot.Discount discount : cmd.discounts()) {
                store.insertDiscount(id, seq++, discount);
            }
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Sipariş verisi serileştirilemedi", e);
        }
        store.addHistory(id, null, OrderStatus.PENDING_PAYMENT.name(), null, cmd.customerId() == null ? "GUEST" : "CUSTOMER", cmd.customerId());

        // Stok yetmezse istisna fırlar ve yukarıdaki tüm yazmalar geri alınır.
        StockReservations.Reservation reservation = reservations.reserve(id,
            cmd.items().stream().map(i -> new StockReservations.Line(i.variantId(), i.quantity())).toList(), reservationTtl);
        store.setReservationExpiry(id, reservation.expiresAt());

        String token = null;
        if (cmd.customerId() == null) {
            token = newToken();
            store.insertToken(id, Hashing.sha256Hex(token));
        }
        OrderStore.Row row = store.findById(id).orElseThrow();
        OrderView view = toView(row);
        sendCreatedEmail(view, token);
        return new PlaceResult(view, token);
    }

    @Transactional(readOnly = true)
    public Optional<OrderView> findByCheckoutSession(UUID checkoutSessionId) {
        return store.findByCheckoutSession(checkoutSessionId).map(this::toView);
    }

    @Transactional
    public String issueGuestToken(UUID orderId) {
        String token = newToken();
        store.insertToken(orderId, Hashing.sha256Hex(token));
        return token;
    }

    // ---------- müşteri ve misafir okuma
    @Transactional(readOnly = true)
    public PageResponse<OrderSummary> list(UUID customerId, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 50);
        List<OrderSummary> items = store.summaries(customerId, safeSize, safePage * safeSize).stream()
            .map(r -> new OrderSummary(r.orderNumber(), r.status(), r.createdAt(), r.totalMinor(), r.currency(), r.itemCount())).toList();
        long total = store.countForCustomer(customerId);
        return new PageResponse<>(items, safePage, safeSize, total, (int) Math.ceil(total / (double) safeSize));
    }

    @Transactional(readOnly = true)
    public OrderView getForCustomer(UUID customerId, String number) {
        return toView(customerRow(customerId, number));
    }

    @Transactional(readOnly = true)
    public OrderView lookupGuest(String number, String token) {
        return toView(guestRow(number, token));
    }

    // ---------- iptal
    @Transactional
    public OrderView cancelForCustomer(UUID customerId, String number) {
        return cancel(customerRow(customerId, number), "CUSTOMER", customerId, "CUSTOMER_REQUEST");
    }

    @Transactional
    public OrderView cancelForGuest(String number, String token) {
        return cancel(guestRow(number, token), "GUEST", null, "CUSTOMER_REQUEST");
    }

    /** Süresi dolan, ödemesi başlamamış siparişleri iptal eder. İşlem başına bir sipariş; kaç sipariş iptal edildiğini döner. */
    public int autoCancelDue() {
        int cancelled = 0;
        for (UUID id : store.dueIds(50)) {
            try {
                Boolean done = tx.execute(status -> store.lockDue(id)
                    .map(row -> {
                        cancel(row, "SYSTEM", null, "PAYMENT_TIMEOUT");
                        return true;
                    }).orElse(false));
                if (Boolean.TRUE.equals(done)) {
                    cancelled++;
                }
            } catch (RuntimeException e) {
                log.error("Sipariş otomatik iptali başarısız (sipariş {}); sonraki turda yeniden denenir", id, e);
            }
        }
        return cancelled;
    }

    /** Çağıranın açık işlemi içinde çalışır. İdempotent: zaten iptal edilmişse mevcut görünümü döner. */
    private OrderView cancel(OrderStore.Row row, String actorType, UUID actorId, String reason) {
        if ("CANCELLED".equals(row.status())) {
            return toView(row);
        }
        if (!OrderStatus.PENDING_PAYMENT.name().equals(row.status())) {
            throw ApiException.conflict("ORDER_NOT_CANCELLABLE", "Bu sipariş artık doğrudan iptal edilemez. Lütfen bizimle iletişime geçin.");
        }
        if (row.paymentStartedAt() != null) {
            throw ApiException.conflict("PAYMENT_IN_PROGRESS", "Ödeme işlemi başlamış; sipariş şu an iptal edilemez.");
        }
        if (store.cancelIfPending(row.id(), reason) == 0) { // eşzamanlı başka bir işlem değiştirdi
            OrderStore.Row fresh = store.findById(row.id()).orElseThrow();
            if ("CANCELLED".equals(fresh.status())) {
                return toView(fresh);
            }
            throw ApiException.conflict("ORDER_NOT_CANCELLABLE", "Sipariş durumu değişti; lütfen tekrar deneyin.");
        }
        store.addHistory(row.id(), OrderStatus.PENDING_PAYMENT.name(), OrderStatus.CANCELLED.name(), reason, actorType, actorId);
        reservations.release(row.id());
        events.publishEvent(new OrderEvents.Cancelled(row.id(), row.checkoutSessionId(), reason));
        OrderStore.Row fresh = store.findById(row.id()).orElseThrow();
        sendCancelledEmail(fresh, reason);
        return toView(fresh);
    }

    // ---------- görünüm
    private OrderStore.Row customerRow(UUID customerId, String number) {
        if (!OrderNumbers.isValid(number)) {
            throw ApiException.notFound("Sipariş");
        }
        return store.findForCustomer(number, customerId).orElseThrow(() -> ApiException.notFound("Sipariş"));
    }

    private OrderStore.Row guestRow(String number, String token) {
        if (!OrderNumbers.isValid(number) || token == null || !token.matches("^[A-Za-z0-9_-]{43}$")) {
            throw ApiException.notFound("Sipariş");
        }
        return store.findForGuest(number, Hashing.sha256Hex(token)).orElseThrow(() -> ApiException.notFound("Sipariş"));
    }

    private OrderView toView(OrderStore.Row r) {
        try {
            List<OrderSnapshot.Item> items = store.items(r.id()).stream().map(i -> {
                try {
                    return new OrderSnapshot.Item(i.variantId(), i.productId(), i.productName(), i.variantName(), i.sku(),
                        mapper.readValue(i.attributes(), ATTRIBUTES), i.quantity(), i.listUnitPriceMinor(), i.unitPriceMinor(),
                        i.discountMinor(), i.lineTotalMinor(), i.taxRate(), i.lineTaxMinor());
                } catch (JsonProcessingException e) {
                    throw new IllegalStateException("Sipariş kalemi okunamadı", e);
                }
            }).toList();
            OrderSnapshot.Shipping shipping = new OrderSnapshot.Shipping(r.shippingCode(), r.shippingName(), r.carrierCode(),
                r.shippingMinor(), r.shippingTaxRate(), r.shippingTaxMinor(), r.daysMin(), r.daysMax());
            OrderSnapshot.Totals totals = new OrderSnapshot.Totals(r.itemsSubtotalMinor(), r.discountMinor(), r.shippingMinor(),
                r.totalMinor(), r.taxIncludedMinor(), mapper.readValue(r.taxBreakdown(), TAXES), r.currency());
            boolean pending = OrderStatus.PENDING_PAYMENT.name().equals(r.status());
            return new OrderView(r.id(), r.orderNumber(), r.status(), r.createdAt(), r.contactEmail(),
                mapper.readValue(r.shippingAddress(), PostalAddress.class), mapper.readValue(r.billingAddress(), PostalAddress.class),
                items, shipping, totals, store.discounts(r.id()), pending ? r.reservationExpiresAt() : null,
                pending && r.paymentStartedAt() == null);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Sipariş verisi okunamadı", e);
        }
    }

    // ---------- e-posta
    private void sendCreatedEmail(OrderView o, String guestToken) {
        StringBuilder body = new StringBuilder("Merhaba " + o.shippingAddress().recipientName() + ",\n\n")
            .append(storeName).append(" siparişiniz alındı. Sipariş numaranız: ").append(o.orderNumber()).append("\n\n");
        for (OrderSnapshot.Item i : o.items()) {
            body.append(" - ").append(i.quantity()).append(" x ").append(i.productName()).append(" (").append(i.variantName()).append("): ")
                .append(MoneyFormat.formatMinor(i.unitPriceMinor() * i.quantity(), o.totals().currency())).append("\n");
        }
        if (o.totals().discountMinor() > 0) {
            body.append("\n");
            for (OrderSnapshot.Discount d : o.discounts()) {
                body.append("İndirim (").append(d.name()).append("): -")
                    .append(MoneyFormat.formatMinor(d.discountMinor(), o.totals().currency())).append("\n");
            }
        }
        body.append("\nKargo (").append(o.shipping().name()).append("): ")
            .append(MoneyFormat.formatMinor(o.shipping().feeMinor(), o.totals().currency())).append("\n")
            .append("Toplam: ").append(MoneyFormat.formatMinor(o.totals().totalMinor(), o.totals().currency())).append(" (KDV dahil)\n\n");
        if (o.paymentDeadline() != null) {
            body.append("Ödemenizi ").append(DEADLINE.format(o.paymentDeadline()))
                .append(" tarihine kadar tamamlayın; aksi hâlde siparişiniz otomatik iptal edilir.\n\n");
        }
        String link = guestToken != null ? baseUrl + "/siparis/" + o.orderNumber() + "#token=" + guestToken
            : baseUrl + "/hesap/siparisler/" + o.orderNumber();
        body.append("Siparişinizi görüntülemek için: ").append(link);
        emails.enqueue(o.contactEmail(), "Siparişiniz alındı: " + o.orderNumber(), body.toString());
    }

    private void sendCancelledEmail(OrderStore.Row r, String reason) {
        String why = "PAYMENT_TIMEOUT".equals(reason) ? "Ödeme süresi içinde tamamlanmadığı için iptal edildi."
            : "İsteğiniz üzerine iptal edildi.";
        PostalAddress to = null;
        try {
            to = mapper.readValue(r.shippingAddress(), PostalAddress.class);
        } catch (JsonProcessingException e) {
            // ad olmadan da gönderilir
        }
        emails.enqueue(r.contactEmail(), "Siparişiniz iptal edildi: " + r.orderNumber(),
            "Merhaba" + (to == null ? "" : " " + to.recipientName()) + ",\n\n" + r.orderNumber() + " numaralı siparişiniz iptal edildi. "
                + why + "\n\nAyrılan stok serbest bırakıldı. Yeniden sipariş vermek için mağazamızı ziyaret edebilirsiniz.");
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
