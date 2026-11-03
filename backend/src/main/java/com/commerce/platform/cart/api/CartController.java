package com.commerce.platform.cart.api;

import com.commerce.platform.cart.GuestCartCookies;
import com.commerce.platform.cart.application.CartContext;
import com.commerce.platform.cart.application.CartResult;
import com.commerce.platform.cart.application.CartService;
import com.commerce.platform.identity.CustomerPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Misafir (CART_KEY çerezi) ve giriş yapmış müşteri (oturum) için ortak sepet uçları. */
@RestController
@RequestMapping("/api/v1/cart")
@Tag(name = "Cart")
class CartController {

    private final CartService cart;
    private final GuestCartCookies cookie;

    CartController(CartService cart, GuestCartCookies cookie) {
        this.cart = cart;
        this.cookie = cookie;
    }

    @Operation(summary = "Sepetim. Hem oturum hem CART_KEY varsa misafir sepeti otomatik birleştirilir ve çerez silinir.")
    @GetMapping
    CartResponse get(@AuthenticationPrincipal CustomerPrincipal me, HttpServletRequest req, HttpServletResponse res) {
        return respond(cart.get(ctx(me, req)), res);
    }

    @Operation(summary = "Sepete ekle (mevcut miktara eklenir). 409: INSUFFICIENT_STOCK, VARIANT_UNAVAILABLE, QUANTITY_LIMIT, CART_LINE_LIMIT. 404: varyant yok.")
    @PostMapping("/items")
    CartResponse add(@AuthenticationPrincipal CustomerPrincipal me, @Valid @RequestBody AddItemRequest body,
                     HttpServletRequest req, HttpServletResponse res) {
        return respond(cart.addItem(ctx(me, req), body.variantId(), body.quantity()), res);
    }

    @Operation(summary = "Satır miktarını ayarla (1-99). Sepette olmayan varyant için 404.")
    @PutMapping("/items/{variantId}")
    CartResponse setQuantity(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable UUID variantId,
                             @Valid @RequestBody SetQuantityRequest body, HttpServletRequest req, HttpServletResponse res) {
        return respond(cart.setQuantity(ctx(me, req), variantId, body.quantity()), res);
    }

    @Operation(summary = "Satırı sepetten çıkar (satır yoksa da başarılı)")
    @DeleteMapping("/items/{variantId}")
    CartResponse remove(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable UUID variantId,
                        HttpServletRequest req, HttpServletResponse res) {
        return respond(cart.removeItem(ctx(me, req), variantId), res);
    }

    private CartContext ctx(CustomerPrincipal me, HttpServletRequest req) {
        return new CartContext(me == null ? null : me.getId(), cookie.read(req).orElse(null));
    }

    private CartResponse respond(CartResult result, HttpServletResponse res) {
        if (result.newGuestKey() != null) {
            cookie.write(res, result.newGuestKey());
        } else if (result.clearGuestKey()) {
            cookie.clear(res);
        }
        return result.cart();
    }
}
