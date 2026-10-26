package com.commerce.platform.inventory.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.inventory.api.WarehouseRequest;
import com.commerce.platform.inventory.api.WarehouseResponse;
import com.commerce.platform.inventory.domain.Warehouse;
import com.commerce.platform.inventory.domain.WarehouseRepository;
import com.commerce.platform.shared.ApiException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class WarehouseAdminService {

    private final WarehouseRepository warehouses;
    private final AdminAuditService audit;

    WarehouseAdminService(WarehouseRepository warehouses, AdminAuditService audit) {
        this.warehouses = warehouses;
        this.audit = audit;
    }

    public WarehouseResponse create(AdminPrincipal admin, WarehouseRequest r) {
        if (warehouses.existsByCode(r.code())) {
            throw ApiException.conflict("WAREHOUSE_CODE_TAKEN", "Bu depo kodu zaten kullanılıyor.");
        }
        Warehouse w = new Warehouse(r.code(), r.name().trim(), r.city(), r.addressLine());
        w.update(r.name().trim(), r.city(), r.addressLine(), r.active());
        w = warehouses.save(w);
        audit.record(admin, "WAREHOUSE_CREATED", "WAREHOUSE", w.getId().toString(), Map.of("code", w.getCode()));
        return toResponse(w);
    }

    @Transactional(readOnly = true)
    public List<WarehouseResponse> list() {
        return warehouses.findAllByOrderByCodeAsc().stream().map(WarehouseAdminService::toResponse).toList();
    }

    public WarehouseResponse update(AdminPrincipal admin, UUID id, WarehouseRequest r) {
        Warehouse w = warehouses.findById(id).orElseThrow(() -> ApiException.notFound("Depo"));
        w.update(r.name().trim(), r.city(), r.addressLine(), r.active());
        warehouses.save(w);
        audit.record(admin, "WAREHOUSE_UPDATED", "WAREHOUSE", id.toString(),
            Map.of("code", w.getCode(), "active", r.active()));
        return toResponse(w);
    }

    private static WarehouseResponse toResponse(Warehouse w) {
        return new WarehouseResponse(w.getId(), w.getCode(), w.getName(), w.getCity(), w.getAddressLine(), w.isActive());
    }
}
