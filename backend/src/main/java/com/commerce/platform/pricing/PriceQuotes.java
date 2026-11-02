package com.commerce.platform.pricing;

import com.commerce.platform.catalog.VariantPriceSource;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Fiyatın tek sahibi (ADR-0010). Şimdilik nihai fiyat = liste fiyatı; müşteri grubu ve kampanya indirimleri
 * (Faz 2f/3) yalnızca bu sınıfın içine eklenecek, çağıranlar değişmeyecek.
 */
@Service
public class PriceQuotes {

    /** Tutarlar KDV dahil, kuruş cinsinden. */
    public record UnitPrice(long listPriceMinor, long finalPriceMinor, String currency, BigDecimal taxRatePercent) {}

    private final VariantPriceSource source;

    PriceQuotes(VariantPriceSource source) {
        this.source = source;
    }

    public Map<UUID, UnitPrice> unitPrices(Collection<UUID> variantIds) {
        Map<UUID, UnitPrice> result = new HashMap<>();
        source.listPrices(variantIds).forEach((id, p) ->
            result.put(id, new UnitPrice(p.priceMinor(), p.priceMinor(), p.currency(), p.taxRatePercent())));
        return result;
    }
}
