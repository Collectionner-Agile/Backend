-- Catalogue photos and avatars can live in object storage (media.storage.provider=supabase).
-- The row keeps the public URL in media_url and the object key here, to read or delete it.
-- Null for photos still stored inline as data: URIs (the default provider, and old rows
-- until InlineMediaBackfill moves them).

ALTER TABLE media_assets ADD COLUMN storage_key VARCHAR(300);

-- The backfill looks for inline photos that still have no object.
CREATE INDEX idx_media_assets_inline ON media_assets (id) WHERE storage_key IS NULL;
