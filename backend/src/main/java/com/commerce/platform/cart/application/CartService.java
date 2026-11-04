package com.commerce.platform.cart.application;

import com.commerce.platform.cart.api.CartLine;
import com.commerce.platform.cart.api.CartResponse;
import com.commerce.platform.cart.infrastructure.CartStore;
import com.commerce.platform.catalog.VariantLookup;
import com.commerce.platform.inventory.StockAvailability;
import com.commerce.platform.pricing.PriceQuotes;
import com.commerce.platform.shared.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.*;

@Service
public class CartService {

    static final int MAX_QUANTITY = 99;
    static final int MAX_LINES = 50;
    private static final SecureRandom RANDOM = new SecureRandom();

    private record Resolved(UUID cartId, String newGuestKey, boolean clearGuestKey) {}

    private final CartStore store;
    private final VariantLookup catalog;
    private final PriceQuotes pricing;
    private final StockAvailability stock;

    CartService(CartStore store, VariantLookup catalog, PriceQuotes pricing, StockAvailability stock) {
        this.store = store;
        this.catalog = catalog;
        this.pricing = pricing;
        this.stock = stock;
    }

    @Transactional
    public CartResult get(CartContext ctx) {
        Resolved r = resolve(ctx, false);
        return result(r, r.cartId() == null ? CartResponse.empty() : view(r.cartId()));
    }

    @Transactional
    public CartResult addItem(CartContext ctx, UUID variantId, int quantity) {
        Resolved r = resolve(ctx, true);
        store.lock(r.cartId());
        requireSellable(variantId);

        Map<UUID, Integer> current = quantities(r.cartId());
        int existing = current.getOrDefault(variantId, 0);
        int wanted = existing + quantity;
        if (wanted > MAX_QUANTITY) {
            throw ApiException.conflict("QUANTITY_LIMIT", "Bir üründen en fazla " + MAX_QUANTITY + " adet alabilirsiniz.");
        }
        if (existing == 0 && current.size() >= MAX_LINES) {
            throw ApiException.conflict("CART_LINE_LIMIT", "Sepette en fazla " + MAX_LINES + " farklı ürün olabilir.");
        }
        requireStock(variantId, wanted);
        store.setQuantity(r.cartId(), variantId, wanted);
        store.touch(r.cartId());
        return result(r, view(r.cartId()));
    }

    @Transactional
    public CartResult setQuantity(CartContext ctx, UUID variantId, int quantity) {
        Resolved r = resolve(ctx, false);
        if (r.cartId() == null) {
            throw ApiException.notFound("Sepet kalemi");
        }
        store.lock(r.cartId());
        int existing = quantities(r.cartId()).getOrDefault(variantId, 0);
        if (existing == 0) {
            throw ApiException.notFound("Sepet kalemi");
        }
        if (quantity > existing) { // azaltmak her zaman serbest; artırmak satılabilirlik ve stok ister
            requireSellable(variantId);
            requireStock(variantId, quantity);
        }
        store.setQuantity(r.cartId(), variantId, quantity);
        store.touch(r.cartId());
        return result(r, view(r.cartId()));
    }

    @Transactional
    public CartResult removeItem(CartContext ctx, UUID variantId) {
        Resolved r = resolve(ctx, false);
        if (r.cartId() == null) {
            return result(r, CartResponse.empty());
        }
        store.lock(r.cartId());
        store.removeItem(r.cartId(), variantId);
        store.touch(r.cartId());
        return result(r, view(r.cartId()));
    }

    // ---------- kimlik çözümleme ve birleştirme
    private Resolved resolve(CartContext ctx, boolean createIfMissing) {
        UUID guestCart = ctx.guestKey() == null ? null : store.findGuestCart(hash(ctx.guestKey())).orElse(null);

        if (ctx.customerId() != null) {
            UUID cartId = store.findCustomerCart(ctx.customerId()).orElse(null);
            if (guestCart != null) {
                if (cartId == null) {
                    cartId = store.ensureCustomerCart(ctx.customerId());
                }
                merge(cartId, guestCart);
            } else if (cartId == null && createIfMissing) {
                cartId = store.ensureCustomerCart(ctx.customerId());
            }
            // Misafir çerezi varsa (birleşti ya da bayatladı) artık gereksiz: temizlenir.
            return new Resolved(cartId, null, ctx.guestKey() != null);
        }

        if (guestCart != null) {
            return new Resolved(guestCart, null, false);
        }
        if (createIfMissing) {
            String key = newKey();
            return new Resolved(store.createGuestCart(hash(key)), key, false);
        }
        return new Resolved(null, null, false);
    }

