package com.commerce.platform.catalog;

import com.commerce.platform.catalog.domain.ProductVariantRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Diğer modüllerin (inventory vb.) catalog'a erişim noktası; repository'ler dışarı açılmaz. */
@Service
public class VariantLookup {

    private final ProductVariantRepository variants;

    VariantLookup(ProductVariantRepository variants) {
        this.variants = variants;
    }

    public boolean exists(UUID variantId) {
        return variants.existsById(variantId);
    }
}
