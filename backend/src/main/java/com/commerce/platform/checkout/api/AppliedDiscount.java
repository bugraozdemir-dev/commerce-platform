package com.commerce.platform.checkout.api;

import java.util.UUID;

/** Uygulanan kampanya ve getirdiği toplam indirim (kuruş). */
public record AppliedDiscount(UUID promotionId, String name, String couponCode, long discountMinor) {}
