package com.commerce.platform.identity.api;

import com.commerce.platform.identity.CustomerPrincipal;
import com.commerce.platform.identity.application.MembershipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Customer Groups")
class MembershipController {

    private final MembershipService service;

    MembershipController(MembershipService service) {
        this.service = service;
    }

    @Operation(summary = "Başvurulabilir (aktif) gruplar")
    @GetMapping("/api/v1/groups")
    List<GroupResponse> groups() {
        return service.availableGroups();
    }

    @Operation(summary = "Üyeliklerim ve başvurularım")
    @GetMapping("/api/v1/me/group-memberships")
    List<MembershipResponse> mine(@AuthenticationPrincipal CustomerPrincipal me) {
        return service.mine(me.getId());
    }

    @Operation(summary = "Gruba başvur (multipart: groupCode + document). PDF/JPG/PNG, en çok 5 MB. "
        + "400: EMPTY_DOCUMENT/INVALID_DOCUMENT_TYPE; 413: DOCUMENT_TOO_LARGE; 409: APPLICATION_PENDING/ALREADY_MEMBER; 404: grup yok.")
    @PostMapping(path = "/api/v1/me/group-memberships", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    MembershipResponse apply(@AuthenticationPrincipal CustomerPrincipal me, @RequestParam("groupCode") String groupCode,
                             @RequestPart("document") MultipartFile document) throws IOException {
        return service.apply(me.getId(), groupCode, document.getBytes());
    }

    @Operation(summary = "Bekleyen başvuruyu geri çek (belge silinir). Başkasının/olmayan başvuru 404.")
    @DeleteMapping("/api/v1/me/group-memberships/{id}")
    ResponseEntity<Void> withdraw(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable UUID id) {
        service.withdraw(me.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
