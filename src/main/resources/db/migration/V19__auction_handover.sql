-- A won auction now continues as a sale reserved for the winner (AuctionHandover). Auctions that
-- closed before this left their piece tied to them for good: it could not be edited, deleted or
-- listed again.

-- Nobody to hand it to (the winner's account is gone): the owner gets the piece back.
UPDATE collectibles c
SET is_linked_to_process = FALSE, active_auction_id = NULL, updated_at = CURRENT_TIMESTAMP
FROM auctions a
WHERE c.active_auction_id = a.id AND a.closed_at IS NOT NULL AND a.winner_id IS NULL;

-- Won: open the handover the settlement would have opened.
WITH handovers AS (
    INSERT INTO sales (collectible_id, seller_id, buyer_id, price, status, created_at, updated_at, reserved_at)
    SELECT c.id, a.auctioneer_id, a.winner_id, a.winning_bid, 'RESERVED',
           CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
    FROM auctions a
    JOIN collectibles c ON c.active_auction_id = a.id AND c.id = a.collectible_id
    WHERE a.closed_at IS NOT NULL
      AND a.winner_id IS NOT NULL
      AND a.winner_id <> a.auctioneer_id
      AND c.owner_id = a.auctioneer_id
      AND c.active_sale_id IS NULL
      AND NOT EXISTS (SELECT 1 FROM sales s
                      WHERE s.collectible_id = c.id AND s.status IN ('ACTIVE', 'RESERVED'))
    RETURNING id, collectible_id
)
UPDATE collectibles c
SET active_sale_id = h.id, active_auction_id = NULL, is_linked_to_process = TRUE, updated_at = CURRENT_TIMESTAMP
FROM handovers h
WHERE c.id = h.collectible_id;
