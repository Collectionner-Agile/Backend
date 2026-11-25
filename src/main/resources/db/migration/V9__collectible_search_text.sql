-- Accent-free, lower-case text of each collectible (plan phase 1.2). Recognition shortlists
-- candidates with LIKE on this column instead of loading the whole catalogue per photo.
-- The application fills it: entity callbacks on every write, and CollectibleSearchTextBackfill
-- at startup for rows that existed before this migration.

ALTER TABLE collectibles ADD COLUMN search_text TEXT;

-- A trigram index makes LIKE '%token%' fast. pg_trgm ships with PostgreSQL and is available on
-- Supabase (which keeps extensions in the "extensions" schema). If this role cannot install it,
-- the search still works, only slower.
DO $$
DECLARE
    trgm_schema TEXT;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'pg_trgm') THEN
        IF EXISTS (SELECT 1 FROM pg_namespace WHERE nspname = 'extensions') THEN
            CREATE EXTENSION pg_trgm WITH SCHEMA extensions;
        ELSE
            CREATE EXTENSION pg_trgm;
        END IF;
    END IF;
    SELECT n.nspname INTO trgm_schema
    FROM pg_extension e JOIN pg_namespace n ON n.oid = e.extnamespace
    WHERE e.extname = 'pg_trgm';
    EXECUTE format(
        'CREATE INDEX IF NOT EXISTS idx_collectibles_search_text_trgm ON collectibles USING gin (search_text %I.gin_trgm_ops)',
        trgm_schema);
EXCEPTION
    WHEN insufficient_privilege OR undefined_file OR undefined_object THEN
        RAISE NOTICE 'pg_trgm unavailable (%): collectibles.search_text has no trigram index', SQLERRM;
END
$$;
