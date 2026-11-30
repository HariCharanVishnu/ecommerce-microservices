CREATE TABLE payments (
    id BIGSERIAL PRIMARY KEY,

    payment_number VARCHAR(50) NOT NULL UNIQUE,

    order_id BIGINT NOT NULL,
    customer_id BIGINT NOT NULL,

    amount NUMERIC(12, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',

    payment_method VARCHAR(30) NOT NULL,

    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',

    gateway_name VARCHAR(50),
    gateway_transaction_id VARCHAR(100),

    idempotency_key VARCHAR(100) UNIQUE,

    failure_reason TEXT,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_payment_amount
        CHECK (amount > 0),

    CONSTRAINT chk_payment_status
        CHECK (status IN (
            'PENDING',
            'PROCESSING',
            'SUCCESS',
            'FAILED',
            'CANCELLED',
            'REFUNDED'
        )),

    CONSTRAINT chk_payment_method
        CHECK (payment_method IN (
            'UPI',
            'CARD',
            'NET_BANKING',
            'WALLET'
        ))
);

CREATE INDEX idx_payments_order_id
    ON payments(order_id);

CREATE INDEX idx_payments_customer_id
    ON payments(customer_id);

CREATE INDEX idx_payments_status
    ON payments(status);

CREATE INDEX idx_payments_created_at
    ON payments(created_at);