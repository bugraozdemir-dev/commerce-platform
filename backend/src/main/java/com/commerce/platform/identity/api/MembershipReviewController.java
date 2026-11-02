package com.commerce.platform.identity.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.identity.application.MembershipReviewService;
import com.commerce.platform.shared.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/group-memberships")
@Tag(name = "Admin Customer Groups")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_SUPPORT')")
class MembershipReviewController {

    private final MembershipReviewService service;

    MembershipReviewController(MembershipReviewService service) {
        this.service = service;
    }

    @Operation(summary = "Başvuruları listele: status (varsayılan PENDING; boş bırakmak için all), page, size (en çok 100). Yeni başvuru önce.")
    @GetMapping
    PageResponse<ReviewItem> list(@RequestParam(defaultValue = "PENDING") String status,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return service.list("all".equalsIgnoreCase(status) ? null : status, page, size);
    }

    @Operation(summary = "Bekleyen başvurunun belgesi (indirilir; her görüntüleme audit'e yazılır). Karardan sonra 409 DOCUMENT_UNAVAILABLE.")
    @GetMapping("/{id}/document")
    ResponseEntity<byte[]> document(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id) {
        MembershipReviewService.DocumentView doc = service.document(admin, id);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(doc.contentType()))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(doc.filename()).build().toString())
            .cacheControl(CacheControl.noStore())
            .body(doc.content());
    }

    @Operation(summary = "Başvuruyu onayla (süre grubun varsayılanı). Zaten karara bağlanmışsa 409 NOT_PENDING.")
    @PostMapping("/{id}/approve")
    DecisionResponse approve(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id) {
        return service.approve(admin, id);
    }

    @Operation(summary = "Başvuruyu reddet (gerekçe zorunlu, müşteriye e-postayla iletilir).")
    @PostMapping("/{id}/reject")
    DecisionResponse reject(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                            @Valid @RequestBody ReasonRequest body) {
        return service.reject(admin, id, body.reason());
    }

    @Operation(summary = "Onaylı üyeliği iptal et (gerekçe zorunlu). Onaylı değilse 409 NOT_APPROVED.")
    @PostMapping("/{id}/revoke")
    DecisionResponse revoke(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                            @Valid @RequestBody ReasonRequest body) {
        return service.revoke(admin, id, body.reason());
    }
}