    /** Miktarlar toplanır; 99'a ve stoğa indirilir; satışta olmayanlar atlanır; 50 satır sınırı korunur. */
    private void merge(UUID customerCart, UUID guestCart) {
        List<UUID> locked = store.lock(customerCart, guestCart);
        if (!locked.contains(guestCart)) {
            return; // eşzamanlı başka bir istek zaten birleştirdi
        }
        List<CartStore.Item> guestItems = store.items(guestCart);
        if (!guestItems.isEmpty()) {
            List<UUID> ids = guestItems.stream().map(CartStore.Item::variantId).toList();
            Map<UUID, VariantLookup.VariantInfo> infos = catalog.describe(ids);
            Map<UUID, Integer> available = stock.availableByVariant(ids);
            Map<UUID, Integer> mine = quantities(customerCart);

            for (CartStore.Item g : guestItems) {
                VariantLookup.VariantInfo info = infos.get(g.variantId());
                if (info == null || !info.sellable()) {
                    continue;
                }
                int existing = mine.getOrDefault(g.variantId(), 0);
                if (existing == 0 && mine.size() >= MAX_LINES) {
                    continue;
                }
                int target = Math.min(Math.min(existing + g.quantity(), MAX_QUANTITY), available.getOrDefault(g.variantId(), 0));
                if (target > existing) {
                    store.setQuantity(customerCart, g.variantId(), target);
                    mine.put(g.variantId(), target);
                }
            }
            store.touch(customerCart);
        }
        store.deleteCart(guestCart);
    }

    // ---------- görünüm
    private CartResponse view(UUID cartId) {
        List<CartStore.Item> items = store.items(cartId);
        if (items.isEmpty()) {
            return CartResponse.empty();
        }
        List<UUID> ids = items.stream().map(CartStore.Item::variantId).toList();
        Map<UUID, VariantLookup.VariantInfo> infos = catalog.describe(ids);
        Map<UUID, PriceQuotes.UnitPrice> prices = pricing.unitPrices(ids);
        Map<UUID, Integer> available = stock.availableByVariant(ids);

        List<CartLine> lines = new ArrayList<>();
        long subtotal = 0;
        int count = 0;
        boolean hasIssues = false;
        String currency = "TRY";
        for (CartStore.Item item : items) {
            VariantLookup.VariantInfo info = infos.get(item.variantId());
            PriceQuotes.UnitPrice price = prices.get(item.variantId());
            if (info == null || price == null) {
                continue; // FK nedeniyle olağan dışı; satır gösterilmez
            }
            int avail = available.getOrDefault(item.variantId(), 0);
            String issue = !info.sellable() ? "UNAVAILABLE"
                : avail <= 0 ? "OUT_OF_STOCK"
                : item.quantity() > avail ? "INSUFFICIENT_STOCK" : null;
            long lineTotal = price.finalPriceMinor() * item.quantity();
            lines.add(new CartLine(info.variantId(), info.productId(), info.productName(), info.productSlug(), info.sku(),
                info.variantName(), info.attributes(), item.quantity(), price.finalPriceMinor(), lineTotal, avail, issue));
            count += item.quantity();
            if (!"UNAVAILABLE".equals(issue)) {
                subtotal += lineTotal;
            }
            hasIssues |= issue != null;
            currency = price.currency();
        }
        return new CartResponse(lines, count, subtotal, currency, hasIssues);
    }

    // ---------- yardımcılar
    private void requireSellable(UUID variantId) {
        VariantLookup.VariantInfo info = catalog.describe(List.of(variantId)).get(variantId);
        if (info == null) {
            throw ApiException.notFound("Ürün");
        }
        if (!info.sellable()) {
            throw ApiException.conflict("VARIANT_UNAVAILABLE", "Bu ürün şu anda satışta değil.");
        }
    }

    private void requireStock(UUID variantId, int wanted) {
        int available = stock.availableByVariant(List.of(variantId)).getOrDefault(variantId, 0);
        if (wanted > available) {
            throw ApiException.conflict("INSUFFICIENT_STOCK",
                available <= 0 ? "Bu ürün şu anda stokta yok." : "Stokta yalnızca " + available + " adet var.");
        }
    }

    private Map<UUID, Integer> quantities(UUID cartId) {
        Map<UUID, Integer> map = new HashMap<>();
        store.items(cartId).forEach(i -> map.put(i.variantId(), i.quantity()));
        return map;
    }

    private static CartResult result(Resolved r, CartResponse cart) {
        return new CartResult(cart, r.newGuestKey(), r.clearGuestKey());
    }

    private static String newKey() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String key) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Sipariş sonrası: yalnızca sipariş edilen miktarlar sepetten düşülür (sonradan eklenenler kalır). */
    @Transactional
    public void consume(CartContext ctx, Map<UUID, Integer> ordered) {
        Resolved r = resolve(ctx, false);
        if (r.cartId() == null) {
            return;
        }
        store.lock(r.cartId());
        Map<UUID, Integer> current = quantities(r.cartId());
        ordered.forEach((variantId, quantity) -> {
            int left = current.getOrDefault(variantId, 0) - quantity;
            if (left > 0) {
                store.setQuantity(r.cartId(), variantId, left);
            } else {
                store.removeItem(r.cartId(), variantId);
            }
        });
        store.touch(r.cartId());
    }
}
