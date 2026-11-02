package com.commerce.platform.identity.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.identity.api.GroupAdminResponse;
import com.commerce.platform.identity.api.GroupRequest;
import com.commerce.platform.identity.infrastructure.MembershipStore;
import com.commerce.platform.shared.ApiException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class GroupAdminService {

    private final MembershipStore store;
    private final AdminAuditService audit;

    GroupAdminService(MembershipStore store, AdminAuditService audit) {
        this.store = store;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<GroupAdminResponse> list() {
        return store.groups(false).stream().map(GroupAdminService::toResponse).toList();
    }

    public GroupAdminResponse create(AdminPrincipal admin, GroupRequest r) {
        if (store.groupCodeExists(r.code())) {
            throw ApiException.conflict("GROUP_CODE_TAKEN", "Bu grup kodu zaten kullanılıyor.");
        }
        MembershipStore.Group g = store.insertGroup(r.code(), r.name().trim(), blankToNull(r.description()), r.validityDays(), r.active());
        audit.record(admin, "GROUP_CREATED", "CUSTOMER_GROUP", g.id().toString(), Map.of("code", g.code()));
        return toResponse(g);
    }

    /** Kod değişmez; yalnızca ad, açıklama, süre ve aktiflik. Mevcut üyeliklerin süresi geriye dönük değişmez. */
    public GroupAdminResponse update(AdminPrincipal admin, UUID id, GroupRequest r) {
        MembershipStore.Group g = store.updateGroup(id, r.name().trim(), blankToNull(r.description()), r.validityDays(), r.active())
            .orElseThrow(() -> ApiException.notFound("Grup"));
        audit.record(admin, "GROUP_UPDATED", "CUSTOMER_GROUP", id.toString(),
            Map.of("code", g.code(), "validityDays", g.validityDays(), "active", g.active()));
        return toResponse(g);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static GroupAdminResponse toResponse(MembershipStore.Group g) {
        return new GroupAdminResponse(g.id(), g.code(), g.name(), g.description(), g.validityDays(), g.active());
    }
}
