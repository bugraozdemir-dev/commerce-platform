package com.commerce.platform.checkout.api;

import com.commerce.platform.fulfillment.ShippingQuotes;
import java.util.List;

/** Teklif önizlemesi: seçili yöntemle teklif + tüm kargo seçenekleri (sepetteki sorunlar hasIssues ile). */
public record QuoteView(CheckoutQuote quote, List<ShippingQuotes.ShippingOption> shippingOptions,
                        String selectedShippingCode, boolean hasIssues) {}
