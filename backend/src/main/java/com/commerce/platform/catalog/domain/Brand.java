package com.commerce.platform.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "brands")
public class Brand {

    @Id
    private UUID id;
    @Column(nullable = false, length = 200)
    private String name;
    @Column(nullable = false, length = 200)
    private String slug;
    @Column(name = "normalized_name", nullable = false, length = 200)
    private String normalizedName;
    @Column(name = "is_active", nullable = false)
    private boolean active;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Brand() {}

    public Brand(String name) {
        this.id = UUID.randomUUID();
        this.active = true;
        rename(name);
    }

    /** Ad değişince slug ve eşleştirme anahtarı da birlikte güncellenir. */
    public void rename(String name) {
        this.name = name.trim();
        this.slug = BrandNames.slug(name);
        this.normalizedName = BrandNames.normalize(name);
    }

    public void setActive(boolean active) { this.active = active; }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getSlug() { return slug; }
    public String getNormalizedName() { return normalizedName; }
    public boolean isActive() { return active; }
}
