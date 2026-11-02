package com.commerce.platform.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "customer_addresses")
public class CustomerAddress {

    @Id
    private UUID id;
    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;
    @Column(nullable = false, length = 50)
    private String label;
    @Column(name = "recipient_name", nullable = false, length = 200)
    private String recipientName;
    @Column(nullable = false, length = 16)
    private String phone;
    @Column(nullable = false, length = 100)
    private String province;
    @Column(nullable = false, length = 100)
    private String district;
    @Column(length = 150)
    private String neighborhood;
    @Column(name = "address_line", nullable = false, length = 500)
    private String addressLine;
    @Column(name = "postal_code", length = 5)
    private String postalCode;
    @Column(name = "is_default", nullable = false)
    private boolean defaultAddress;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CustomerAddress() {}

    /** Varsayılan bayrağı kurucuda verilmez; servis, kilit altında ayrı sorgularla yönetir. */
    public CustomerAddress(UUID customerId, String label, String recipientName, String phone, String province,
                           String district, String neighborhood, String addressLine, String postalCode) {
        this.id = UUID.randomUUID();
        this.customerId = customerId;
        update(label, recipientName, phone, province, district, neighborhood, addressLine, postalCode);
    }

    public void update(String label, String recipientName, String phone, String province, String district,
                       String neighborhood, String addressLine, String postalCode) {
        this.label = label;
        this.recipientName = recipientName;
        this.phone = phone;
        this.province = province;
        this.district = district;
        this.neighborhood = neighborhood;
        this.addressLine = addressLine;
        this.postalCode = postalCode;
    }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getCustomerId() { return customerId; }
    public String getLabel() { return label; }
    public String getRecipientName() { return recipientName; }
    public String getPhone() { return phone; }
    public String getProvince() { return province; }
    public String getDistrict() { return district; }
    public String getNeighborhood() { return neighborhood; }
    public String getAddressLine() { return addressLine; }
    public String getPostalCode() { return postalCode; }
    public boolean isDefaultAddress() { return defaultAddress; }
}
