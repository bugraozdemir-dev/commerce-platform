package com.commerce.platform.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "warehouses")
public class Warehouse {

    @Id
    private UUID id;
    @Column(nullable = false, updatable = false, length = 20)
    private String code;
    @Column(nullable = false, length = 200)
    private String name;
    @Column(length = 100)
    private String city;
    @Column(name = "address_line", length = 500)
    private String addressLine;
    @Column(name = "is_active", nullable = false)
    private boolean active;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Warehouse() {}

    public Warehouse(String code, String name, String city, String addressLine) {
        this.id = UUID.randomUUID();
        this.code = code;
        update(name, city, addressLine, true);
    }

    public void update(String name, String city, String addressLine, boolean active) {
        this.name = name;
        this.city = city;
        this.addressLine = addressLine;
        this.active = active;
    }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getCity() { return city; }
    public String getAddressLine() { return addressLine; }
    public boolean isActive() { return active; }
}
