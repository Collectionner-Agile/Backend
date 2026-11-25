-- Auctions close on their own (AuctionSettlementScheduler) and keep their result: who won and for
-- how much. Before this, Auction.closeAuction() had no callers, so no auction ever ended.

ALTER TABLE auctions ADD COLUMN closed_at TIMESTAMPTZ;
ALTER TABLE auctions ADD COLUMN winner_id BIGINT REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE auctions ADD COLUMN winning_bid NUMERIC(12, 2) CHECK (winning_bid IS NULL OR winning_bid > 0);

-- A winner always comes with the amount, and only on a closed auction.
ALTER TABLE auctions ADD CONSTRAINT ck_auctions_winner_with_bid
    CHECK ((winner_id IS NULL OR winning_bid IS NOT NULL) AND (closed_at IS NULL OR is_open = FALSE));

-- "Auctions I won" and "auctions I bid on" for the user's activity screens.
CREATE INDEX idx_auctions_winner ON auctions(winner_id) WHERE winner_id IS NOT NULL;
