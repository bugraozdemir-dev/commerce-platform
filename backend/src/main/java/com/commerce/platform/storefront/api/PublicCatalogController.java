package com.commerce.platform.storefront.api;

import com.commerce.platform.shared.PageResponse;
import com.commerce.platform.storefront.application.CatalogQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/catalog")
@Tag(name = "Storefront Catalog")
class PublicCatalogController {

    private final CatalogQueryService catalog;

    PublicCatalogController(CatalogQueryService catalog) {
        this.catalog = catalog;
    }

    @Operation(summary = "Görünür kategoriler (düz liste, parentId ile ağaç kurulur). Pasif kategori ve pasif atanın altındakiler gelmez.")
    @GetMapping("/categories")
    List<CatalogViews.CategoryItem> categories() {
        return catalog.categories();
    }

    @Operation(summary = "Yayında ürünü olan aktif markalar")
    @GetMapping("/brands")
    List<CatalogViews.BrandItem> brands() {
        return catalog.brands();
    }

    @Operation(summary = "Ürün listesi. category (slug, alt kategoriler dahil; bilinmiyorsa 404), brand (slug), q (ad), minPrice/maxPrice (kuruş), inStock, "
        + "sort (newest | price_asc | price_desc | name; aksi 400 INVALID_SORT), page (0'dan), size (en çok 48). Yalnızca yayındaki ürünler; fiyat liste fiyatıdır.")
    @GetMapping("/products")
    PageResponse<CatalogViews.ProductCard> products(@RequestParam(required = false) String category, @RequestParam(required = false) String brand,
                                                    @RequestParam(required = false) String q, @RequestParam(required = false) Long minPrice,
                                                    @RequestParam(required = false) Long maxPrice,
                                                    @RequestParam(defaultValue = "false") boolean inStock,
                                                    @RequestParam(defaultValue = "newest") String sort,
                                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "24") int size) {
        return catalog.products(category, brand, q, minPrice, maxPrice, inStock, sort, page, size);
    }

    @Operation(summary = "Ürün detayı (slug ile): varyantlar (sepete eklenecek kimlikler), görseller, kategoriler. Yayında olmayan/satılabilir varyantı olmayan ürün 404.")
    @GetMapping("/products/{slug}")
    CatalogViews.ProductDetail product(@PathVariable String slug) {
        return catalog.product(slug);
    }
}
