package com.commerce.platform.payments.api;

import com.commerce.platform.identity.CustomerPrincipal;
import com.commerce.platform.payments.application.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@Tag(name = "Payments")
class PaymentController {

    private static final String INITIATE_DOC = "Ödemeyi başlatır (hosted checkout): yanıttaki redirectUrl'e yönlendirin. Idempotency-Key başlığı ZORUNLU; "
        + "aynı anahtarla tekrar aynı ödemeyi döner. 201 yeni ödeme, 200 tekrar/sonuçlanmış, 202 sağlayıcıdan yanıt alınamadı "
        + "(ödeme INITIATED; aynı anahtarla tekrar deneyin). 409: PAYMENT_IN_PROGRESS, ALREADY_PAID, ORDER_NOT_PAYABLE, "
        + "PAYMENT_WINDOW_CLOSED, TOO_MANY_ATTEMPTS, NOTHING_TO_PAY. Başkasının/olmayan sipariş 404.";

    private final PaymentService payments;

    PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @Operation(summary = "Müşteri: " + INITIATE_DOC)
    @PostMapping("/api/v1/me/orders/{number}/payments")
    ResponseEntity<PaymentView> initiate(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable String number,
                                         @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return respond(payments.initiate(new PaymentService.Payer(me.getId(), number, null), key));
    }

    @Operation(summary = "Müşteri: siparişin ödeme denemeleri (yeni önce)")
    @GetMapping("/api/v1/me/orders/{number}/payments")
    List<PaymentView> list(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable String number) {
        return payments.list(new PaymentService.Payer(me.getId(), number, null));
    }

    @Operation(summary = "Misafir (numara + erişim anahtarı): " + INITIATE_DOC)
    @PostMapping("/api/v1/orders/payments")
    ResponseEntity<PaymentView> initiateAsGuest(@Valid @RequestBody GuestOrderRef ref,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return respond(payments.initiate(new PaymentService.Payer(null, ref.orderNumber(), ref.token()), key));
    }

    @Operation(summary = "Misafir: siparişin ödeme denemeleri")
    @PostMapping("/api/v1/orders/payments/list")
    List<PaymentView> listAsGuest(@Valid @RequestBody GuestOrderRef ref) {
        return payments.list(new PaymentService.Payer(null, ref.orderNumber(), ref.token()));
    }

    private static ResponseEntity<PaymentView> respond(PaymentService.Initiated result) {
        HttpStatus status = result.uncertain() ? HttpStatus.ACCEPTED : result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.payment());
    }
}
