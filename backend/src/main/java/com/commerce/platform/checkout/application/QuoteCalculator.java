package com.commerce.platform.checkout.application;

import com.commerce.platform.cart.CartAccess;
import com.commerce.platform.checkout.api.*;
import com.commerce.platform.fulfillment.ShippingQuotes;
import com.commerce.platform.pricing.CartPricing;
import com.commerce.platform.pricing.TaxMath;
import com.commerce.platform.shared.ApiException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;

/** Fiyat (kampanyalı), kargo ve KDV'yi birleştirir. Otorite backend'dir; hiçbir tutar istemciden alınmaz. */
@Component
class QuoteCalculator {

    private final CartPricing pricing;
    private final ShippingQuotes shipping;

    QuoteCalculator(CartPricing pricing, ShippingQuotes shipping) {
        this.pricing = pricing;
        this.shipping = shipping;
    }

    QuoteView view(List<CartAccess.Item> items, String requestedShippingCode, UUID customerId, String couponCode) {
        List<CartPricing.Item> priceItems = items.stream()
            .map(i -> new CartPricing.Item(i.variantId(), i.quantity(), !"UNAVAILABLE".equals(i.issue()))).toList();
        CartPricing.PricedCart priced = pricing.price(priceItems, customerId, couponCode);

        List<QuoteLine> lines = new ArrayList<>();
        Map<BigDecimal, Long> taxByRate = new TreeMap<>(); // compareTo ile: 20 ve 20.00 aynı anahtar
        boolean hasIssues = false;
        for (int i = 0; i < items.size(); i++) {
            CartAccess.Item item = items.get(i);
            CartPricing.PricedLine p = priced.lines().get(i);
            long lineTax = TaxMath.taxIncluded(p.lineTotalMinor(), p.taxRatePercent()); // KDV, indirimli tutardan ayrıştırılır
            lines.add(new QuoteLine(item.variantId(), item.productId(), item.productName(), item.productSlug(), item.sku(),
                item.variantName(), item.quantity(), p.listUnitPriceMinor(), p.unitPriceMinor(), p.discountMinor(),
                p.lineTotalMinor(), p.taxRatePercent(), lineTax, item.issue()));
            hasIssues |= item.issue() != null;
            if (!"UNAVAILABLE".equals(item.issue())) { // satışta olmayan kalem toplama girmez
                taxByRate.merge(p.taxRatePercent(), lineTax, Long::sum);
            }
        }
        long itemsSubtotal = priced.itemsSubtotalMinor();
        long discount = priced.discountMinor();
        long afterDiscount = itemsSubtotal - discount; // ücretsiz kargo eşiği indirimli tutara bakar (ADR-0016)

        List<ShippingQuotes.ShippingOption> options = shipping.optionsFor(afterDiscount);
        if (options.isEmpty()) {
            throw ApiException.conflict("NO_SHIPPING_METHOD", "Şu anda sipariş alınamıyor: tanımlı kargo yöntemi yok.");
        }
        ShippingQuotes.ShippingOption selected = requestedShippingCode == null || requestedShippingCode.isBlank()
            ? shipping.preselect(options).orElseThrow()
            : options.stream().filter(o -> o.code().equals(requestedShippingCode)).findFirst()
            .orElseThrow(() -> ApiException.badRequest("INVALID_SHIPPING_METHOD", "Seçilen kargo yöntemi geçerli değil."));
        if (!priced.currency().equals(selected.currency())) {
            throw ApiException.conflict("MIXED_CURRENCY", "Kargo ücreti farklı para biriminde.");
        }

        long shippingTax = TaxMath.taxIncluded(selected.feeMinor(), selected.taxRatePercent());
        taxByRate.merge(selected.taxRatePercent(), shippingTax, Long::sum);

        long taxIncluded = taxByRate.values().stream().mapToLong(Long::longValue).sum();
        List<TaxLine> breakdown = taxByRate.entrySet().stream().map(e -> new TaxLine(e.getKey(), e.getValue())).toList();
        QuoteTotals totals = new QuoteTotals(itemsSubtotal, discount, selected.feeMinor(),
            Math.addExact(afterDiscount, selected.feeMinor()), taxIncluded, breakdown, priced.currency());
        QuoteShipping quoteShipping = new QuoteShipping(selected.code(), selected.name(), selected.carrierCode(),
            selected.feeMinor(), selected.free(), selected.taxRatePercent(), shippingTax,
            selected.estimatedDaysMin(), selected.estimatedDaysMax());
        List<AppliedDiscount> discounts = priced.applied().stream()
            .map(a -> new AppliedDiscount(a.promotionId(), a.name(), a.couponCode(), a.discountMinor())).toList();

        return new QuoteView(new CheckoutQuote(lines, quoteShipping, totals, discounts), options, selected.code(), hasIssues, priced.coupon());
    }
}
