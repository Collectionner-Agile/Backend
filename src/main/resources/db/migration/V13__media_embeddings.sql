-- Plan phase 4: visual retrieval. Each catalogue photo gets an image embedding; at scan time the
-- user's photo is embedded too and its nearest catalogue photos join the text match (ADR 0005).
--
-- Requires pgvector. Supabase ships it (enabled here in the "extensions" schema); for local
-- Docker use the pgvector/pgvector:pg16 image (docker-compose.yml).
--
-- The table is also the indexing queue: the application inserts a 'pending' row per photo and
-- model, a background job fills the vector and retries with backoff ('failed' after the
-- maximum attempts). Rows of other models are kept, so switching models is a re-index, not a
-- migration. The dimension is fixed: every model must produce 768 numbers.

DO $$
DECLARE
    vector_schema TEXT;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'vector') THEN
        IF EXISTS (SELECT 1 FROM pg_namespace WHERE nspname = 'extensions') THEN
            CREATE EXTENSION vector WITH SCHEMA extensions;
        ELSE
            CREATE EXTENSION vector;
        END IF;
    END IF;
    SELECT n.nspname INTO vector_schema
    FROM pg_extension e JOIN pg_namespace n ON n.oid = e.extnamespace
    WHERE e.extname = 'vector';

    EXECUTE format($sql$
        CREATE TABLE media_embeddings (
            id BIGSERIAL PRIMARY KEY,
            media_asset_id BIGINT NOT NULL REFERENCES media_assets(id) ON DELETE CASCADE,
            collectible_id BIGINT NOT NULL REFERENCES collectibles(id) ON DELETE CASCADE,
            model VARCHAR(100) NOT NULL,
            status VARCHAR(20) NOT NULL DEFAULT 'pending'
                CHECK (status IN ('pending', 'done', 'failed', 'skipped')),
            embedding %I.vector(768),
            attempts INT NOT NULL DEFAULT 0 CHECK (attempts >= 0),
            next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
            last_error VARCHAR(500),
            created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
            updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
            CONSTRAINT uq_media_embeddings_media_model UNIQUE (media_asset_id, model),
            CONSTRAINT ck_media_embeddings_vector_when_done CHECK ((status = 'done') = (embedding IS NOT NULL))
        )$sql$, vector_schema);

    -- Approximate nearest neighbours by cosine distance. Rows without a vector are not indexed.
    EXECUTE format(
        'CREATE INDEX idx_media_embeddings_hnsw ON media_embeddings USING hnsw (embedding %I.vector_cosine_ops)',
        vector_schema);
END
$$;

-- The indexer polls due work per model.
CREATE INDEX idx_media_embeddings_queue ON media_embeddings (model, next_attempt_at) WHERE status = 'pending';
CREATE INDEX idx_media_embeddings_collectible ON media_embeddings (collectible_id);

ALTER TABLE media_embeddings ENABLE ROW LEVEL SECURITY;

-- Which embedding model, if any, took part in each analysis (null: text match only), so the
-- dashboard can compare hybrid and text-only answers.
ALTER TABLE recognition_analyses ADD COLUMN visual_model VARCHAR(100);
