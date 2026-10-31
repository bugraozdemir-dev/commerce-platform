package com.commerce.platform.identity.api;

import com.commerce.platform.identity.CustomerPrincipal;
import com.commerce.platform.identity.application.CustomerProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Customer Account")
class MeController {

    private final CustomerProfileService profiles;

    MeController(CustomerProfileService profiles) {
        this.profiles = profiles;
    }

    @Operation(summary = "Oturumdaki müşteri")
    @GetMapping
    CustomerResponse me(@AuthenticationPrincipal CustomerPrincipal principal) {
        var p = profiles.get(principal.getId());
        return new CustomerResponse(p.id(), p.email(), p.firstName(), p.lastName(), p.emailVerified());
    }
}
