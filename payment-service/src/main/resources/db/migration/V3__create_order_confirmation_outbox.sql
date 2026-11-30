
CREATE TABLE order_confirmation_outbox (
    id BIGSERIAL PRIMARY KEY,

    payment_id BIGINT NOT NULL UNIQUE,

    order_id BIGINT NOT NULL,

    event_type VARCHAR(50) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

    retry_count INTEGER NOT NULL DEFAULT 0,

    next_retry_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    last_error TEXT,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    completed_at TIMESTAMP,

    CONSTRAINT fk_outbox_payment
        FOREIGN KEY (payment_id)
        REFERENCES payments(id),

    CONSTRAINT chk_outbox_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED'))
);

CREATE INDEX idx_outbox_pending_events
ON order_confirmation_outbox(status, next_retry_at);
