package com.commerce.platform.identity.application;

import com.commerce.platform.identity.domain.Customer;
import com.commerce.platform.identity.domain.CustomerRepository;
import com.commerce.platform.shared.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class CustomerProfileService {

    public record CustomerProfile(UUID id, String email, String firstName, String lastName, boolean emailVerified) {}

    private final CustomerRepository customers;

    CustomerProfileService(CustomerRepository customers) {
        this.customers = customers;
    }

    /** Oturumdaki kopya yerine her seferinde güncel veriyi okur (ad değişikliği, e-posta doğrulaması). */
    @Transactional(readOnly = true)
    public CustomerProfile get(UUID id) {
        Customer c = customers.findById(id).orElseThrow(() -> ApiException.notFound("Hesap"));
        return new CustomerProfile(c.getId(), c.getEmail(), c.getFirstName(), c.getLastName(), c.getEmailVerifiedAt() != null);
    }
}
