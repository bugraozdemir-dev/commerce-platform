package com.commerce.platform.catalog.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.catalog.api.ImageView;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.ImageUrls;
import com.commerce.platform.storage.ObjectStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Ürün görselleri (ADR-0028). Depolamaya yükleme veritabanı işleminin DIŞINDADIR; kayıt başarısızsa yüklenen nesne silinir. */
@Service
public class ProductImageService {

    private static final Logger log = LoggerFactory.getLogger(ProductImageService.class);
    private static final int MAX_IMAGES = 20;
    private static final RowMapper<ImageView> ROW = (rs, i) -> new ImageView(rs.getObject("id", UUID.class),
        rs.getObject("product_id", UUID.class), rs.getObject("variant_id", UUID.class), rs.getString("alt_text"),
        rs.getInt("sort_order"), ImageUrls.of(rs.getObject("id", UUID.class)));
    private static final String COLUMNS = "id, product_id, variant_id, alt_text, sort_order";

    private final JdbcTemplate jdbc;
    private final ObjectStorage storage;
    private final AdminAuditService audit;
    private final TransactionTemplate tx;

    ProductImageService(JdbcTemplate jdbc, ObjectStorage storage, AdminAuditService audit, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.audit = audit;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public List<ImageView> list(UUID productId) {
        requireProduct(productId);
        return jdbc.query("select " + COLUMNS + " from product_images where product_id = ? order by sort_order, created_at, id", ROW, productId);
    }

    public ImageView upload(AdminPrincipal admin, UUID productId, byte[] content, String altText, UUID variantId) {
        ImageType type = ImageType.detect(content);
        requireProduct(productId);
        if (variantId != null && !exists("select exists(select 1 from product_variants where id = ? and product_id = ?)", variantId, productId)) {
            throw ApiException.badRequest("VARIANT_NOT_FOUND", "Varyant bu ürüne ait değil.");
        }
        Integer count = jdbc.queryForObject("select count(*) from product_images where product_id = ?", Integer.class, productId);
        if (count != null && count >= MAX_IMAGES) {
            throw ApiException.conflict("TOO_MANY_IMAGES", "Bir ürüne en fazla " + MAX_IMAGES + " görsel eklenebilir.");
        }

        String key = "product-images/" + UUID.randomUUID();
        storage.put(key, content, type.contentType());
        UUID id = UUID.randomUUID();
        String alt = clean(altText);
        try {
            tx.executeWithoutResult(status -> {
                Integer next = jdbc.queryForObject("select coalesce(max(sort_order), -1) + 1 from product_images where product_id = ?", Integer.class, productId);
                jdbc.update("insert into product_images (id, product_id, variant_id, storage_key, alt_text, sort_order) values (?, ?, ?, ?, ?, ?)",
                    id, productId, variantId, key, alt, next);
                audit.record(admin, "PRODUCT_IMAGE_ADDED", "PRODUCT", productId.toString(), Map.of("imageId", id.toString()));
            });
        } catch (RuntimeException e) {
            deleteQuietly(key);
            throw e;
        }
        return jdbc.query("select " + COLUMNS + " from product_images where id = ?", ROW, id).get(0);
    }

    @Transactional
    public ImageView update(AdminPrincipal admin, UUID productId, UUID imageId, String altText, int sortOrder) {
        if (jdbc.update("update product_images set alt_text = ?, sort_order = ? where id = ? and product_id = ?",
            clean(altText), sortOrder, imageId, productId) == 0) {
            throw ApiException.notFound("Görsel");
        }
        audit.record(admin, "PRODUCT_IMAGE_UPDATED", "PRODUCT", productId.toString(), Map.of("imageId", imageId.toString()));
        return jdbc.query("select " + COLUMNS + " from product_images where id = ?", ROW, imageId).get(0);
    }

    public void delete(AdminPrincipal admin, UUID productId, UUID imageId) {
        String key = tx.execute(status -> {
            List<String> keys = jdbc.queryForList("delete from product_images where id = ? and product_id = ? returning storage_key",
                String.class, imageId, productId);
            if (keys.isEmpty()) {
                throw ApiException.notFound("Görsel");
            }
            audit.record(admin, "PRODUCT_IMAGE_DELETED", "PRODUCT", productId.toString(), Map.of("imageId", imageId.toString()));
            return keys.get(0);
        });
        deleteQuietly(key); // kayıt zaten silindi; nesne silinemezse yalnızca sahipsiz nesne kalır (Faz 6 temizliği)
    }

    private void requireProduct(UUID productId) {
        if (!exists("select exists(select 1 from products where id = ?)", productId)) {
            throw ApiException.notFound("Ürün");
        }
    }

    private boolean exists(String sql, Object... args) {
        return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, args));
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            log.warn("Görsel nesnesi silinemedi (anahtar {}); sahipsiz nesne kalabilir", key, e);
        }
    }

    private static String clean(String altText) {
        return altText == null || altText.isBlank() ? null : altText.trim();
    }
}
