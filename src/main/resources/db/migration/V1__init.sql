CREATE TABLE flash_sale_product (
    id BIGINT PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    total_stock INTEGER NOT NULL CHECK (total_stock >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE seckill_order (
    id UUID PRIMARY KEY,
    request_id VARCHAR(80) NOT NULL UNIQUE,
    user_id VARCHAR(100) NOT NULL,
    product_id BIGINT NOT NULL REFERENCES flash_sale_product(id),
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    paid_at TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_order_status_expiry ON seckill_order(status, expires_at);
CREATE INDEX idx_order_product_status ON seckill_order(product_id, status);
CREATE INDEX idx_order_user_created ON seckill_order(user_id, created_at DESC);

CREATE TABLE inventory_return_outbox (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE REFERENCES seckill_order(id),
    request_id VARCHAR(80) NOT NULL,
    user_id VARCHAR(100) NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    created_at TIMESTAMPTZ NOT NULL,
    processed_at TIMESTAMPTZ,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(500)
);

CREATE INDEX idx_outbox_unprocessed ON inventory_return_outbox(created_at)
    WHERE processed_at IS NULL;

INSERT INTO flash_sale_product(id, name, total_stock)
VALUES (1001, 'Vendor Launch Limited-Release Product', 100);
