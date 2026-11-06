package com.commerce.platform.checkout.application;

import com.commerce.platform.cart.CartAccess;
import com.commerce.platform.catalog.VariantLookup;
import com.commerce.platform.checkout.api.*;
import com.commerce.platform.checkout.domain.CheckoutStatus;
import com.commerce.platform.checkout.infrastructure.CheckoutStore;
import com.commerce.platform.identity.CustomerDirectory;
import com.commerce.platform.orders.*;
import com.commerce.platform.pricing.CartPricing;
import com.commerce.platform.pricing.PromotionRedemptions;
import com.commerce.platform.shared.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class CheckoutService {

    /** created: bu çağrıda yeni sipariş oluştu mu (false: oturumun mevcut siparişi döndü). */
    public record ConfirmResult(OrderView order, String guestAccessToken, boolean created) {}

    private final CartAccess cart;
    private final QuoteCalculator calculator;
    private final CheckoutStore store;
    private final CustomerDirectory directory;
    private final VariantLookup catalog;
    private final Orders orders;
    private final PromotionRedemptions redemptions;
    private final ObjectMapper mapper;
    private final int quoteTtlSeconds;
    private final String distanceSalesVersion;

    CheckoutService(CartAccess cart, QuoteCalculator calculator, CheckoutStore store, CustomerDirectory directory,
                    VariantLookup catalog, Orders orders, PromotionRedemptions redemptions, ObjectMapper mapper,
                    @Value("${app.checkout.quote-ttl-minutes:15}") int ttlMinutes,
                    @Value("${app.legal.distance-sales-version}") String distanceSalesVersion) {
        this.cart = cart;
        this.calculator = calculator;
        this.store = store;
        this.directory = directory;
        this.catalog = catalog;
        this.orders = orders;
        this.redemptions = redemptions;
        this.mapper = mapper;
        this.quoteTtlSeconds = ttlMinutes * 60;
        this.distanceSalesVersion = distanceSalesVersion;
    }

    /** İstemcinin onay isteğinde göndermesi gereken güncel sözleşme sürümü. */
    public String distanceSalesVersion() {
        return distanceSalesVersion;
    }

    /** Önizleme: kaydedilmez. Kupon verildiyse sonucu (neden dahil) yanıtta görünür. */
    @Transactional
    public QuoteView quote(CheckoutContext ctx, String shippingMethodCode, String couponCode) {
        CartAccess.Snapshot snapshot = cart.read(ctx.customerId(), ctx.guestKey());
        requireNotEmpty(snapshot);
        return calculator.view(snapshot.items(), shippingMethodCode, ctx.customerId(), couponCode);
    }

    @Transactional
    public SessionResponse create(CheckoutContext ctx, CreateSessionRequest r) {
        CartAccess.Snapshot snapshot = cart.read(ctx.customerId(), ctx.guestKey());
        requireNotEmpty(snapshot);
        if (snapshot.hasIssues()) {
            throw ApiException.conflict("CART_HAS_ISSUES",
                "Sepetinizdeki bazı ürünler satışta değil ya da stok yetersiz. Sepeti güncelleyin.");
        }
        QuoteView view = calculator.view(snapshot.items(), r.shippingMethodCode(), ctx.customerId(), r.couponCode());

        String couponToStore = null;
        if (r.couponCode() != null && !r.couponCode().isBlank()) {
            CartPricing.Coupon coupon = view.coupon();
            if (coupon == null || "INVALID".equals(coupon.status())) {
                throw ApiException.conflict("COUPON_INVALID", coupon == null ? "Kupon uygulanamadı." : coupon.message(),
                    Map.of("reason", coupon == null ? "UNKNOWN" : coupon.reason()));
            }
            couponToStore = coupon.code();
        }

        String email;
        PostalAddress shipping;
        if (ctx.customerId() != null) {
            email = directory.contact(ctx.customerId()).orElseThrow(() -> ApiException.notFound("Hesap")).email();
            boolean saved = r.savedAddressId() != null;
            boolean inline = r.shippingAddress() != null;
            if (saved == inline) {
                throw saved
                    ? ApiException.badRequest("ADDRESS_AMBIGUOUS", "Kayıtlı adres ile yeni adresten yalnızca birini gönderin.")
                    : ApiException.badRequest("ADDRESS_REQUIRED", "Teslimat adresi gerekli.");
            }
            shipping = saved
                ? directory.address(ctx.customerId(), r.savedAddressId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ADDRESS_NOT_FOUND", "Kayıtlı adres bulunamadı."))
                : toAddress(r.shippingAddress());
        } else {
            if (r.email() == null || r.email().isBlank()) {
                throw ApiException.badRequest("EMAIL_REQUIRED", "Sipariş bildirimleri için e-posta adresi gerekli.");
            }
            if (r.savedAddressId() != null) {
                throw ApiException.badRequest("ADDRESS_NOT_ALLOWED", "Kayıtlı adres yalnızca giriş yapmış müşteriler içindir.");
            }
            if (r.shippingAddress() == null) {
                throw ApiException.badRequest("ADDRESS_REQUIRED", "Teslimat adresi gerekli.");
            }
            email = r.email().trim().toLowerCase(Locale.ROOT);
            shipping = toAddress(r.shippingAddress());
        }
        PostalAddress billing = r.billingAddress() == null ? shipping : toAddress(r.billingAddress());

        if (!r.distanceSalesAccepted()) {
            throw ApiException.badRequest("DISTANCE_SALES_NOT_ACCEPTED",
                "Devam etmek için Ön Bilgilendirme Formu ve Mesafeli Satış Sözleşmesi'ni kabul etmelisiniz.");
        }
        if (!distanceSalesVersion.equals(r.distanceSalesVersion())) {
            throw ApiException.conflict("TERMS_VERSION_MISMATCH", "Sözleşme metni güncellendi. Sayfayı yenileyip tekrar onaylayın.");
        }

        String guestHash = ctx.customerId() == null ? Hashing.sha256Hex(ctx.guestKey()) : null;
        String ownerKey = ctx.customerId() != null ? "c:" + ctx.customerId() : "g:" + guestHash;
        try {
            String quoteJson = mapper.writeValueAsString(view.quote());
            store.lockOwner(ownerKey);
            store.expireActive(ctx.customerId(), guestHash);
            UUID id = store.insert(ctx.customerId(), guestHash, email, mapper.writeValueAsString(shipping),
                mapper.writeValueAsString(billing), view.selectedShippingCode(), couponToStore, quoteJson,
                Hashing.sha256Hex(quoteJson), view.quote().totals().totalMinor(), view.quote().totals().currency(), quoteTtlSeconds,
                distanceSalesVersion, RequestIp.current());
            return toResponse(store.find(id, ctx.customerId(), guestHash).orElseThrow());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Checkout verisi serileştirilemedi", e);
        }
    }

    @Transactional
    public SessionResponse get(CheckoutContext ctx, UUID id) {
        if (ctx.customerId() == null && ctx.guestKey() == null) {
            throw ApiException.notFound("Ödeme oturumu");
        }
        String guestHash = ctx.customerId() == null ? Hashing.sha256Hex(ctx.guestKey()) : null;
        CheckoutStore.Row row = store.find(id, ctx.customerId(), guestHash).orElseThrow(() -> ApiException.notFound("Ödeme oturumu"));
        if ("QUOTED".equals(row.status()) && !row.expiresAt().isAfter(Instant.now())) {
            store.expireIfDue(id);
            row = store.find(id, ctx.customerId(), guestHash).orElseThrow(() -> ApiException.notFound("Ödeme oturumu"));
        }
        return toResponse(row);
    }

    /**
     * Teklifi siparişe çevirir (ADR-0019, ADR-0020). Tek işlem: oturum kilitlenir, fiyat (kampanyalar dahil) yeniden doğrulanır,
     * sipariş + stok rezervasyonu + kampanya kullanımı yazılır. Her hata işlemi geri alır.
     */
    @Transactional
    public ConfirmResult confirm(CheckoutContext ctx, UUID sessionId) {
        if (ctx.customerId() == null && ctx.guestKey() == null) {
            throw ApiException.notFound("Ödeme oturumu");
        }
        String guestHash = ctx.customerId() == null ? Hashing.sha256Hex(ctx.guestKey()) : null;
        CheckoutStore.Row row = store.findForUpdate(sessionId, ctx.customerId(), guestHash)
            .orElseThrow(() -> ApiException.notFound("Ödeme oturumu"));

        Optional<OrderView> existing = orders.findByCheckoutSession(sessionId); // idempotent: oturum başına tek sipariş
        if (existing.isPresent()) {
            String token = ctx.customerId() == null ? orders.issueGuestToken(existing.get().id()) : null;
            return new ConfirmResult(existing.get(), token, false);
        }
        if ("EXPIRED".equals(row.status()) || ("QUOTED".equals(row.status()) && !row.expiresAt().isAfter(Instant.now()))) {
            throw ApiException.conflict("QUOTE_EXPIRED", "Teklifin süresi doldu. Lütfen yeni bir ödeme oturumu başlatın.");
        }
        if (!CheckoutStatus.valueOf(row.status()).canTransitionTo(CheckoutStatus.PROCESSING)) {
            throw ApiException.conflict("SESSION_NOT_CONFIRMABLE", "Bu ödeme oturumu onaylanamaz.");
        }

        try {
            CheckoutQuote saved = mapper.readValue(row.quote(), CheckoutQuote.class);
            List<UUID> variantIds = saved.lines().stream().map(QuoteLine::variantId).toList();
            Map<UUID, VariantLookup.VariantInfo> infos = catalog.describe(variantIds);
            Map<String, String> unavailable = new LinkedHashMap<>();
            for (QuoteLine line : saved.lines()) {
                VariantLookup.VariantInfo info = infos.get(line.variantId());
                if (info == null || !info.sellable()) {
                    unavailable.put(line.sku(), "Artık satışta değil");
                }
            }
            if (!unavailable.isEmpty()) {
                throw ApiException.conflict("ITEM_UNAVAILABLE", "Bazı ürünler artık satışta değil.", unavailable);
            }

            // Fiyat, kampanya, kargo ve KDV yeniden hesaplanır ve teklif özetiyle karşılaştırılır; fark varsa sipariş oluşmaz.
            List<CartAccess.Item> items = saved.lines().stream()
                .map(l -> new CartAccess.Item(l.variantId(), l.productId(), l.productName(), l.productSlug(), l.sku(),
                    l.variantName(), l.quantity(), 0, null)).toList();
            QuoteView current;
            try {
                current = calculator.view(items, row.shippingMethodCode(), ctx.customerId(), row.couponCode());
            } catch (ApiException e) {
                if ("INVALID_SHIPPING_METHOD".equals(e.code()) || "NO_SHIPPING_METHOD".equals(e.code())) {
                    throw priceChanged();
                }
                throw e;
            }
            if (!Hashing.sha256Hex(mapper.writeValueAsString(current.quote())).equals(row.quoteHash())) {
                throw priceChanged();
            }

            PlaceOrder command = new PlaceOrder(sessionId, ctx.customerId(), row.contactEmail(),
                mapper.readValue(row.shippingAddress(), PostalAddress.class),
                mapper.readValue(row.billingAddress(), PostalAddress.class), toShipping(saved), toItems(saved, infos),
                toTotals(saved), toDiscounts(saved),
                new OrderSnapshot.Consent(row.distanceSalesVersion(), row.distanceSalesAcceptedAt(), row.consentIp()));
            PlaceResult placed = orders.place(command); // stok yetmezse burada 409 INSUFFICIENT_STOCK ve her şey geri alınır
            redemptions.redeem(placed.order().id(), ctx.customerId(), toRedemptions(saved)); // limit aşıldıysa 409 PRICE_CHANGED, hepsi geri alınır

            if (store.markProcessing(sessionId) != 1) {
                throw new IllegalStateException("Oturum satırı kilitliyken durum güncellenemedi (tutarsızlık)");
            }
            Map<UUID, Integer> ordered = new LinkedHashMap<>();
            saved.lines().forEach(l -> ordered.merge(l.variantId(), l.quantity(), Integer::sum));
            cart.consume(ctx.customerId(), ctx.guestKey(), ordered);
            return new ConfirmResult(placed.order(), placed.guestAccessToken(), true);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Checkout verisi okunamadı", e);
        }
    }

    // ---------- yardımcılar
    private static ApiException priceChanged() {
        return ApiException.conflict("PRICE_CHANGED",
            "Fiyatlar, kampanyalar ya da kargo ücreti değişti. Lütfen yeni teklifi inceleyip tekrar onaylayın.");
    }

    private static OrderSnapshot.Shipping toShipping(CheckoutQuote q) {
        var s = q.shipping();
        return new OrderSnapshot.Shipping(s.code(), s.name(), s.carrierCode(), s.feeMinor(), s.taxRatePercent(), s.taxMinor(),
            s.estimatedDaysMin(), s.estimatedDaysMax());
    }

    private static List<OrderSnapshot.Item> toItems(CheckoutQuote q, Map<UUID, VariantLookup.VariantInfo> infos) {
        return q.lines().stream().map(l -> new OrderSnapshot.Item(l.variantId(), l.productId(), l.productName(), l.variantName(),
            l.sku(), infos.get(l.variantId()).attributes(), l.quantity(), l.listUnitPriceMinor(), l.unitPriceMinor(),
            l.discountMinor(), l.lineTotalMinor(), l.taxRatePercent(), l.lineTaxMinor())).toList();
    }

    private static OrderSnapshot.Totals toTotals(CheckoutQuote q) {
        var t = q.totals();
        return new OrderSnapshot.Totals(t.itemsSubtotalMinor(), t.discountMinor(), t.shippingMinor(), t.totalMinor(),
            t.taxIncludedMinor(), t.taxBreakdown().stream().map(x -> new OrderSnapshot.Tax(x.ratePercent(), x.taxMinor())).toList(),
            t.currency());
    }

    private static List<OrderSnapshot.Discount> toDiscounts(CheckoutQuote q) {
        return q.discounts() == null ? List.of() : q.discounts().stream()
            .map(d -> new OrderSnapshot.Discount(d.promotionId(), d.name(), d.couponCode(), d.discountMinor())).toList();
    }

    private static List<PromotionRedemptions.Redemption> toRedemptions(CheckoutQuote q) {
        return q.discounts() == null ? List.of() : q.discounts().stream()
            .map(d -> new PromotionRedemptions.Redemption(d.promotionId(), d.name(), d.couponCode(), d.discountMinor())).toList();
    }

    private static void requireNotEmpty(CartAccess.Snapshot snapshot) {
        if (snapshot.isEmpty()) {
            throw ApiException.conflict("CART_EMPTY", "Sepetiniz boş.");
        }
    }

    private static PostalAddress toAddress(AddressInput a) {
        String phone = PhoneNumbers.normalize(a.phone()).orElseThrow(() ->
            ApiException.badRequest("INVALID_PHONE", "Geçerli bir cep telefonu girin (örn. 0532 123 45 67)."));
        String neighborhood = a.neighborhood() == null || a.neighborhood().isBlank() ? null : a.neighborhood().trim();
        return new PostalAddress(a.recipientName().trim(), phone, a.province().trim(), a.district().trim(), neighborhood,
            a.addressLine().trim(), a.postalCode());
    }

    private SessionResponse toResponse(CheckoutStore.Row row) {
        try {
            return new SessionResponse(row.id(), row.status(), row.contactEmail(),
                mapper.readValue(row.shippingAddress(), PostalAddress.class),
                mapper.readValue(row.billingAddress(), PostalAddress.class), row.shippingMethodCode(),
                mapper.readValue(row.quote(), CheckoutQuote.class), row.expiresAt(), row.createdAt());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Checkout verisi okunamadı", e);
        }
    }
}
