package com.commerce.platform.cart.application;

import java.util.UUID;

/** İsteği yapanın kimliği: müşteri oturumu ve/veya misafir sepeti anahtarı (ikisi de olabilir; o zaman birleştirilir). */
public record CartContext(UUID customerId, String guestKey) {}
