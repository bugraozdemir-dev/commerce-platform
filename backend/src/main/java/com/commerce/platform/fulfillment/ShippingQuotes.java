package com.commerce.platform.fulfillment;

import com.commerce.platform.fulfillment.domain.ShippingMethod;
import com.commerce.platform.fulfillment.domain.ShippingMethodRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Bir sepet tutarı için seçilebilir kargo yöntemleri ve ücretleri. Tutarlar KDV dahil, kuruş cinsinden. */
@Service
public class ShippingQuotes {

    /**
     * feeMinor: bu ara toplam için ödenecek ücret. baseFeeMinor: eşik uygulanmadan ücret.
     * amountToFreeMinor: ücretsiz kargoya kalan tutar (ücretsiz ya da eşik yoksa null).
     * defaultOption: yöneticinin varsayılan işaretlediği yöntem.
     */
    public record ShippingOption(String code, String name, String carrierCode, long feeMinor, long baseFeeMinor,
                                 boolean free, Long amountToFreeMinor, BigDecimal taxRatePercent, String currency,
                                 int estimatedDaysMin, int estimatedDaysMax, boolean defaultOption) {}

    private final ShippingMethodRepository methods;

    ShippingQuotes(ShippingMethodRepository methods) {
        this.methods = methods;
    }

    /**
     * subtotalMinor KAMPANYA SONRASI ara toplam olmalı (ADR-0016). Aktif yöntem yoksa boş liste döner;
     * çağıran (checkout) bunu açık bir hata olarak ele alır.
     */
    @Transactional(readOnly = true)
    public List<ShippingOption> optionsFor(long subtotalMinor) {
        return methods.findByActiveTrueOrderBySortOrderAscBaseFeeMinorAsc().stream()
            .map(m -> toOption(m, subtotalMinor)).toList();
    }

    /** Müşteri seçmediyse: varsayılan bayraklı yöntem, yoksa müşterinin ödeyeceği ücreti en düşük olan (eşitlikte listedeki sıra). */
    public Optional<ShippingOption> preselect(List<ShippingOption> options) {
        return options.stream().filter(ShippingOption::defaultOption).findFirst()
            .or(() -> options.stream().min(Comparator.comparingLong(ShippingOption::feeMinor)));
    }

    public static long feeFor(long baseFeeMinor, Long freeThresholdMinor, long subtotalMinor) {
        return freeThresholdMinor != null && subtotalMinor >= freeThresholdMinor ? 0 : baseFeeMinor;
    }

    private static ShippingOption toOption(ShippingMethod m, long subtotalMinor) {
        long fee = feeFor(m.getBaseFeeMinor(), m.getFreeThresholdMinor(), subtotalMinor);
        Long threshold = m.getFreeThresholdMinor();
        Long amountToFree = threshold != null && subtotalMinor < threshold ? threshold - subtotalMinor : null;
        return new ShippingOption(m.getCode(), m.getName(), m.getCarrierCode(), fee, m.getBaseFeeMinor(),
            fee == 0 && m.getBaseFeeMinor() > 0, amountToFree, m.getTaxRatePercent(), m.getCurrency(),
            m.getEstimatedDaysMin(), m.getEstimatedDaysMax(), m.isDefaultMethod());
    }
}
