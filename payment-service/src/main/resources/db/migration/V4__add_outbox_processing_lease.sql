
ALTER TABLE order_confirmation_outbox
ADD COLUMN lease_until TIMESTAMP,
ADD COLUMN lease_token VARCHAR(36);

CREATE INDEX idx_outbox_expired_leases
ON order_confirmation_outbox (lease_until)
WHERE status = 'PROCESSING';
