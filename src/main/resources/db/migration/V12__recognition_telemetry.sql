-- Plan phase 3: per-analysis telemetry for evaluation and the quality dashboard.
-- prompt_version: which prompt produced the answer (recognition.prompt-version or an admin override)
-- latency_ms:     duration of the vision call, for p50/p95
-- *_tokens:       usage reported by Gemini (usageMetadata), for cost per scan

ALTER TABLE recognition_analyses ADD COLUMN prompt_version VARCHAR(40);
ALTER TABLE recognition_analyses ADD COLUMN latency_ms INT CHECK (latency_ms IS NULL OR latency_ms >= 0);
ALTER TABLE recognition_analyses ADD COLUMN input_tokens INT CHECK (input_tokens IS NULL OR input_tokens >= 0);
ALTER TABLE recognition_analyses ADD COLUMN output_tokens INT CHECK (output_tokens IS NULL OR output_tokens >= 0);

-- The dashboard reads analyses by time window across all users.
CREATE INDEX idx_recognition_analyses_analyzed_at ON recognition_analyses(analyzed_at);
