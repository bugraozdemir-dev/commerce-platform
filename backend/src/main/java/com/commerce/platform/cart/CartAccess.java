package com.commerce.platform.cart;

import com.commerce.platform.cart.application.CartContext;
import com.commerce.platform.cart.application.CartResult;
import com.commerce.platform.cart.application.CartService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Diğer modüllerin sepeti okuma noktası. Fiyat içermez (fiyat için bkz. pricing). Okuma, misafir sepetinin birleştirilmesini de tetikler. */
@Service
public class CartAccess {

    public record Item(UUID variantId, UUID productId, String productName, String productSlug, String sku,
                       String variantName, int quantity, int availableQuantity, String issue) {}

    public record Snapshot(List<Item> items) {
        public boolean isEmpty() {
            return items.isEmpty();
        }

        public boolean hasIssues() {
            return items.stream().anyMatch(i -> i.issue() != null);
        }
    }

    private final CartService carts;

    CartAccess(CartService carts) {
        this.carts = carts;
    }

    public Snapshot read(UUID customerId, String guestKey) {
        CartResult r = carts.get(new CartContext(customerId, guestKey));
        return new Snapshot(r.cart().items().stream()
            .map(l -> new Item(l.variantId(), l.productId(), l.productName(), l.productSlug(), l.sku(), l.variantName(),
                l.quantity(), l.availableQuantity(), l.issue()))
            .toList());
    }

    /** Sipariş sonrası, sipariş edilen miktarları sepetten düşer. */
    public void consume(UUID customerId, String guestKey, Map<UUID, Integer> ordered) {
        carts.consume(new CartContext(customerId, guestKey), ordered);
    }
}
