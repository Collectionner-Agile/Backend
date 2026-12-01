-- HU09: after a completed sale or an accepted exchange, each side rates the other once.

CREATE TABLE ratings (
    id BIGSERIAL PRIMARY KEY,
    operation_type VARCHAR(10) NOT NULL CHECK (operation_type IN ('SALE', 'EXCHANGE')),
    -- A sale or an exchange, by operation_type; no foreign key, so the rating outlives it.
    operation_id BIGINT NOT NULL,
    -- Accounts are anonymized, never removed: what they said stays.
    rater_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    rated_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    score INT NOT NULL CHECK (score BETWEEN 1 AND 5),
    comment VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_ratings_operation_rater UNIQUE (operation_type, operation_id, rater_id),
    CONSTRAINT ck_ratings_not_own CHECK (rater_id <> rated_id)
);

-- A profile's reputation: its newest ratings, their number and their average.
CREATE INDEX idx_ratings_rated ON ratings(rated_id, created_at DESC);
CREATE INDEX idx_ratings_rater ON ratings(rater_id);

-- Notifications can now open a profile.
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS ck_notifications_target_type;
ALTER TABLE notifications ADD CONSTRAINT ck_notifications_target_type
    CHECK (target_type IS NULL OR target_type IN ('auction', 'collectible', 'sale', 'exchange', 'profile'));

ALTER TABLE ratings ENABLE ROW LEVEL SECURITY;
