-- HU11: the AI's reference price range in soles, next to the condition score. Optional: the model
-- may not be able to estimate one. It is separate from a piece's declared value and sale prices.

ALTER TABLE condition_assessments ADD COLUMN price_min INT;
ALTER TABLE condition_assessments ADD COLUMN price_max INT;
ALTER TABLE condition_assessments ADD CONSTRAINT ck_condition_assessments_price CHECK (
    (price_min IS NULL AND price_max IS NULL)
    OR (price_min IS NOT NULL AND price_max IS NOT NULL
        AND price_min >= 1 AND price_max >= price_min AND price_max <= 1000000));

ALTER TABLE collectibles ADD COLUMN ai_price_min INT;
ALTER TABLE collectibles ADD COLUMN ai_price_max INT;
-- A piece carries a price only together with the score it came with.
ALTER TABLE collectibles ADD CONSTRAINT ck_collectibles_ai_price CHECK (
    (ai_price_min IS NULL AND ai_price_max IS NULL)
    OR (ai_price_min IS NOT NULL AND ai_price_max IS NOT NULL AND ai_condition_score IS NOT NULL
        AND ai_price_min >= 1 AND ai_price_max >= ai_price_min AND ai_price_max <= 1000000));
