package com.commerce.platform.payments.application;

import com.commerce.platform.payments.domain.PaymentProvider;
import com.commerce.platform.payments.domain.PaymentStatus;
import com.commerce.platform.payments.infrastructure.PaymentProviders;
import com.commerce.platform.payments.infrastructure.PaymentStore;
import com.commerce.platform.payments.infrastructure.RefundStore;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Uzlaştırma (ADR-0022): sonucu belli olmayan ödeme/iadeleri sağlayıcıya sorar (webhook'un yedeği). Sağlayıcı çağrısı işlem DIŞINDA; sonuç, satır kilitlenip
 * durum hâlâ aynıysa uygulanır. Sağlayıcıya ulaşılamazsa atlanır, sonraki tur dener.
 */
@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    private final PaymentStore payments;
    private final RefundStore refunds;
    private final PaymentProviders providers;
    private final PaymentOutcomes paymentOutcomes;
    private final RefundOutcomes refundOutcomes;
    private final TransactionTemplate tx;
    private final int minAgeMinutes;
    private final Duration stalePending;

    ReconciliationService(PaymentStore payments, RefundStore refunds, PaymentProviders providers, PaymentOutcomes paymentOutcomes,
                          RefundOutcomes refundOutcomes, PlatformTransactionManager transactionManager,
                          @Value("${app.payments.reconcile-after-minutes:10}") int minAgeMinutes,
                          @Value("${app.payments.reconcile-stale-pending-hours:24}") int stalePendingHours) {
        this.payments = payments;
        this.refunds = refunds;
        this.providers = providers;
        this.paymentOutcomes = paymentOutcomes;
        this.refundOutcomes = refundOutcomes;
        this.tx = new TransactionTemplate(transactionManager);
        this.minAgeMinutes = minAgeMinutes;
        this.stalePending = Duration.ofHours(stalePendingHours);
    }

    /** Çözülen (durumu değişen) ödeme sayısı. */
    public int reconcilePayments() {
        int changed = 0;
        for (PaymentStore.Row candidate : payments.staleOpen(minAgeMinutes, 50)) {
            Optional<PaymentProvider> provider = providers.byCode(candidate.provider());
            if (provider.isEmpty()) {
                continue;
            }
            PaymentProvider.StatusResult remote;
            try { // dış çağrı: açık işlem YOK
                remote = provider.get().status(candidate.id(), candidate.providerReference());
            } catch (PaymentProvider.ProviderUnavailableException e) {
                log.warn("Uzlaştırma: sağlayıcıya ulaşılamadı (ödeme {}); sonraki turda denenir", candidate.id());
                continue;
            }
            try {
                Boolean done = tx.execute(status -> reconcileOne(candidate, remote.status()));
                if (Boolean.TRUE.equals(done)) {
                    changed++;
                }
            } catch (RuntimeException e) {
                log.error("Uzlaştırma hatası (ödeme {}); sonraki turda yeniden denenir", candidate.id(), e);
            }
        }
        return changed;
    }

    /** Çözülen (durumu değişen) iade sayısı. */
    public int reconcileRefunds() {
        int changed = 0;
        for (RefundStore.Row candidate : refunds.staleOpen(minAgeMinutes, 50)) {
            Optional<PaymentStore.Row> payment = payments.find(candidate.paymentId());
            Optional<PaymentProvider> provider = payment.flatMap(p -> providers.byCode(p.provider()));
            if (provider.isEmpty()) {
                continue;
            }
            PaymentProvider.StatusResult remote;
            try {
                remote = provider.get().refundStatus(candidate.id(), candidate.providerReference());
            } catch (PaymentProvider.ProviderUnavailableException e) {
                log.warn("Uzlaştırma: sağlayıcıya ulaşılamadı (iade {}); sonraki turda denenir", candidate.id());
                continue;
            }
            try {
                Boolean done = tx.execute(status -> refundOutcomes.reconcile(candidate.id(), candidate.status(), remote.status()));
                if (Boolean.TRUE.equals(done)) {
                    changed++;
                }
            } catch (RuntimeException e) {
                log.error("Uzlaştırma hatası (iade {}); sonraki turda yeniden denenir", candidate.id(), e);
            }
        }
        return changed;
    }

    private boolean reconcileOne(PaymentStore.Row candidate, PaymentProvider.RemoteStatus remote) {
        Optional<PaymentStore.Row> locked = payments.findForUpdate(candidate.id());
        if (locked.isEmpty() || !locked.get().status().equals(candidate.status())) {
            return false; // başka bir işlem (webhook) ilerletti
        }
        PaymentStore.Row payment = locked.get();
        switch (remote) {
            case SUCCEEDED -> {
                paymentOutcomes.applySuccess(payment);
                return true;
            }
            case FAILED -> {
                paymentOutcomes.applyFailure(payment, PaymentStatus.FAILED, "RECONCILED_FAILED");
                return true;
            }
            case CANCELLED -> {
                paymentOutcomes.applyFailure(payment, PaymentStatus.CANCELLED, "RECONCILED_CANCELLED");
                return true;
            }
            case UNKNOWN -> {
                if ("INITIATED".equals(payment.status())) { // oluşturma çağrısı sağlayıcıya hiç ulaşmamış: müşteri yeniden deneyebilir
                    paymentOutcomes.applyFailure(payment, PaymentStatus.FAILED, "NOT_FOUND_AT_PROVIDER");
                    return true;
                }
                return flagOnce(payment, "UNKNOWN_AT_PROVIDER");
            }
            default -> { // PENDING: çok uzun süredir bekliyorsa incelemeye al
                boolean stale = Duration.between(payment.createdAt(), Instant.now()).compareTo(stalePending) > 0;
                return stale && flagOnce(payment, "STALE_PENDING");
            }
        }
    }

    private boolean flagOnce(PaymentStore.Row payment, String reason) {
        if (payment.needsReview()) {
            return false;
        }
        payments.setNeedsReview(payment.id(), reason);
        log.warn("Uzlaştırma: ödeme incelemeye alındı (ödeme {}, neden {})", payment.id(), reason);
        return true;
    }
}
