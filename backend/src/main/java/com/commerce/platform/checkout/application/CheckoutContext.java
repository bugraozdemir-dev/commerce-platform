package com.commerce.platform.checkout.application;

import java.util.UUID;

/** İsteği yapan: giriş yapmış müşteri ve/veya misafir sepeti anahtarı (CART_KEY). */
public record CheckoutContext(UUID customerId, String guestKey) {}
