-- Recognition limits shared by every backend instance (plan phase 1.1).
-- Before this, the per-user limit and the idempotency cache lived in each instance's memory,
-- so the cap on paid vision calls did not hold once more than one instance ran.

CREATE TABLE recognition_usage (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    used_at TIMESTAMPTZ NOT NULL
);

-- Serves both the per-user window count and the purge of old rows.
CREATE INDEX idx_recognition_usage_user_used_at ON recognition_usage(user_id, used_at);
CREATE INDEX idx_recognition_usage_used_at ON recognition_usage(used_at);

CREATE TABLE recognition_idempotency (
    cache_key VARCHAR(100) PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    response TEXT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_recognition_idempotency_user_id ON recognition_idempotency(user_id);
CREATE INDEX idx_recognition_idempotency_expires_at ON recognition_idempotency(expires_at);

-- Same rule as V5/V7: only the Spring API reads these tables, never Supabase's Data API.
ALTER TABLE recognition_usage ENABLE ROW LEVEL SECURITY;
ALTER TABLE recognition_idempotency ENABLE ROW LEVEL SECURITY;
