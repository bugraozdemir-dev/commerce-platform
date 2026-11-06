package com.commerce.platform.checkout.api;

import com.commerce.platform.cart.GuestCartCookies;
import com.commerce.platform.checkout.application.CheckoutContext;
import com.commerce.platform.checkout.application.CheckoutService;
import com.commerce.platform.checkout.application.CheckoutService.ConfirmResult;
import com.commerce.platform.identity.CustomerPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/** Misafir (CART_KEY çerezi) ve müşteri (oturum) için ortak checkout uçları. */
@RestController
@RequestMapping("/api/v1/checkout")
@Tag(name = "Checkout")
class CheckoutController {

    private final CheckoutService checkout;
    private final GuestCartCookies cookies;

    CheckoutController(CheckoutService checkout, GuestCartCookies cookies) {
        this.checkout = checkout;
        this.cookies = cookies;
    }

    @Operation(summary = "Teklif önizlemesi (kaydedilmez): kalemler, kampanya indirimleri, kargo seçenekleri, KDV dahil toplamlar. "
        + "shippingMethod verilmezse varsayılan bayraklı, yoksa en ucuz yöntem. coupon verilirse sonucu 'coupon' alanında "
        + "(APPLIED | SUPERSEDED | INVALID + neden) gelir. 409: CART_EMPTY, NO_SHIPPING_METHOD; 400: INVALID_SHIPPING_METHOD.")
    @GetMapping("/quote")
    QuoteView quote(@AuthenticationPrincipal CustomerPrincipal me, @RequestParam(required = false) String shippingMethod,
                    @RequestParam(required = false) String coupon, HttpServletRequest req, HttpServletResponse res) {
        CheckoutContext ctx = ctx(me, req);
        QuoteView view = checkout.quote(ctx, shippingMethod, coupon);
        afterCartRead(me, ctx, res);
        return view;
    }

    @Operation(summary = "Checkout oturumu oluştur (teklif 15 dk geçerli; sahibin önceki teklifli oturumu geçersiz olur). "
        + "409: CART_EMPTY, CART_HAS_ISSUES; 400: EMAIL_REQUIRED, ADDRESS_REQUIRED, ADDRESS_AMBIGUOUS, INVALID_PHONE; 404: ADDRESS_NOT_FOUND.")
    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    SessionResponse create(@AuthenticationPrincipal CustomerPrincipal me, @Valid @RequestBody CreateSessionRequest body,
                           HttpServletRequest req, HttpServletResponse res) {
        CheckoutContext ctx = ctx(me, req);
        SessionResponse session = checkout.create(ctx, body);
        afterCartRead(me, ctx, res);
        return session;
    }

    @Operation(summary = "Güncel Ön Bilgilendirme Formu ve Mesafeli Satış Sözleşmesi sürümü. Oturum oluştururken distanceSalesVersion olarak geri gönderilir.")
    @GetMapping("/terms")
    Map<String, String> terms() {
        return Map.of("distanceSalesVersion", checkout.distanceSalesVersion());
    }

    @Operation(summary = "Checkout oturumu. Yalnızca sahibi görür; başkasınınki 404. Süresi dolan teklif EXPIRED döner.")
    @GetMapping("/sessions/{id}")
    SessionResponse get(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable UUID id,
                        HttpServletRequest req, HttpServletResponse res) {
        CheckoutContext ctx = ctx(me, req);
        SessionResponse session = checkout.get(ctx, id);
        afterCartRead(me, ctx, res);
        return session;
    }

    @Operation(summary = "Teklifi siparişe çevir (PENDING_PAYMENT) ve stoğu 30 dk ayır. İlk çağrı 201, tekrarı aynı siparişle 200 (idempotent). "
        + "409: PRICE_CHANGED, QUOTE_EXPIRED, ITEM_UNAVAILABLE, INSUFFICIENT_STOCK (SKU bazlı ayrıntı), SESSION_NOT_CONFIRMABLE. Başkasının oturumu 404.")
    @PostMapping("/sessions/{id}/confirm")
    ResponseEntity<ConfirmResponse> confirm(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable UUID id,
                                            HttpServletRequest req, HttpServletResponse res) {
        CheckoutContext ctx = ctx(me, req);
        ConfirmResult result = checkout.confirm(ctx, id);
        afterCartRead(me, ctx, res);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
            .body(new ConfirmResponse(result.order(), result.guestAccessToken()));
    }

    private CheckoutContext ctx(CustomerPrincipal me, HttpServletRequest req) {
        return new CheckoutContext(me == null ? null : me.getId(), cookies.read(req).orElse(null));
    }

    /** Giriş yapmış müşteride misafir sepeti birleştirilmiş/bayatlamıştır: çerez temizlenir (sepet uçlarıyla aynı kural). */
    private void afterCartRead(CustomerPrincipal me, CheckoutContext ctx, HttpServletResponse res) {
        if (me != null && ctx.guestKey() != null) {
            cookies.clear(res);
        }
    }
}
