package com.commerce.platform;

import com.commerce.platform.catalog.domain.BrandNames;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BrandNamesTest {

    @Test
    void turkishAndCaseVariantsCollapseToSameKey() {
        String key = BrandNames.normalize("Mavi");
        assertThat(key).isEqualTo("mavi");
        assertThat(BrandNames.normalize("MAVİ")).isEqualTo(key);
        assertThat(BrandNames.normalize("mavı")).isEqualTo(key);
        assertThat(BrandNames.normalize("  M a v i !")).isEqualTo(key);
    }

    @Test
    void differentBrandsStayDifferent() {
        assertThat(BrandNames.normalize("Mavi")).isNotEqualTo(BrandNames.normalize("Mavi Jeans"));
    }

    @Test
    void slugIsReadable() {
        assertThat(BrandNames.slug("Çiçek Şirketi & Ürünleri")).isEqualTo("cicek-sirketi-urunleri");
    }

    @Test
    void symbolsOnlyNameHasEmptyKey() {
        assertThat(BrandNames.normalize("!!!")).isEmpty();
    }
}
