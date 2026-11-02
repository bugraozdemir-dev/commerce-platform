package com.commerce.platform.identity.api;

import com.commerce.platform.identity.CustomerPrincipal;
import com.commerce.platform.identity.application.CustomerAddressService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me/addresses")
@Tag(name = "Customer Account")
class AddressController {

    private final CustomerAddressService service;

    AddressController(CustomerAddressService service) {
        this.service = service;
    }

    @Operation(summary = "Adreslerim (varsayılan adres önce)")
    @GetMapping
    List<AddressResponse> list(@AuthenticationPrincipal CustomerPrincipal me) {
        return service.list(me.getId());
    }

    @Operation(summary = "Adres ekle. En fazla 10 adres (409 ADDRESS_LIMIT). Geçersiz telefon 400 INVALID_PHONE. İlk adres otomatik varsayılan olur.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AddressResponse create(@AuthenticationPrincipal CustomerPrincipal me, @Valid @RequestBody AddressRequest body) {
        return service.create(me.getId(), body);
    }

    @Operation(summary = "Adresi güncelle. Başkasının adresi 404.")
    @PutMapping("/{id}")
    AddressResponse update(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable UUID id,
                           @Valid @RequestBody AddressRequest body) {
        return service.update(me.getId(), id, body);
    }

    @Operation(summary = "Adresi sil. Varsayılan adres silinirse en son güncellenen adres varsayılan olur.")
    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable UUID id) {
        service.delete(me.getId(), id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Bu adresi varsayılan yap")
    @PostMapping("/{id}/default")
    ResponseEntity<Void> setDefault(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable UUID id) {
        service.setDefault(me.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
