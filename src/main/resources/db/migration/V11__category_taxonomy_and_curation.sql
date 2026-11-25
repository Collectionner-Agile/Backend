-- Plan phase 2: fixed category taxonomy (2.1) and the curation queue (2.4).
--
-- The rows of "categories" come from src/main/resources/taxonomy/categories-v1.json, which the
-- application upserts at startup (CategoryTaxonomySeeder) and ml/ reads too: one source of truth.
-- Slugs are permanent training labels; names and aliases may change.

CREATE TABLE categories (
    id BIGSERIAL PRIMARY KEY,
    slug VARCHAR(60) NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    name_es VARCHAR(100) NOT NULL,
    name_en VARCHAR(100) NOT NULL,
    description VARCHAR(400),
    aliases TEXT,
    position INT NOT NULL DEFAULT 0
);

-- Free-text category stays as typed (the app shows it); category_id follows it on every save.
ALTER TABLE collectibles ADD COLUMN category_id BIGINT REFERENCES categories(id) ON DELETE SET NULL;
CREATE INDEX idx_collectibles_category_id ON collectibles(category_id);

-- What the model predicted and what the user corrected, as taxonomy slugs.
ALTER TABLE recognition_analyses ADD COLUMN category_slug VARCHAR(60);
ALTER TABLE recognition_feedback ADD COLUMN corrected_category_slug VARCHAR(60);

-- A curator's verdict per consented photo. Only reviewed photos are exported by default.
CREATE TABLE recognition_reviews (
    analysis_id UUID PRIMARY KEY REFERENCES recognition_analyses(id) ON DELETE CASCADE,
    decision VARCHAR(20) NOT NULL CHECK (decision IN ('accepted', 'corrected', 'discarded')),
    label_slug VARCHAR(60) REFERENCES categories(slug) ON UPDATE CASCADE,
    reviewer_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    note VARCHAR(255),
    reviewed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_recognition_reviews_label CHECK ((decision = 'discarded') = (label_slug IS NULL))
);

CREATE INDEX idx_recognition_reviews_reviewed_at ON recognition_reviews(reviewed_at DESC);
CREATE INDEX idx_recognition_reviews_label_slug ON recognition_reviews(label_slug);
CREATE INDEX idx_recognition_reviews_reviewer_id ON recognition_reviews(reviewer_id);

-- Same rule as V5/V7: only the Spring API reads these tables, never Supabase's Data API.
ALTER TABLE categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE recognition_reviews ENABLE ROW LEVEL SECURITY;
