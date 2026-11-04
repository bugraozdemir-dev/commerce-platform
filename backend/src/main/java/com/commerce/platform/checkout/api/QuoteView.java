package com.commerce.platform.checkout.api;

import com.commerce.platform.fulfillment.ShippingQuotes;
import com.commerce.platform.pricing.CartPricing;
import java.util.List;

/** Teklif önizlemesi. coupon: kupon verilmediyse null; status APPLIED | SUPERSEDED | INVALID (reason + message ile). */
public record QuoteView(CheckoutQuote quote, List<ShippingQuotes.ShippingOption> shippingOptions,
                        String selectedShippingCode, boolean hasIssues, CartPricing.Coupon coupon) {}
