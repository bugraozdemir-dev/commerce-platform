package com.commerce.platform.fulfillment.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.fulfillment.api.ShippingMethodRequest;
import com.commerce.platform.fulfillment.api.ShippingMethodResponse;
import com.commerce.platform.fulfillment.domain.ShippingMethod;
import com.commerce.platform.fulfillment.domain.ShippingMethodRepository;
import com.commerce.platform.shared.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional
public class ShippingMethodAdminService {

    private final ShippingMethodRepository methods;
    private final AdminAuditService audit;

    ShippingMethodAdminService(ShippingMethodRepository methods, AdminAuditService audit) {
        this.methods = methods;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ShippingMethodResponse> list() {
        return methods.findAllByOrderBySortOrderAscNameAsc().stream().map(ShippingMethodAdminService::toResponse).toList();
    }

    public ShippingMethodResponse create(AdminPrincipal admin, ShippingMethodRequest r) {
        validate(r);
        if (methods.existsByCode(r.code())) {
            throw ApiException.conflict("SHIPPING_CODE_TAKEN", "Bu kargo yöntemi kodu zaten kullanılıyor.");
        }
        if (r.defaultMethod()) {
            methods.clearDefault();
        }
        ShippingMethod m = methods.save(new ShippingMethod(r.code(), r.name().trim(), r.carrierCode(), r.baseFeeMinor(),
            r.freeThresholdMinor(), r.taxRatePercent(), r.estimatedDaysMin(), r.estimatedDaysMax(), r.sortOrder(),
            r.active(), r.defaultMethod()));
        audit.record(admin, "SHIPPING_METHOD_CREATED", "SHIPPING_METHOD", m.getId().toString(),
            Map.of("code", m.getCode(), "carrier", m.getCarrierCode(), "baseFeeMinor", m.getBaseFeeMinor(),
                "default", m.isDefaultMethod()));
        return toResponse(m);
    }

    /** Kod değişmez. Ücret değişikliği geçmiş siparişleri etkilemez (sipariş ücreti kopyalar, Faz 3d). */
    public ShippingMethodResponse update(AdminPrincipal admin, UUID id, ShippingMethodRequest r) {
        validate(r);
        if (!methods.existsById(id)) {
            throw ApiException.notFound("Kargo yöntemi");
        }
        if (r.defaultMethod()) {
            methods.clearDefault(); // kalıcılık bağlamını temizler; bu yüzden varlık bundan SONRA okunur
        }
        ShippingMethod m = methods.findById(id).orElseThrow(() -> ApiException.notFound("Kargo yöntemi"));
        long feeBefore = m.getBaseFeeMinor();
        m.update(r.name().trim(), r.carrierCode(), r.baseFeeMinor(), r.freeThresholdMinor(), r.taxRatePercent(),
            r.estimatedDaysMin(), r.estimatedDaysMax(), r.sortOrder(), r.active(), r.defaultMethod());
        methods.save(m);
        audit.record(admin, "SHIPPING_METHOD_UPDATED", "SHIPPING_METHOD", id.toString(),
            Map.of("code", m.getCode(), "feeBeforeMinor", feeBefore, "feeAfterMinor", r.baseFeeMinor(),
                "active", r.active(), "default", r.defaultMethod()));
        return toResponse(m);
    }

    private static void validate(ShippingMethodRequest r) {
        if (r.estimatedDaysMax() < r.estimatedDaysMin()) {
            throw ApiException.badRequest("INVALID_DELIVERY_DAYS", "En geç teslim süresi, en erken süreden küçük olamaz.");
        }
        if (r.defaultMethod() && !r.active()) {
            throw ApiException.badRequest("INACTIVE_DEFAULT", "Varsayılan kargo yöntemi aktif olmalı.");
        }
    }

    private static ShippingMethodResponse toResponse(ShippingMethod m) {
        return new ShippingMethodResponse(m.getId(), m.getCode(), m.getName(), m.getCarrierCode(), m.getBaseFeeMinor(),
            m.getFreeThresholdMinor(), m.getTaxRatePercent(), m.getCurrency(), m.getEstimatedDaysMin(),
            m.getEstimatedDaysMax(), m.getSortOrder(), m.isActive(), m.isDefaultMethod());
    }
}
