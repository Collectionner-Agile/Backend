-- HU05: buying and selling a piece at a fixed price (no payment gateway: the platform records the
-- agreement and both confirmations; money and shipping happen between the two collectors).
--
-- Life of a sale:
--   ACTIVE     listed by the owner, anyone else can buy it
--   RESERVED   a buyer took it; the piece is blocked until both sides confirm or it is cancelled
--   COMPLETED  seller confirmed delivery and buyer confirmed receipt; the piece now belongs to the buyer
--   CANCELLED  withdrawn while active, or called off before any confirmation

CREATE TABLE sales (
    id BIGSERIAL PRIMARY KEY,
    collectible_id BIGINT NOT NULL REFERENCES collectibles(id) ON DELETE CASCADE,
    -- SET NULL keeps finished sales readable for the other party after an account is deleted;
    -- open sales of a deleted account are cancelled first (SaleAccountCleanup).
    seller_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    buyer_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    price NUMERIC(12, 2) NOT NULL CHECK (price > 0),
    status VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE', 'RESERVED', 'COMPLETED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reserved_at TIMESTAMPTZ,
    seller_confirmed_at TIMESTAMPTZ,
    buyer_confirmed_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ,
    cancelled_by BIGINT,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_sales_open_has_seller CHECK (status NOT IN ('ACTIVE', 'RESERVED') OR seller_id IS NOT NULL),
    CONSTRAINT ck_sales_reserved_has_buyer CHECK (status <> 'RESERVED' OR buyer_id IS NOT NULL),
    CONSTRAINT ck_sales_not_own CHECK (buyer_id IS NULL OR seller_id IS NULL OR buyer_id <> seller_id),
    CONSTRAINT ck_sales_completed_both_confirmed CHECK (
        status <> 'COMPLETED' OR (seller_confirmed_at IS NOT NULL AND buyer_confirmed_at IS NOT NULL AND completed_at IS NOT NULL))
);

-- A piece is in at most one open sale; the application checks first, this is the last line.
CREATE UNIQUE INDEX ux_sales_open_collectible ON sales(collectible_id) WHERE status IN ('ACTIVE', 'RESERVED');
CREATE INDEX idx_sales_status_created ON sales(status, created_at DESC);
CREATE INDEX idx_sales_seller ON sales(seller_id) WHERE seller_id IS NOT NULL;
CREATE INDEX idx_sales_buyer ON sales(buyer_id) WHERE buyer_id IS NOT NULL;

-- The piece points at its open sale, as it does with its auction, so clients can show "Buy".
ALTER TABLE collectibles ADD COLUMN active_sale_id BIGINT;

-- Notifications can now open a sale.
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS notifications_target_type_check;
ALTER TABLE notifications ADD CONSTRAINT ck_notifications_target_type
    CHECK (target_type IS NULL OR target_type IN ('auction', 'collectible', 'sale'));

-- Only the backend reaches the database (V5 default privileges already revoke anon/authenticated).
ALTER TABLE sales ENABLE ROW LEVEL SECURITY;
