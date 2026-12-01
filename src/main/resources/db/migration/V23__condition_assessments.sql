-- HU11: an optional condition score from five photos, taken before publishing. The photos are not
-- stored. A piece published with an assessment gets a copy of its score, which never changes.

CREATE TABLE condition_assessments (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    score INT NOT NULL CHECK (score IN (10, 8, 6, 4, 2)),
    observations VARCHAR(500),
    model_version VARCHAR(100),
    assessed_at TIMESTAMPTZ NOT NULL,
    -- Set once, when a piece is published with it; it stays used if that piece is deleted.
    used_at TIMESTAMPTZ,
    collectible_id BIGINT REFERENCES collectibles(id) ON DELETE SET NULL
);

CREATE INDEX idx_condition_assessments_user ON condition_assessments(user_id);
CREATE INDEX idx_condition_assessments_collectible ON condition_assessments(collectible_id);

ALTER TABLE collectibles ADD COLUMN ai_condition_score INT;
ALTER TABLE collectibles ADD COLUMN ai_condition_assessed_at TIMESTAMPTZ;
ALTER TABLE collectibles ADD CONSTRAINT ck_collectibles_ai_condition CHECK (
    (ai_condition_score IS NULL AND ai_condition_assessed_at IS NULL)
    OR (ai_condition_score IS NOT NULL AND ai_condition_score IN (10, 8, 6, 4, 2)
        AND ai_condition_assessed_at IS NOT NULL));

ALTER TABLE condition_assessments ENABLE ROW LEVEL SECURITY;
