package com.commerce.platform.identity.application;

import com.commerce.platform.identity.api.GroupResponse;
import com.commerce.platform.identity.api.MembershipResponse;
import com.commerce.platform.identity.domain.CustomerRepository;
import com.commerce.platform.identity.infrastructure.MembershipStore;
import com.commerce.platform.notifications.OutboxPublisher;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.storage.ObjectStorage;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MembershipService {

    private static final Logger log = LoggerFactory.getLogger(MembershipService.class);

    private final MembershipStore store;
    private final CustomerRepository customers;
    private final ObjectStorage storage;
    private final OutboxPublisher outbox;
    private final TransactionTemplate tx;

    MembershipService(MembershipStore store, CustomerRepository customers, ObjectStorage storage,
                      OutboxPublisher outbox, PlatformTransactionManager transactionManager) {
        this.store = store;
        this.customers = customers;
        this.storage = storage;
        this.outbox = outbox;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public List<GroupResponse> availableGroups() {
        return store.groups(true).stream()
            .map(g -> new GroupResponse(g.code(), g.name(), g.description(), g.validityDays())).toList();
    }

    @Transactional(readOnly = true)
    public List<MembershipResponse> mine(UUID customerId) {
        return store.mine(customerId).stream().map(MembershipService::toResponse).toList();
    }

    /**
     * Belge depolamaya veritabanı işleminin DIŞINDA yüklenir; ardından kısa bir işlemle başvuru kaydedilir.
     * Kayıt başarısız olursa yüklenen dosya silinir.
     */
    public MembershipResponse apply(UUID customerId, String groupCode, byte[] content) {
        DocumentType type = DocumentType.detect(content);
        MembershipStore.Group group = store.findActiveGroupByCode(groupCode == null ? "" : groupCode.trim().toUpperCase())
            .orElseThrow(() -> ApiException.notFound("Grup"));
        requireNoOpenMembership(customerId, group.id()); // gereksiz yüklemeyi önleyen hızlı ön kontrol

        String key = "membership-documents/" + UUID.randomUUID();
        storage.put(key, content, type.contentType());
        try {
            UUID id = tx.execute(status -> {
                customers.lockById(customerId).orElseThrow(() -> ApiException.notFound("Hesap")); // eşzamanlı başvurular sıraya girer
                store.expireStale(customerId, group.id());
                requireNoOpenMembership(customerId, group.id());
                return store.insertPending(customerId, group.id(), key, type.contentType(), content.length);
            });
            return toResponse(store.findMine(id, customerId).orElseThrow());
        } catch (RuntimeException e) {
            try {
                storage.delete(key);
            } catch (RuntimeException cleanupFailure) {
                log.warn("Yarım kalan belge silinemedi (anahtar {}): sahipsiz nesne temizliği Faz 6", key);
            }
            throw e;
        }
    }

    @Transactional
    public void withdraw(UUID customerId, UUID membershipId) {
        String key = store.withdraw(membershipId, customerId)
            .map(k -> k == null ? "" : k)
            .orElseThrow(() -> ApiException.notFound("Başvuru"));
        if (!key.isEmpty()) {
            outbox.publish("DOCUMENT_DELETE", Map.of("key", key));
        }
    }

    private void requireNoOpenMembership(UUID customerId, UUID groupId) {
        store.openStatus(customerId, groupId).ifPresent(status -> {
            throw "PENDING".equals(status)
                ? ApiException.conflict("APPLICATION_PENDING", "Bu grup için bekleyen bir başvurunuz var.")
                : ApiException.conflict("ALREADY_MEMBER", "Bu grubun zaten geçerli bir üyesisiniz.");
        });
    }

    private static MembershipResponse toResponse(MembershipStore.MineRow r) {
        return new MembershipResponse(r.id(), r.groupCode(), r.groupName(), r.status(), r.appliedAt(), r.validUntil(),
            r.decidedAt(), r.rejectionReason());
    }
}
