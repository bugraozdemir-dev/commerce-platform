package com.commerce.platform.identity.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.identity.api.DecisionResponse;
import com.commerce.platform.identity.api.ReviewItem;
import com.commerce.platform.identity.domain.Customer;
import com.commerce.platform.identity.domain.CustomerRepository;
import com.commerce.platform.identity.infrastructure.MembershipStore;
import com.commerce.platform.notifications.EmailOutbox;
import com.commerce.platform.notifications.OutboxPublisher;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.PageResponse;
import com.commerce.platform.storage.ObjectNotFoundException;
import com.commerce.platform.storage.ObjectStorage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MembershipReviewService {

    private static final Set<String> STATUSES = Set.of("PENDING", "APPROVED", "REJECTED", "REVOKED", "EXPIRED", "WITHDRAWN");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(ZoneId.of("Europe/Istanbul"));

    public record DocumentView(byte[] content, String contentType, String filename) {}

    private final MembershipStore store;
    private final CustomerRepository customers;
    private final ObjectStorage storage;
    private final OutboxPublisher outbox;
    private final EmailOutbox emails;
    private final AdminAuditService audit;

    MembershipReviewService(MembershipStore store, CustomerRepository customers, ObjectStorage storage,
                            OutboxPublisher outbox, EmailOutbox emails, AdminAuditService audit) {
        this.store = store;
        this.customers = customers;
        this.storage = storage;
        this.outbox = outbox;
        this.emails = emails;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PageResponse<ReviewItem> list(String status, int page, int size) {
        String filter = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        if (filter != null && !STATUSES.contains(filter)) {
            throw ApiException.badRequest("INVALID_STATUS", "Geçersiz durum filtresi.");
        }
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<ReviewItem> items = store.review(filter, safeSize, safePage * safeSize).stream()
            .map(r -> new ReviewItem(r.id(), r.status(), r.appliedAt(), r.decidedAt(), r.validUntil(), r.groupCode(),
                r.groupName(), r.customerId(), r.customerEmail(), r.customerName(), r.hasDocument())).toList();
        long total = store.countReview(filter);
        return new PageResponse<>(items, safePage, safeSize, total, (int) Math.ceil(total / (double) safeSize));
    }

    /** Yalnızca bekleyen başvurunun belgesi. Her görüntüleme audit loguna yazılır. */
    @Transactional
    public DocumentView document(AdminPrincipal admin, UUID membershipId) {
        MembershipStore.DocRef ref = store.pendingDocument(membershipId).orElseThrow(() -> store.exists(membershipId)
            ? ApiException.conflict("DOCUMENT_UNAVAILABLE", "Bu başvurunun belgesi artık görüntülenemez.")
            : ApiException.notFound("Başvuru"));
        ObjectStorage.StoredObject object;
        try {
            object = storage.get(ref.key());
        } catch (ObjectNotFoundException e) {
            throw new ApiException(HttpStatus.GONE, "DOCUMENT_UNAVAILABLE", "Belge depolamada bulunamadı.");
        }
        audit.record(admin, "MEMBERSHIP_DOCUMENT_VIEWED", "MEMBERSHIP", membershipId.toString(), Map.of());
        DocumentType type = DocumentType.fromContentType(ref.contentType());
        return new DocumentView(object.content(), type.contentType(), "belge." + type.extension());
    }

    @Transactional
    public DecisionResponse approve(AdminPrincipal admin, UUID membershipId) {
        MembershipStore.Decision d = store.approve(membershipId, admin.getId()).orElseThrow(() -> notPendingOrMissing(membershipId));
        deleteDocument(d.documentKey());
        Customer c = customer(d);
        emails.enqueue(c.getEmail(), "Öğrencilik başvurunuz onaylandı",
            "Merhaba " + c.getFirstName() + ",\n\n" + d.groupName() + " üyeliğiniz onaylandı. Üyeliğiniz "
                + DATE.format(d.validUntil()) + " tarihine kadar geçerlidir.\n\nBaşvuru belgeniz sistemden silinmiştir.");
        audit.record(admin, "MEMBERSHIP_APPROVED", "MEMBERSHIP", membershipId.toString(),
            Map.of("customerId", d.customerId().toString(), "group", d.groupName(), "validUntil", d.validUntil().toString()));
        return new DecisionResponse(membershipId, "APPROVED", d.validUntil());
    }

    @Transactional
    public DecisionResponse reject(AdminPrincipal admin, UUID membershipId, String reason) {
        MembershipStore.Decision d = store.reject(membershipId, admin.getId(), reason.trim()).orElseThrow(() -> notPendingOrMissing(membershipId));
        deleteDocument(d.documentKey());
        Customer c = customer(d);
        emails.enqueue(c.getEmail(), "Başvurunuz hakkında",
            "Merhaba " + c.getFirstName() + ",\n\n" + d.groupName() + " üyelik başvurunuz onaylanamadı.\n\nGerekçe: "
                + reason.trim() + "\n\nBilgileri düzeltip yeniden başvurabilirsiniz. Başvuru belgeniz sistemden silinmiştir.");
        audit.record(admin, "MEMBERSHIP_REJECTED", "MEMBERSHIP", membershipId.toString(),
            Map.of("customerId", d.customerId().toString(), "group", d.groupName()));
        return new DecisionResponse(membershipId, "REJECTED", null);
    }

    @Transactional
    public DecisionResponse revoke(AdminPrincipal admin, UUID membershipId, String reason) {
        MembershipStore.Decision d = store.revoke(membershipId, admin.getId(), reason.trim()).orElseThrow(() -> store.exists(membershipId)
            ? ApiException.conflict("NOT_APPROVED", "Yalnızca onaylı üyelik iptal edilebilir.")
            : ApiException.notFound("Üyelik"));
        Customer c = customer(d);
        emails.enqueue(c.getEmail(), "Üyeliğiniz iptal edildi",
            "Merhaba " + c.getFirstName() + ",\n\n" + d.groupName() + " üyeliğiniz iptal edildi.\n\nGerekçe: " + reason.trim());
        audit.record(admin, "MEMBERSHIP_REVOKED", "MEMBERSHIP", membershipId.toString(),
            Map.of("customerId", d.customerId().toString(), "group", d.groupName()));
        return new DecisionResponse(membershipId, "REVOKED", null);
    }

    private void deleteDocument(String key) {
        if (key != null) {
            outbox.publish("DOCUMENT_DELETE", Map.of("key", key));
        }
    }

    private Customer customer(MembershipStore.Decision d) {
        return customers.findById(d.customerId()).orElseThrow(() -> ApiException.notFound("Müşteri"));
    }

    private ApiException notPendingOrMissing(UUID id) {
        return store.exists(id)
            ? ApiException.conflict("NOT_PENDING", "Bu başvuru zaten karara bağlanmış.")
            : ApiException.notFound("Başvuru");
    }
}
