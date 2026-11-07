package com.commerce.platform.identity.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.identity.application.GroupAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/customer-groups")
@Tag(name = "Admin Customer Groups")
@PreAuthorize("hasRole('ADMIN_OWNER')")
class GroupAdminController {

    private final GroupAdminService service;

    GroupAdminController(GroupAdminService service) {
        this.service = service;
    }

    @Operation(summary = "Tüm gruplar (aktif/pasif)")
    @PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_CATALOG_MANAGER')")
    @GetMapping
    List<GroupAdminResponse> list() {
        return service.list();
    }

    @Operation(summary = "Grup oluştur. Kod çakışırsa 409 GROUP_CODE_TAKEN.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    GroupAdminResponse create(@AuthenticationPrincipal AdminPrincipal admin, @Valid @RequestBody GroupRequest body) {
        return service.create(admin, body);
    }

    @Operation(summary = "Grubu güncelle (kod değişmez; mevcut üyeliklerin süresi geriye dönük değişmez)")
    @PutMapping("/{id}")
    GroupAdminResponse update(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                              @Valid @RequestBody GroupRequest body) {
        return service.update(admin, id, body);
    }
}
