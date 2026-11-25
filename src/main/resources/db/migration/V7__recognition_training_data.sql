-- Recognition training data (mobile phase 1).
-- Every analysis is recorded so feedback and listings can refer to it. The photo is
-- stored only when the user opted in for that analysis (training_consent).
-- Deleting a user removes their analyses, photos and feedback (ON DELETE CASCADE).

CREATE TABLE recognition_analyses (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    detected BOOLEAN NOT NULL,
    product_name VARCHAR(255),
    category VARCHAR(120),
    catalog_category VARCHAR(120),
    brand VARCHAR(120),
    model VARCHAR(120),
    confidence DOUBLE PRECISION CHECK (confidence IS NULL OR (confidence >= 0 AND confidence <= 1)),
    matched_collectible_id BIGINT REFERENCES collectibles(id) ON DELETE SET NULL,
    purchase_status VARCHAR(40) NOT NULL,
    model_version VARCHAR(80),
    training_consent BOOLEAN NOT NULL DEFAULT FALSE,
    published_collectible_id BIGINT REFERENCES collectibles(id) ON DELETE SET NULL,
    analyzed_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_recognition_analyses_user_id ON recognition_analyses(user_id);
CREATE INDEX idx_recognition_analyses_matched_collectible_id ON recognition_analyses(matched_collectible_id);
CREATE INDEX idx_recognition_analyses_published_collectible_id ON recognition_analyses(published_collectible_id);

CREATE TABLE recognition_training_images (
    analysis_id UUID PRIMARY KEY REFERENCES recognition_analyses(id) ON DELETE CASCADE,
    mime_type VARCHAR(40) NOT NULL,
    content BYTEA NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE recognition_feedback (
    analysis_id UUID PRIMARY KEY REFERENCES recognition_analyses(id) ON DELETE CASCADE,
    verdict VARCHAR(20) NOT NULL CHECK (verdict IN ('correct', 'chose_match', 'incorrect')),
    collectible_id BIGINT REFERENCES collectibles(id) ON DELETE SET NULL,
    corrected_name VARCHAR(255),
    corrected_category VARCHAR(120),
    implicit BOOLEAN NOT NULL DEFAULT FALSE,
    submitted_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_recognition_feedback_collectible_id ON recognition_feedback(collectible_id);

-- Same rule as V5: only the Spring API reads these tables, never Supabase's Data API.
ALTER TABLE recognition_analyses ENABLE ROW LEVEL SECURITY;
ALTER TABLE recognition_training_images ENABLE ROW LEVEL SECURITY;
ALTER TABLE recognition_feedback ENABLE ROW LEVEL SECURITY;
