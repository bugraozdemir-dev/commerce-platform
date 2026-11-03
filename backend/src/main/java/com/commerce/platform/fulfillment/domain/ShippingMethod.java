package com.commerce.platform.fulfillment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shipping_methods")
public class ShippingMethod {

    @Id
    private UUID id;
    @Column(nullable = false, updatable = false, length = 30)
    private String code;
    @Column(nullable = false, length = 100)
    private String name;
    @Column(name = "carrier_code", nullable = false, length = 30)
    private String carrierCode;
    /** KDV dahil taban ücret, kuruş. */
    @Column(name = "base_fee_minor", nullable = false)
    private long baseFeeMinor;
    /** Ara toplam bu tutara ulaşınca ücret 0 olur. Null: ücretsiz kargo yok. */
    @Column(name = "free_threshold_minor")
    private Long freeThresholdMinor;
    @Column(nullable = false, length = 3)
    private String currency = "TRY";
    @Column(name = "tax_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRatePercent;
    @Column(name = "estimated_days_min", nullable = false)
    private int estimatedDaysMin;
    @Column(name = "estimated_days_max", nullable = false)
    private int estimatedDaysMax;
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
    @Column(name = "is_active", nullable = false)
    private boolean active;
    @Column(name = "is_default", nullable = false)
    private boolean defaultMethod;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ShippingMethod() {}

    public ShippingMethod(String code, String name, String carrierCode, long baseFeeMinor, Long freeThresholdMinor,
                          BigDecimal taxRatePercent, int estimatedDaysMin, int estimatedDaysMax, int sortOrder,
                          boolean active, boolean defaultMethod) {
        this.id = UUID.randomUUID();
        this.code = code;
        update(name, carrierCode, baseFeeMinor, freeThresholdMinor, taxRatePercent, estimatedDaysMin, estimatedDaysMax,
            sortOrder, active, defaultMethod);
    }

    public void update(String name, String carrierCode, long baseFeeMinor, Long freeThresholdMinor, BigDecimal taxRatePercent,
                       int estimatedDaysMin, int estimatedDaysMax, int sortOrder, boolean active, boolean defaultMethod) {
        this.name = name;
        this.carrierCode = carrierCode;
        this.baseFeeMinor = baseFeeMinor;
        this.freeThresholdMinor = freeThresholdMinor;
        this.taxRatePercent = taxRatePercent;
        this.estimatedDaysMin = estimatedDaysMin;
        this.estimatedDaysMax = estimatedDaysMax;
        this.sortOrder = sortOrder;
        this.active = active;
        this.defaultMethod = defaultMethod;
    }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getCarrierCode() { return carrierCode; }
    public long getBaseFeeMinor() { return baseFeeMinor; }
    public Long getFreeThresholdMinor() { return freeThresholdMinor; }
    public String getCurrency() { return currency; }
    public BigDecimal getTaxRatePercent() { return taxRatePercent; }
    public int getEstimatedDaysMin() { return estimatedDaysMin; }
    public int getEstimatedDaysMax() { return estimatedDaysMax; }
    public int getSortOrder() { return sortOrder; }
    public boolean isActive() { return active; }
    public boolean isDefaultMethod() { return defaultMethod; }
}
