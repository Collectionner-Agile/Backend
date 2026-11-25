-- Training photos can live in object storage (plan phase 1.4): the row keeps only the key.
-- Rows written before this keep their bytes inline until the daily housekeeping job moves them,
-- which it does only when recognition.training-storage.provider=supabase.

ALTER TABLE recognition_training_images ADD COLUMN storage_key VARCHAR(200);
ALTER TABLE recognition_training_images ALTER COLUMN content DROP NOT NULL;
ALTER TABLE recognition_training_images
    ADD CONSTRAINT chk_recognition_training_images_location
    CHECK ((content IS NULL) <> (storage_key IS NULL));

-- Retention purge (oldest first) and the per-user history page (plan phase 1.5).
CREATE INDEX idx_recognition_training_images_created_at ON recognition_training_images(created_at);
CREATE INDEX idx_recognition_analyses_user_analyzed_at ON recognition_analyses(user_id, analyzed_at DESC);
