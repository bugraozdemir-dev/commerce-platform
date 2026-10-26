package com.commerce.platform.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "product_variants")
public class ProductVariant {

    @Id
    private UUID id;
    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;
    @Column(nullable = false, updatable = false, length = 64)
    private String sku;
    @Column(nullable = false, length = 200)
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private Map<String, String> attributes = new HashMap<>();

    /** KDV dahil satış fiyatı, kuruş cinsinden. */
    @Column(name = "price_minor", nullable = false)
    private long priceMinor;
    @Column(name = "compare_at_price_minor")
    private Long compareAtPriceMinor;
    @Column(nullable = false, length = 3)
    private String currency = "TRY";
    @Column(name = "tax_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRatePercent;
    @Column(length = 64)
    private String barcode;
    @Column(name = "weight_grams")
    private Integer weightGrams;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VariantStatus status = VariantStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ProductVariant() {}

    public ProductVariant(UUID productId, String sku, String name, Map<String, String> attributes, long priceMinor,
                          Long compareAtPriceMinor, BigDecimal taxRatePercent, String barcode, Integer weightGrams) {
        this.id = UUID.randomUUID();
        this.productId = productId;
        this.sku = sku;
        update(name, attributes, priceMinor, compareAtPriceMinor, taxRatePercent, barcode, weightGrams, VariantStatus.ACTIVE);
    }

    public void update(String name, Map<String, String> attributes, long priceMinor, Long compareAtPriceMinor,
                       BigDecimal taxRatePercent, String barcode, Integer weightGrams, VariantStatus status) {
        this.name = name;
        this.attributes = attributes == null ? new HashMap<>() : new HashMap<>(attributes);
        this.priceMinor = priceMinor;
        this.compareAtPriceMinor = compareAtPriceMinor;
        this.taxRatePercent = taxRatePercent;
        this.barcode = barcode;
        this.weightGrams = weightGrams;
        this.status = status;
    }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getProductId() { return productId; }
    public String getSku() { return sku; }
    public String getName() { return name; }
    public Map<String, String> getAttributes() { return attributes; }
    public long getPriceMinor() { return priceMinor; }
    public Long getCompareAtPriceMinor() { return compareAtPriceMinor; }
    public String getCurrency() { return currency; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public String getBarcode() { return barcode; }
    public Integer getWeightGrams() { return weightGrams; }
    public VariantStatus getStatus() { return status; }
}
