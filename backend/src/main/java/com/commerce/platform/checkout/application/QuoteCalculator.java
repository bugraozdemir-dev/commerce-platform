package com.commerce.platform.checkout.application;

import com.commerce.platform.cart.CartAccess;
import com.commerce.platform.checkout.api.*;
import com.commerce.platform.fulfillment.ShippingQuotes;
import com.commerce.platform.pricing.PriceQuotes;
import com.commerce.platform.pricing.TaxMath;
import com.commerce.platform.shared.ApiException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;

/** Fiyat, indirim, kargo ve KDV'yi birleştirir. Otorite backend'dir; hiçbir tutar istemciden alınmaz. */
@Component
class QuoteCalculator {

    private final PriceQuotes pricing;
    private final ShippingQuotes shipping;

    QuoteCalculator(PriceQuotes pricing, ShippingQuotes shipping) {
        this.pricing = pricing;
        this.shipping = shipping;
    }

    QuoteView view(List<CartAccess.Item> items, String requestedShippingCode) {
        Map<UUID, PriceQuotes.UnitPrice> prices = pricing.unitPrices(items.stream().map(CartAccess.Item::variantId).toList());

        List<QuoteLine> lines = new ArrayList<>();
        Map<BigDecimal, Long> taxByRate = new TreeMap<>(); // compareTo ile: 20 ve 20.00 aynı anahtar
        long itemsSubtotal = 0;
        String currency = null;
        boolean hasIssues = false;

        for (CartAccess.Item item : items) {
            PriceQuotes.UnitPrice price = prices.get(item.variantId());
            if (price == null) {
                throw ApiException.conflict("CART_HAS_ISSUES", "Sepetinizdeki bir ürünün fiyatı bulunamadı. Sepeti güncelleyin.");
            }
            if (currency == null) {
                currency = price.currency();
            } else if (!currency.equals(price.currency())) {
                throw ApiException.conflict("MIXED_CURRENCY", "Sepette farklı para birimleri var.");
            }
            long lineTotal = Math.multiplyExact(price.finalPriceMinor(), (long) item.quantity());
            long lineTax = TaxMath.taxIncluded(lineTotal, price.taxRatePercent());
            lines.add(new QuoteLine(item.variantId(), item.productId(), item.productName(), item.productSlug(), item.sku(),
                item.variantName(), item.quantity(), price.listPriceMinor(), price.finalPriceMinor(), lineTotal,
                price.taxRatePercent(), lineTax, item.issue()));
            hasIssues |= item.issue() != null;
            if (!"UNAVAILABLE".equals(item.issue())) { // satışta olmayan kalem toplama girmez (sepetteki kuralla aynı)
                itemsSubtotal = Math.addExact(itemsSubtotal, lineTotal);
                taxByRate.merge(price.taxRatePercent(), lineTax, Long::sum);
            }
        }
        String totalCurrency = currency == null ? "TRY" : currency;

        long discount = 0; // kampanya ve grup indirimi: 3e
        long afterDiscount = itemsSubtotal - discount;

        List<ShippingQuotes.ShippingOption> options = shipping.optionsFor(afterDiscount);
        if (options.isEmpty()) {
            throw ApiException.conflict("NO_SHIPPING_METHOD", "Şu anda sipariş alınamıyor: tanımlı kargo yöntemi yok.");
        }
        ShippingQuotes.ShippingOption selected = requestedShippingCode == null || requestedShippingCode.isBlank()
            ? shipping.preselect(options).orElseThrow()
            : options.stream().filter(o -> o.code().equals(requestedShippingCode)).findFirst()
            .orElseThrow(() -> ApiException.badRequest("INVALID_SHIPPING_METHOD", "Seçilen kargo yöntemi geçerli değil."));
        if (!totalCurrency.equals(selected.currency())) {
            throw ApiException.conflict("MIXED_CURRENCY", "Kargo ücreti farklı para biriminde.");
        }

        long shippingTax = TaxMath.taxIncluded(selected.feeMinor(), selected.taxRatePercent());
        taxByRate.merge(selected.taxRatePercent(), shippingTax, Long::sum);

        long taxIncluded = taxByRate.values().stream().mapToLong(Long::longValue).sum();
        List<TaxLine> breakdown = taxByRate.entrySet().stream().map(e -> new TaxLine(e.getKey(), e.getValue())).toList();
        QuoteTotals totals = new QuoteTotals(itemsSubtotal, discount, selected.feeMinor(),
            Math.addExact(afterDiscount, selected.feeMinor()), taxIncluded, breakdown, totalCurrency);
        QuoteShipping quoteShipping = new QuoteShipping(selected.code(), selected.name(), selected.carrierCode(),
            selected.feeMinor(), selected.free(), selected.taxRatePercent(), shippingTax,
            selected.estimatedDaysMin(), selected.estimatedDaysMax());

        return new QuoteView(new CheckoutQuote(lines, quoteShipping, totals), options, selected.code(), hasIssues);
    }
}
