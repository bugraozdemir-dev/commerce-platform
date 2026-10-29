package com.commerce.platform.catalog.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "products")
public class Product {

    @Id
    private UUID id;
    @Column(nullable = false, length = 300)
    private String name;
    @Column(nullable = false, length = 300)
    private String slug;
    @Column(length = 10000)
    private String description;
    @Column(name = "brand_id")
    private UUID brandId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProductStatus status;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "product_categories", joinColumns = @JoinColumn(name = "product_id"))
    @Column(name = "category_id")
    private Set<UUID> categoryIds = new HashSet<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Product() {}

    public Product(String name, String slug, String description, UUID brandId) {
        this.id = UUID.randomUUID();
        this.status = ProductStatus.DRAFT;
        update(name, slug, description, brandId, ProductStatus.DRAFT);
    }

    public void update(String name, String slug, String description, UUID brandId, ProductStatus status) {
        this.name = name;
        this.slug = slug;
        this.description = description;
        this.brandId = brandId;
        this.status = status;
    }

    public void replaceCategories(Collection<UUID> ids) {
        categoryIds.clear();
        if (ids != null) {
            categoryIds.addAll(ids);
        }
    }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getSlug() { return slug; }
    public String getDescription() { return description; }
    public UUID getBrandId() { return brandId; }
    public ProductStatus getStatus() { return status; }
    public Set<UUID> getCategoryIds() { return categoryIds; }
    public Instant getCreatedAt() { return createdAt; }
}
