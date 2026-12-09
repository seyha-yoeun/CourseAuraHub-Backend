-- V0098: Checkouts expire. A pending order past expires_at becomes EXPIRED, which frees its coupon and lets the
-- learner start again; a payment that still arrives later is honoured.

ALTER TABLE orders ADD COLUMN IF NOT EXISTS expires_at timestamptz;

ALTER TABLE orders DROP CONSTRAINT IF EXISTS orders_status_check;
ALTER TABLE orders ADD CONSTRAINT orders_status_check
    CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'CANCELLED', 'REFUNDED', 'EXPIRED'));

-- Checkouts already open get the default 30 minutes from when they were opened
UPDATE orders SET expires_at = created_at + interval '30 minutes' WHERE status = 'PENDING' AND expires_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_orders_pending_expiry ON orders (expires_at) WHERE status = 'PENDING';
