package com.commerce.platform.cart.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** carts / cart_items SQL erişimi. Her metot çağıranın işleminde çalışır. */
@Component
public class CartStore {

    public record Item(UUID variantId, int quantity) {}

    private final JdbcTemplate jdbc;

    CartStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UUID> findGuestCart(String keyHash) {
        return jdbc.query("select id from carts where guest_key_hash = ? and status = 'ACTIVE' and expires_at > now()",
            (rs, i) -> rs.getObject("id", UUID.class), keyHash).stream().findFirst();
    }

    public Optional<UUID> findCustomerCart(UUID customerId) {
        return jdbc.query("select id from carts where customer_id = ? and status = 'ACTIVE'",
            (rs, i) -> rs.getObject("id", UUID.class), customerId).stream().findFirst();
    }

    /** Eşzamanlı çağrılarda güvenli: kısmi benzersiz indeks tek aktif sepete izin verir, diğer istek mevcut olanı okur. */
    public UUID ensureCustomerCart(UUID customerId) {
        jdbc.update("insert into carts (id, customer_id) values (?, ?) on conflict do nothing", UUID.randomUUID(), customerId);
        return findCustomerCart(customerId).orElseThrow();
    }

    public UUID createGuestCart(String keyHash) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into carts (id, guest_key_hash, expires_at) values (?, ?, now() + interval '30 days')", id, keyHash);
        return id;
    }

    /** Satırları id sırasıyla kilitler (iki sepeti birleştirirken kilit sırası tutarlı olsun). Kilitlenenleri döner. */
    public List<UUID> lock(UUID... cartIds) {
        String in = String.join(",", Collections.nCopies(cartIds.length, "?"));
        return jdbc.query("select id from carts where id in (" + in + ") order by id for update",
            (rs, i) -> rs.getObject("id", UUID.class), (Object[]) cartIds);
    }

    public List<Item> items(UUID cartId) {
        return jdbc.query("select variant_id, quantity from cart_items where cart_id = ? order by created_at, id",
            (rs, i) -> new Item(rs.getObject("variant_id", UUID.class), rs.getInt("quantity")), cartId);
    }

    /** Mutlak miktar yazar (yoksa ekler, varsa değiştirir). */
    public void setQuantity(UUID cartId, UUID variantId, int quantity) {
        jdbc.update("""
            insert into cart_items (id, cart_id, variant_id, quantity) values (?, ?, ?, ?)
            on conflict (cart_id, variant_id) do update set quantity = excluded.quantity, updated_at = now()
            """, UUID.randomUUID(), cartId, variantId, quantity);
    }

    public void removeItem(UUID cartId, UUID variantId) {
        jdbc.update("delete from cart_items where cart_id = ? and variant_id = ?", cartId, variantId);
    }

    public void deleteCart(UUID cartId) {
        jdbc.update("delete from carts where id = ?", cartId); // satırlar ON DELETE CASCADE ile gider
    }

    /** Misafir sepetinin süresini uzatır (kayan 30 gün); müşteri sepetinde yalnızca updated_at. */
    public void touch(UUID cartId) {
        jdbc.update("update carts set updated_at = now(), "
            + "expires_at = case when customer_id is null then now() + interval '30 days' else null end where id = ?", cartId);
    }
}
