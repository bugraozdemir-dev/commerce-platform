package com.commerce.platform.identity.application;

import com.commerce.platform.identity.CustomerPrincipal;
import com.commerce.platform.identity.domain.Customer;
import com.commerce.platform.identity.domain.CustomerRepository;
import com.commerce.platform.shared.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class CustomerRegistrationService {

    private final CustomerRepository customers;
    private final ConsentRecorder consents;
    private final PasswordEncoder encoder;
    private final AccountRecoveryService recovery;
    private final String termsVersion;
    private final String marketingVersion;

    CustomerRegistrationService(CustomerRepository customers, ConsentRecorder consents, PasswordEncoder encoder,
                                AccountRecoveryService recovery,
                                @Value("${app.legal.terms-version}") String termsVersion,
                                @Value("${app.legal.marketing-version}") String marketingVersion) {
        this.customers = customers;
        this.consents = consents;
        this.encoder = encoder;
        this.recovery = recovery;
        this.termsVersion = termsVersion;
        this.marketingVersion = marketingVersion;
    }

    /** Müşteriyi, rıza kayıtlarını ve doğrulama e-postasını tek işlemde oluşturur. Oturumu açmak çağıranın işi. */
    @Transactional
    public CustomerPrincipal register(String email, String password, String firstName, String lastName,
                                      String acceptedTermsVersion, boolean marketingConsent, String ip) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (!termsVersion.equals(acceptedTermsVersion)) {
            throw ApiException.conflict("TERMS_VERSION_MISMATCH", "Üyelik sözleşmesi güncellendi. Sayfayı yenileyip tekrar deneyin.");
        }
        PasswordRules.check(password, normalized);
        if (customers.existsByEmail(normalized)) {
            throw ApiException.conflict("EMAIL_TAKEN", "Bu e-posta adresiyle zaten bir hesap var.");
        }
        // saveAndFlush: rıza satırları JDBC ile yazıldığı için müşteri satırı önce veritabanında olmalı (FK).
        Customer c = customers.saveAndFlush(
            new Customer(normalized, encoder.encode(password), firstName.trim(), lastName.trim()));
        consents.record(c.getId(), "TERMS", true, termsVersion, ip);
        consents.record(c.getId(), "MARKETING_EMAIL", marketingConsent, marketingConsent ? marketingVersion : null, ip);
        recovery.sendVerification(c);
        return CustomerPrincipal.from(c);
    }
}
