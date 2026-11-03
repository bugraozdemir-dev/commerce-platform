package com.commerce.platform.identity.application;

import com.commerce.platform.identity.api.AddressRequest;
import com.commerce.platform.identity.api.AddressResponse;
import com.commerce.platform.identity.domain.CustomerAddress;
import com.commerce.platform.identity.domain.CustomerAddressRepository;
import com.commerce.platform.identity.domain.CustomerRepository;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.PhoneNumbers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class CustomerAddressService {

    static final int MAX_ADDRESSES = 10;

    private final CustomerRepository customers;
    private final CustomerAddressRepository addresses;

    CustomerAddressService(CustomerRepository customers, CustomerAddressRepository addresses) {
        this.customers = customers;
        this.addresses = addresses;
    }

    @Transactional(readOnly = true)
    public List<AddressResponse> list(UUID customerId) {
        return addresses.findByCustomerIdOrderByDefaultAddressDescCreatedAtAsc(customerId).stream()
            .map(CustomerAddressService::toResponse).toList();
    }

    public AddressResponse create(UUID customerId, AddressRequest r) {
        lock(customerId);
        long count = addresses.countByCustomerId(customerId);
        if (count >= MAX_ADDRESSES) {
            throw ApiException.conflict("ADDRESS_LIMIT", "En fazla " + MAX_ADDRESSES + " adres kaydedebilirsiniz.");
        }
        String phone = phone(r);
        CustomerAddress a = addresses.saveAndFlush(new CustomerAddress(customerId, r.label().trim(),
            r.recipientName().trim(), phone, r.province().trim(), r.district().trim(), blankToNull(r.neighborhood()),
            r.addressLine().trim(), r.postalCode()));
        if (count == 0 || r.makeDefault()) {
            makeDefault(customerId, a.getId());
        }
        return reload(a.getId());
    }

    public AddressResponse update(UUID customerId, UUID id, AddressRequest r) {
        lock(customerId);
        CustomerAddress a = find(customerId, id);
        a.update(r.label().trim(), r.recipientName().trim(), phone(r), r.province().trim(), r.district().trim(),
            blankToNull(r.neighborhood()), r.addressLine().trim(), r.postalCode());
        addresses.saveAndFlush(a);
        if (r.makeDefault()) {
            makeDefault(customerId, id);
        }
        return reload(id);
    }

    public void delete(UUID customerId, UUID id) {
        lock(customerId);
        CustomerAddress a = find(customerId, id);
        boolean wasDefault = a.isDefaultAddress();
        addresses.delete(a);
        addresses.flush();
        if (wasDefault) {
            addresses.promoteLatest(customerId);
        }
    }

    public void setDefault(UUID customerId, UUID id) {
        lock(customerId);
        find(customerId, id);
        makeDefault(customerId, id);
    }

    // ---------- yardımcılar
    private void lock(UUID customerId) {
        customers.lockById(customerId).orElseThrow(() -> ApiException.notFound("Hesap"));
    }

    private CustomerAddress find(UUID customerId, UUID id) {
        return addresses.findByIdAndCustomerId(id, customerId).orElseThrow(() -> ApiException.notFound("Adres"));
    }

    /** Önce eskisini kaldır, sonra yenisini işaretle: kısmi benzersiz indeks her an tek varsayılana izin verir. */
    private void makeDefault(UUID customerId, UUID id) {
        addresses.clearDefault(customerId);
        addresses.markDefault(id, customerId);
    }

    private AddressResponse reload(UUID id) {
        return toResponse(addresses.findById(id).orElseThrow());
    }

    private static String phone(AddressRequest r) {
        return PhoneNumbers.normalize(r.phone()).orElseThrow(() ->
            ApiException.badRequest("INVALID_PHONE", "Geçerli bir cep telefonu girin (örn. 0532 123 45 67)."));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static AddressResponse toResponse(CustomerAddress a) {
        return new AddressResponse(a.getId(), a.getLabel(), a.getRecipientName(), a.getPhone(), a.getProvince(),
            a.getDistrict(), a.getNeighborhood(), a.getAddressLine(), a.getPostalCode(), a.isDefaultAddress());
    }
}
