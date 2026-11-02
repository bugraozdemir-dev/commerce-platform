package com.commerce.platform.identity.api;

import java.util.UUID;

public record AddressResponse(UUID id, String label, String recipientName, String phone, String province,
                              String district, String neighborhood, String addressLine, String postalCode,
                              boolean defaultAddress) {}
