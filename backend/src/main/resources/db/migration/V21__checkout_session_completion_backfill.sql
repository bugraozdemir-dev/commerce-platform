-- Bugüne kadar PROCESSING'de kalmış oturumları siparişlerine göre düzelt (ADR-0026).
UPDATE checkout_sessions s SET status = 'COMPLETED', updated_at = now()
 WHERE s.status = 'PROCESSING'
   AND EXISTS (SELECT 1 FROM orders o JOIN order_status_history h ON h.order_id = o.id
                WHERE o.checkout_session_id = s.id AND h.to_status = 'CONFIRMED');

UPDATE checkout_sessions s SET status = 'FAILED', updated_at = now()
 WHERE s.status = 'PROCESSING'
   AND EXISTS (SELECT 1 FROM orders o WHERE o.checkout_session_id = s.id AND o.status = 'CANCELLED');
