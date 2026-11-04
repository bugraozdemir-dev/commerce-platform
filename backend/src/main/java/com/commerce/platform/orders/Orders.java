package com.commerce.platform.orders;

import com.commerce.platform.orders.application.OrderService;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Diğer modüllerin (checkout) sipariş modülüne erişim noktası. */
@Service
public class Orders {

    private final OrderService service;

    Orders(OrderService service) {
        this.service = service;
    }

    /** Çağıranın işlemine katılır: sipariş + rezervasyon tek işlemde. Stok yetmezse 409 INSUFFICIENT_STOCK ve hiçbir şey kaydedilmez. */
    public PlaceResult place(PlaceOrder command) {
        return service.place(command);
    }

    public Optional<OrderView> findByCheckoutSession(UUID checkoutSessionId) {
        return service.findByCheckoutSession(checkoutSessionId);
    }

    /** Misafir için yeni bir erişim anahtarı üretir (eskileri geçerli kalır). */
    public String issueGuestToken(UUID orderId) {
        return service.issueGuestToken(orderId);
    }
}
