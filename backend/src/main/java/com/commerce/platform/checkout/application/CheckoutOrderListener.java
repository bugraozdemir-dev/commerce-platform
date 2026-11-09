package com.commerce.platform.checkout.application;

import com.commerce.platform.checkout.infrastructure.CheckoutStore;
import com.commerce.platform.orders.OrderEvents;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Sipariş olaylarına göre checkout oturumunu kapatır (ADR-0026). Senkron çalışır: yayıncının işlemine katılır, hata fırlatmaz
 * (koşullu UPDATE; oturum zaten kapanmışsa 0 satır), bu yüzden ödeme onayını geri almaz.
 */
@Component
class CheckoutOrderListener {

    private final CheckoutStore store;

    CheckoutOrderListener(CheckoutStore store) {
        this.store = store;
    }

    @EventListener
    void onConfirmed(OrderEvents.Confirmed event) {
        store.completeIfProcessing(event.checkoutSessionId());
    }

    @EventListener
    void onCancelled(OrderEvents.Cancelled event) {
        store.failIfProcessing(event.checkoutSessionId());
    }
}
