package com.commerce.platform.checkout.application;

import com.commerce.platform.cart.CartAccess;
import com.commerce.platform.checkout.api.*;
import com.commerce.platform.checkout.infrastructure.CheckoutStore;
import com.commerce.platform.identity.CustomerDirectory;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.Hashing;
import com.commerce.platform.shared.PhoneNumbers;
import com.commerce.platform.shared.PostalAddress;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class CheckoutService {

    private final CartAccess cart;
    private final QuoteCalculator calculator;
    private final CheckoutStore store;
    private final CustomerDirectory directory;
    private final ObjectMapper mapper;
    private final int quoteTtlSeconds;

    CheckoutService(CartAccess cart, QuoteCalculator calculator, CheckoutStore store, CustomerDirectory directory,
                    ObjectMapper mapper, @Value("${app.checkout.quote-ttl-minutes:15}") int ttlMinutes) {
        this.cart = cart;
        this.calculator = calculator;
        this.store = store;
        this.directory = directory;
        this.mapper = mapper;
        this.quoteTtlSeconds = ttlMinutes * 60;
    }

    /** Önizleme: kaydedilmez. */
    @Transactional
    public QuoteView quote(CheckoutContext ctx, String shippingMethodCode) {
        CartAccess.Snapshot snapshot = cart.read(ctx.customerId(), ctx.guestKey());
        requireNotEmpty(snapshot);
        return calculator.view(snapshot.items(), shippingMethodCode);
    }

    @Transactional
    public SessionResponse create(CheckoutContext ctx, CreateSessionRequest r) {
        CartAccess.Snapshot snapshot = cart.read(ctx.customerId(), ctx.guestKey());
        requireNotEmpty(snapshot);
        if (snapshot.hasIssues()) {
            throw ApiException.conflict("CART_HAS_ISSUES",
                "Sepetinizdeki bazı ürünler satışta değil ya da stok yetersiz. Sepeti güncelleyin.");
        }
        QuoteView view = calculator.view(snapshot.items(), r.shippingMethodCode());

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

        String guestHash = ctx.customerId() == null ? Hashing.sha256Hex(ctx.guestKey()) : null;
        String ownerKey = ctx.customerId() != null ? "c:" + ctx.customerId() : "g:" + guestHash;
        try {
            String quoteJson = mapper.writeValueAsString(view.quote());
            store.lockOwner(ownerKey);
            store.expireActive(ctx.customerId(), guestHash);
            UUID id = store.insert(ctx.customerId(), guestHash, email, mapper.writeValueAsString(shipping),
                mapper.writeValueAsString(billing), view.selectedShippingCode(), quoteJson, Hashing.sha256Hex(quoteJson),
                view.quote().totals().totalMinor(), view.quote().totals().currency(), quoteTtlSeconds);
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

    // ---------- yardımcılar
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
