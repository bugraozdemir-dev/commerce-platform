# ERD (taslak, Faz 0) — migration'lar fazlara göre yazılacak

Not: Bu bir tasarım taslağıdır; Faz 1-4'te gerçek migration ile doğrulanır. Para alanları minor unit (BIGINT) + currency.

```mermaid
erDiagram
    CATEGORIES ||--o{ PRODUCT_CATEGORIES : has
    PRODUCTS ||--o{ PRODUCT_CATEGORIES : in
    PRODUCTS ||--o{ PRODUCT_VARIANTS : has
    PRODUCTS ||--o{ PRODUCT_IMAGES : has
    PRODUCT_VARIANTS ||--o{ INVENTORY_ITEMS : stocked_as
    WAREHOUSES ||--o{ INVENTORY_ITEMS : holds
    INVENTORY_ITEMS ||--o{ STOCK_MOVEMENTS : audited_by
    INVENTORY_ITEMS ||--o{ STOCK_RESERVATIONS : reserved_by
    CUSTOMERS ||--o{ CUSTOMER_ADDRESSES : has
    CUSTOMERS ||--o{ CARTS : owns
    CARTS ||--o{ CART_ITEMS : contains
    PRODUCT_VARIANTS ||--o{ CART_ITEMS : refs
    CARTS ||--o{ CHECKOUT_SESSIONS : leads_to
    CHECKOUT_SESSIONS ||--o{ STOCK_RESERVATIONS : holds
    CHECKOUT_SESSIONS ||--o| ORDERS : creates
    ORDERS ||--o{ ORDER_ITEMS : snapshot_of
    ORDERS ||--o{ ORDER_STATUS_HISTORY : tracked_by
    ORDERS ||--o{ PAYMENTS : paid_by
    PAYMENTS ||--o{ PAYMENT_EVENTS : receives
    PAYMENTS ||--o{ REFUNDS : refunded_by
    ORDERS ||--o{ SHIPMENTS : fulfilled_by
    SHIPMENTS ||--o{ SHIPMENT_ITEMS : contains
    ORDER_ITEMS ||--o{ SHIPMENT_ITEMS : shipped_as
    ADMIN_USERS ||--o{ ADMIN_AUDIT_LOG : writes
    STORE_SETTINGS {
        uuid id PK
        string store_name
        char3 default_currency
        string default_locale
    }
    OUTBOX_EVENTS {
        uuid id PK
        string aggregate_type
        string event_type
        jsonb payload
        timestamptz published_at
    }
    IDEMPOTENCY_RECORDS {
        uuid id PK
        string key UK
        string request_hash
        jsonb response
    }
```

## Stok formülü (başlangıç)
`available = on_hand - reserved`. `reserved` yalnızca ACTIVE ve COMMITTED-henüz-sevk-edilmemiş rezervasyonları içerir.
İade edilen ürün otomatik `on_hand`'e eklenmez; ayrı "iade/inceleme" hareketiyle manuel onaylanır.
