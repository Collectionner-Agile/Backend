-- Favorites, auction watchlist and notifications move from the phone to the server, so they
-- survive reinstalls and changes of phone, and notifications are produced where events happen.

CREATE TABLE favorites (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    collectible_id BIGINT NOT NULL REFERENCES collectibles(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, collectible_id)
);
CREATE INDEX idx_favorites_collectible ON favorites(collectible_id);

CREATE TABLE auction_watches (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    auction_id BIGINT NOT NULL REFERENCES auctions(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, auction_id)
);
-- "Who watches this auction" when it gets a bid or ends.
CREATE INDEX idx_auction_watches_auction ON auction_watches(auction_id);

-- target_type/target_id say what the notification opens (an auction or a piece); no foreign key,
-- the notification stays readable if its target is deleted.
CREATE TABLE notifications (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type VARCHAR(40) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body VARCHAR(1000) NOT NULL,
    target_type VARCHAR(20) CHECK (target_type IS NULL OR target_type IN ('auction', 'collectible')),
    target_id BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at TIMESTAMPTZ
);
CREATE INDEX idx_notifications_user ON notifications(user_id, created_at DESC);
CREATE INDEX idx_notifications_unread ON notifications(user_id) WHERE read_at IS NULL;

ALTER TABLE favorites ENABLE ROW LEVEL SECURITY;
ALTER TABLE auction_watches ENABLE ROW LEVEL SECURITY;
ALTER TABLE notifications ENABLE ROW LEVEL SECURITY;
