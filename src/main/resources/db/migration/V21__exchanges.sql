-- HU07: one collector offers an own piece for another collector's piece; the other side accepts or
-- rejects.
--
-- Life of an exchange:
--   PENDING    proposed; only the offered piece is committed to it (collectibles.active_exchange_id)
--   ACCEPTED   the two pieces swapped owners
--   REJECTED   the recipient said no
--   CANCELLED  withdrawn by the proposer, or it can no longer happen

CREATE TABLE exchanges (
    id BIGSERIAL PRIMARY KEY,
    -- Accounts are anonymized, never removed: both sides keep their history.
    proposer_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    recipient_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    -- No foreign key on the pieces: a finished exchange stays readable (and rateable) after its new
    -- owner deletes a piece. The names are kept for that case.
    offered_collectible_id BIGINT NOT NULL,
    requested_collectible_id BIGINT NOT NULL,
    offered_name VARCHAR(255) NOT NULL,
    requested_name VARCHAR(255) NOT NULL,
    message VARCHAR(500),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_exchanges_two_people CHECK (proposer_id <> recipient_id),
    CONSTRAINT ck_exchanges_two_pieces CHECK (offered_collectible_id <> requested_collectible_id),
    CONSTRAINT ck_exchanges_resolved CHECK ((status = 'PENDING') = (resolved_at IS NULL))
);

-- A piece is offered in at most one pending exchange; the application checks first, this is the last line.
CREATE UNIQUE INDEX ux_exchanges_pending_offered ON exchanges(offered_collectible_id) WHERE status = 'PENDING';
CREATE INDEX idx_exchanges_pending_requested ON exchanges(requested_collectible_id) WHERE status = 'PENDING';
CREATE INDEX idx_exchanges_proposer ON exchanges(proposer_id, created_at DESC);
CREATE INDEX idx_exchanges_recipient ON exchanges(recipient_id, created_at DESC);

-- The piece points at the pending exchange it is offered in, as it does with its sale and auction.
ALTER TABLE collectibles ADD COLUMN active_exchange_id BIGINT;

-- Notifications can now open an exchange.
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS ck_notifications_target_type;
ALTER TABLE notifications ADD CONSTRAINT ck_notifications_target_type
    CHECK (target_type IS NULL OR target_type IN ('auction', 'collectible', 'sale', 'exchange'));

-- Only the backend reaches the database (V5 default privileges already revoke anon/authenticated).
ALTER TABLE exchanges ENABLE ROW LEVEL SECURITY;
