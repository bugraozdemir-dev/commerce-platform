package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.commerce.platform.catalog.domain.*;
import com.commerce.platform.inventory.domain.Warehouse;
import com.commerce.platform.inventory.domain.WarehouseRepository;
import com.commerce.platform.storage.ObjectStorage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, InMemoryStorageConfig.class})
class PublicCatalogIT {

    private static final String API = "/api/v1/catalog";
    private static final String ADMIN = "/api/v1/admin/catalog/products/";
    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0};
    private static final byte[] WEBP = {0x52, 0x49, 0x46, 0x46, 0, 0, 0, 0, 0x57, 0x45, 0x42, 0x50};

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProductRepository products;
    @Autowired ProductVariantRepository variants;
    @Autowired CategoryRepository categories;
    @Autowired WarehouseRepository warehouses;
    @Autowired AdminUserRepository adminUsers;
    @Autowired PasswordEncoder encoder;
    @Autowired InMemoryStorageConfig.InMemoryObjectStorage storage;

    String s;
    UUID warehouseId;

    @BeforeEach
    void setUp() {
        s = UUID.randomUUID().toString().substring(0, 8);
        warehouseId = warehouses.save(new Warehouse("C" + s.toUpperCase(), "Depo " + s, "İstanbul", null)).getId();
    }

    // ---------- veri yardımcıları
    private Category category(String name, UUID parent, boolean active) {
        return categories.save(new Category(name + " " + s, name.toLowerCase().replace(' ', '-') + "-" + s, parent, 0, active));
    }

    private UUID product(String name, ProductStatus status, UUID categoryId) {
        String slug = "pc-" + UUID.randomUUID().toString().substring(0, 12);
        Product p = new Product(name, slug, "Açıklama " + name, null);
        p.update(name, slug, "Açıklama " + name, null, status);
        if (categoryId != null) {
            p.replaceCategories(List.of(categoryId));
        }
        return products.save(p).getId();
    }

    private UUID variant(UUID productId, long price, Long compareAt, int onHand) {
        String v = UUID.randomUUID().toString().substring(0, 8);
        UUID id = variants.save(new ProductVariant(productId, "PC-" + v, "Varyant " + v, Map.of("renk", "Mavi"), price, compareAt,
            new BigDecimal("20"), null, null)).getId();
        if (onHand > 0) {
            jdbc.update("insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved) values (?, ?, ?, ?, 0)",
                UUID.randomUUID(), id, warehouseId, onHand);
        }
        return id;
    }

    private UUID image(UUID productId, UUID variantId, int sort, byte[] bytes, String contentType) {
        UUID id = UUID.randomUUID();
        String key = "product-images/" + id;
        storage.objects.put(key, new ObjectStorage.StoredObject(bytes, contentType));
        jdbc.update("insert into product_images (id, product_id, variant_id, storage_key, alt_text, sort_order) values (?, ?, ?, ?, ?, ?)",
            id, productId, variantId, key, "Alt " + sort, sort);
        return id;
    }

    private String slugOf(UUID productId) {
        return jdbc.queryForObject("select slug from products where id = ?", String.class, productId);
    }

    private ResultActions list(Category c, String extra) throws Exception {
        return mvc.perform(get(API + "/products?category=" + c.getSlug() + extra));
    }

    private AdminPrincipal admin(AdminRole role) {
        return AdminPrincipal.from(adminUsers.save(new AdminUser("pc-" + UUID.randomUUID() + "@example.com", encoder.encode("not-used-password-1"), role)));
    }

    // ---------- görünürlük ve kart
    @Test
    void onlyActiveProductsWithAnActiveVariantAreListed() throws Exception {
        Category c = category("Görünürlük", null, true);
        UUID visible = product("Görünen", ProductStatus.ACTIVE, c.getId());
        variant(visible, 10000, null, 5);
        variant(product("Taslak", ProductStatus.DRAFT, c.getId()), 10000, null, 5);
        variant(product("Arşiv", ProductStatus.ARCHIVED, c.getId()), 10000, null, 5);
        UUID inactiveOnly = product("Pasif varyantlı", ProductStatus.ACTIVE, c.getId());
        UUID pv = variant(inactiveOnly, 10000, null, 5);
        jdbc.update("update product_variants set status = 'INACTIVE' where id = ?", pv);
        product("Varyantsız", ProductStatus.ACTIVE, c.getId());

        list(c, "").andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].slug").value(slugOf(visible)));
    }

    @Test
    void theCardShowsTheCheapestVariantPriceBrandStockAndTheFirstImage() throws Exception {
        Category c = category("Kart", null, true);
        UUID p = product("Kartlı ürün", ProductStatus.ACTIVE, c.getId());
        variant(p, 20000, null, 0);
        variant(p, 15000, 18000L, 4);
        UUID brandId = UUID.randomUUID();
        jdbc.update("insert into brands (id, name, slug, normalized_name, is_active) values (?, ?, ?, ?, true)", brandId, "Marka " + s, "marka-" + s, "marka" + s);
        jdbc.update("update products set brand_id = ? where id = ?", brandId, p);
        image(p, null, 2, PNG, "image/png");
        UUID first = image(p, null, 1, PNG, "image/png");

        list(c, "").andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].priceMinor").value(15000)).andExpect(jsonPath("$.items[0].compareAtPriceMinor").value(18000))
            .andExpect(jsonPath("$.items[0].currency").value("TRY")).andExpect(jsonPath("$.items[0].inStock").value(true))
            .andExpect(jsonPath("$.items[0].brand").value("Marka " + s)).andExpect(jsonPath("$.items[0].brandSlug").value("marka-" + s))
            .andExpect(jsonPath("$.items[0].imageUrl").value("/api/v1/catalog/images/" + first)).andExpect(jsonPath("$.items[0].imageAlt").value("Alt 1"));

        mvc.perform(get(API + "/products?category=" + c.getSlug() + "&brand=marka-" + s)).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(API + "/products?category=" + c.getSlug() + "&brand=baska")).andExpect(jsonPath("$.totalElements").value(0));
        jdbc.update("update brands set is_active = false where id = ?", brandId);
        list(c, "").andExpect(jsonPath("$.items[0].brand").doesNotExist()); // pasif markanın adı gösterilmez
        mvc.perform(get(API + "/brands")).andExpect(jsonPath("$[?(@.slug=='marka-" + s + "')]").isEmpty());
    }

    // ---------- kategori
    @Test
    void categoryFiltersIncludeDescendantsAndInactiveBranchesAreHidden() throws Exception {
        Category parent = category("Ana", null, true);
        Category child = category("Alt", parent.getId(), true);
        Category hiddenParent = category("Gizli ana", null, false);
        Category underHidden = category("Gizli altı", hiddenParent.getId(), true);
        UUID inChild = product("Alt kategoride", ProductStatus.ACTIVE, child.getId());
        variant(inChild, 10000, null, 1);
        variant(product("Gizli dalda", ProductStatus.ACTIVE, underHidden.getId()), 10000, null, 1);

        list(parent, "").andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].slug").value(slugOf(inChild)));
        list(child, "").andExpect(jsonPath("$.totalElements").value(1));
        list(hiddenParent, "").andExpect(status().isNotFound());
        list(underHidden, "").andExpect(status().isNotFound());
        mvc.perform(get(API + "/products?category=yok-" + s)).andExpect(status().isNotFound());

        mvc.perform(get(API + "/categories")).andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.slug=='" + parent.getSlug() + "')]").isNotEmpty())
            .andExpect(jsonPath("$[?(@.slug=='" + child.getSlug() + "')].parentId").value(parent.getId().toString()))
            .andExpect(jsonPath("$[?(@.slug=='" + hiddenParent.getSlug() + "')]").isEmpty())
            .andExpect(jsonPath("$[?(@.slug=='" + underHidden.getSlug() + "')]").isEmpty());
    }

    // ---------- arama, fiyat, sıralama, sayfalama, stok
    @Test
    void searchMatchesNamesLiterallyAndWildcardsAreEscaped() throws Exception {
        Category c = category("Arama", null, true);
        variant(product("Kırmızı Çanta " + s, ProductStatus.ACTIVE, c.getId()), 10000, null, 1);
        variant(product("Mavi Cüzdan", ProductStatus.ACTIVE, c.getId()), 10000, null, 1);

        list(c, "&q=" + s).andExpect(jsonPath("$.totalElements").value(1));
        list(c, "&q=cüzdan").andExpect(jsonPath("$.totalElements").value(1));
        list(c, "&q=%25").andExpect(jsonPath("$.totalElements").value(0));  // '%' joker değil
        list(c, "&q=_").andExpect(jsonPath("$.totalElements").value(0));
        list(c, "&q=" + "x".repeat(300)).andExpect(status().isOk());
    }

    @Test
    void priceFilterSortingAndPaginationWork() throws Exception {
        Category c = category("Fiyat", null, true);
        variant(product("B ürün", ProductStatus.ACTIVE, c.getId()), 2000, null, 1);
        variant(product("A ürün", ProductStatus.ACTIVE, c.getId()), 3000, null, 1);
        variant(product("C ürün", ProductStatus.ACTIVE, c.getId()), 1000, null, 1);

        list(c, "&sort=price_desc").andExpect(jsonPath("$.items[0].priceMinor").value(3000)).andExpect(jsonPath("$.items[2].priceMinor").value(1000));
        list(c, "&sort=price_asc").andExpect(jsonPath("$.items[0].priceMinor").value(1000));
        list(c, "&sort=name").andExpect(jsonPath("$.items[0].name").value("A ürün"));
        list(c, "&minPrice=1500&maxPrice=2500").andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].priceMinor").value(2000));
        list(c, "&sort=price_asc&size=2&page=1").andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2))
            .andExpect(jsonPath("$.totalElements").value(3)).andExpect(jsonPath("$.items[0].priceMinor").value(3000));
        list(c, "&size=1000").andExpect(jsonPath("$.size").value(48));
        list(c, "&sort=bozuk").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SORT"));
        list(c, "&minPrice=-1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PRICE_FILTER"));
    }

    @Test
    void theInStockFilterIgnoresReservedAndInactiveWarehouseStock() throws Exception {
        Category c = category("Stok", null, true);
        UUID inStock = product("Stokta", ProductStatus.ACTIVE, c.getId());
        variant(inStock, 1000, null, 5);
        variant(product("Hiç yok", ProductStatus.ACTIVE, c.getId()), 1000, null, 0);
        UUID reserved = product("Rezerve", ProductStatus.ACTIVE, c.getId());
        UUID rv = variant(reserved, 1000, null, 3);
        jdbc.update("update inventory_items set reserved = 3 where variant_id = ?", rv);

        list(c, "").andExpect(jsonPath("$.totalElements").value(3));
        list(c, "&inStock=true").andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].slug").value(slugOf(inStock)));

        jdbc.update("update warehouses set is_active = false where id = ?", warehouseId);
        list(c, "&inStock=true").andExpect(jsonPath("$.totalElements").value(0));
    }

    // ---------- detay
    @Test
    void theDetailCarriesActiveVariantsStockFlagsOrderedImagesAndVisibleCategories() throws Exception {
        Category c = category("Detay", null, true);
        UUID p = product("Detaylı ürün", ProductStatus.ACTIVE, c.getId());
        UUID v1 = variant(p, 10000, null, 10);
        variant(p, 12000, 15000L, 3);
        UUID inactive = variant(p, 9000, null, 5);
        jdbc.update("update product_variants set status = 'INACTIVE' where id = ?", inactive);
        image(p, null, 2, PNG, "image/png");
        image(p, v1, 1, JPEG, "image/jpeg");

        mvc.perform(get(API + "/products/" + slugOf(p))).andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("Detaylı ürün")).andExpect(jsonPath("$.description").value("Açıklama Detaylı ürün"))
            .andExpect(jsonPath("$.variants.length()").value(2))
            .andExpect(jsonPath("$.variants[0].id").value(v1.toString())).andExpect(jsonPath("$.variants[0].attributes.renk").value("Mavi"))
            .andExpect(jsonPath("$.variants[0].inStock").value(true)).andExpect(jsonPath("$.variants[0].lowStock").value(false))
            .andExpect(jsonPath("$.variants[1].lowStock").value(true)).andExpect(jsonPath("$.variants[1].compareAtPriceMinor").value(15000))
            .andExpect(jsonPath("$.images.length()").value(2)).andExpect(jsonPath("$.images[0].alt").value("Alt 1"))
            .andExpect(jsonPath("$.images[0].variantId").value(v1.toString()))
            .andExpect(jsonPath("$.categories[0].slug").value(c.getSlug())).andExpect(jsonPath("$.updatedAt").exists());
    }

    @Test
    void unpublishedAndUnsellableProductsAre404() throws Exception {
        UUID draft = product("Taslak detay", ProductStatus.DRAFT, null);
        variant(draft, 1000, null, 1);
        UUID noVariant = product("Varyantsız detay", ProductStatus.ACTIVE, null);
        UUID allInactive = product("Hepsi pasif", ProductStatus.ACTIVE, null);
        jdbc.update("update product_variants set status = 'INACTIVE' where id = ?", variant(allInactive, 1000, null, 1));

        for (UUID id : new UUID[] {draft, noVariant, allInactive}) {
            mvc.perform(get(API + "/products/" + slugOf(id))).andExpect(status().isNotFound());
        }
        mvc.perform(get(API + "/products/yok-" + s)).andExpect(status().isNotFound());
    }

    // ---------- görsel yayını
    @Test
    void imagesAreServedWithCachingHeadersOnlyForPublishedProducts() throws Exception {
        UUID p = product("Görselli", ProductStatus.ACTIVE, null);
        variant(p, 1000, null, 1);
        UUID img = image(p, null, 0, PNG, "image/png");
        UUID weird = image(p, null, 1, PNG, "text/html"); // beklenmeyen tür asla olduğu gibi sunulmaz

        mvc.perform(get(API + "/images/" + img)).andExpect(status().isOk()).andExpect(header().string("Content-Type", "image/png"))
            .andExpect(header().string("Cache-Control", "public, max-age=31536000, immutable"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff")).andExpect(header().string("ETag", "\"" + img + "\""));
        mvc.perform(get(API + "/images/" + img).header("If-None-Match", "\"" + img + "\"")).andExpect(status().isNotModified());
        mvc.perform(get(API + "/images/" + weird)).andExpect(header().string("Content-Type", "application/octet-stream"));

        storage.objects.remove("product-images/" + img);
        mvc.perform(get(API + "/images/" + img)).andExpect(status().isNotFound());   // nesne kayıp
        mvc.perform(get(API + "/images/" + weird)).andExpect(status().isOk());
        jdbc.update("update products set status = 'DRAFT' where id = ?", p);
        mvc.perform(get(API + "/images/" + weird)).andExpect(status().isNotFound());  // taslak ürünün görseli sızmaz
        mvc.perform(get(API + "/images/" + UUID.randomUUID())).andExpect(status().isNotFound());
    }

    // ---------- admin görsel yönetimi
    private ResultActions upload(AdminPrincipal who, UUID productId, byte[] bytes, String alt, UUID variantId) throws Exception {
        var request = multipart(ADMIN + productId + "/images").file(new MockMultipartFile("file", "x.bin", "application/octet-stream", bytes));
        if (alt != null) {
            request.param("altText", alt);
        }
        if (variantId != null) {
            request.param("variantId", variantId.toString());
        }
        return mvc.perform(request.with(user(who)).with(csrf()));
    }

    @Test
    void adminsUploadReorderAndDeleteImagesAndTheStorefrontShowsThem() throws Exception {
        AdminPrincipal owner = admin(AdminRole.OWNER);
        UUID p = product("Yüklemeli", ProductStatus.ACTIVE, null);
        UUID v = variant(p, 1000, null, 1);

        String firstJson = upload(owner, p, PNG, "  Ön yüz  ", null).andExpect(status().isCreated())
            .andExpect(jsonPath("$.altText").value("Ön yüz")).andExpect(jsonPath("$.sortOrder").value(0))
            .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.startsWith("/api/v1/catalog/images/")))
            .andReturn().getResponse().getContentAsString();
        UUID first = UUID.fromString(json.readTree(firstJson).get("id").asText());
        UUID second = UUID.fromString(json.readTree(upload(owner, p, JPEG, null, v).andExpect(status().isCreated())
            .andExpect(jsonPath("$.sortOrder").value(1)).andReturn().getResponse().getContentAsString()).get("id").asText());
        upload(owner, p, WEBP, "web", null).andExpect(status().isCreated());

        String key = jdbc.queryForObject("select storage_key from product_images where id = ?", String.class, first);
        assertThat(key).startsWith("product-images/");
        assertThat(storage.objects.get(key).contentType()).isEqualTo("image/png"); // tür içerikten belirlenir, istemcinin beyanından değil

        mvc.perform(get(API + "/products/" + slugOf(p))).andExpect(jsonPath("$.images.length()").value(3)).andExpect(jsonPath("$.images[0].id").value(first.toString()));
        mvc.perform(put(ADMIN + p + "/images/" + second).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"altText\":\"Yeni\",\"sortOrder\":0}")).andExpect(status().isOk()).andExpect(jsonPath("$.altText").value("Yeni"));
        mvc.perform(get(ADMIN.substring(0, ADMIN.length() - 1) + "/" + p + "/images").with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(3));

        mvc.perform(delete(ADMIN + p + "/images/" + first).with(user(owner)).with(csrf())).andExpect(status().isNoContent());
        assertThat(storage.objects).doesNotContainKey(key);
        assertThat(jdbc.queryForObject("select count(*) from product_images where id = ?", Integer.class, first)).isZero();
        mvc.perform(delete(ADMIN + p + "/images/" + first).with(user(owner)).with(csrf())).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("select count(*) from admin_audit_log where action like 'PRODUCT_IMAGE_%' and resource_id = ?", Integer.class, p.toString()))
            .isGreaterThanOrEqualTo(5);
    }

    @Test
    void uploadsAreValidatedByContentAndRoleAndLimited() throws Exception {
        AdminPrincipal owner = admin(AdminRole.OWNER);
        UUID p = product("Kurallı", ProductStatus.ACTIVE, null);
        UUID other = product("Başka ürün", ProductStatus.ACTIVE, null);
        UUID foreignVariant = variant(other, 1000, null, 1);

        upload(owner, p, "<html>bu bir resim değil</html>".getBytes(), null, null).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_IMAGE_TYPE"));
        upload(owner, p, new byte[] {0x25, 0x50, 0x44, 0x46, 0x2D, 1}, null, null).andExpect(status().isBadRequest()); // PDF kabul edilmez
        upload(owner, p, PNG, null, foreignVariant).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VARIANT_NOT_FOUND"));
        upload(owner, UUID.randomUUID(), PNG, null, null).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("select count(*) from product_images where product_id = ?", Integer.class, p)).isZero();

        upload(admin(AdminRole.SUPPORT), p, PNG, null, null).andExpect(status().isForbidden());
        upload(admin(AdminRole.ORDER_MANAGER), p, PNG, null, null).andExpect(status().isForbidden());
        upload(admin(AdminRole.CATALOG_MANAGER), p, PNG, null, null).andExpect(status().isCreated());
        mvc.perform(multipart(ADMIN + p + "/images").file(new MockMultipartFile("file", "x.png", "image/png", PNG)).with(user(owner)))
            .andExpect(status().isForbidden()); // CSRF yok

        for (int i = 1; i < 20; i++) {
            image(p, null, i, PNG, "image/png");
        }
        upload(owner, p, PNG, null, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TOO_MANY_IMAGES"));
    }
}
