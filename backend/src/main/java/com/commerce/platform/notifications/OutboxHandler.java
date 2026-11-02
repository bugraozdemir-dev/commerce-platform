package com.commerce.platform.notifications;

/** Bir outbox olay türünü işleyen bileşen. Başarısız olursa (istisna) olay tekrar denenir; bu yüzden idempotent olmalı. */
public interface OutboxHandler {

    String eventType();

    void handle(String payloadJson) throws Exception;
}
