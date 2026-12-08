
CREATE TABLE payment_notification_outbox (
    id BIGSERIAL PRIMARY KEY,

    payment_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    customer_id BIGINT NOT NULL,
    customer_email VARCHAR(255),

    amount NUMERIC(12, 2) NOT NULL,
    failure_reason TEXT,

    event_type VARCHAR(50) NOT NULL DEFAULT 'PAYMENT_FAILED',
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    retry_count INTEGER NOT NULL DEFAULT 0,

    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_payment_notification_outbox_status
    ON payment_notification_outbox(status);

CREATE INDEX idx_payment_notification_outbox_created_at
    ON payment_notification_outbox(created_at);
