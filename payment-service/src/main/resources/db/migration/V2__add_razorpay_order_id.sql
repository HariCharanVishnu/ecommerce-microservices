ALTER TABLE payments
ADD COLUMN gateway_order_id VARCHAR(100);

CREATE UNIQUE INDEX idx_payments_gateway_order_id
ON payments(gateway_order_id)
WHERE gateway_order_id IS NOT NULL;