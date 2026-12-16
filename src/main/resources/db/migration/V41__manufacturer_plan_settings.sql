-- Admin-editable allowances for each factory membership plan (Admin > Pricing Config), next to
-- the yearly price from V39:
--   product_limit  products a factory on the plan may list (1000 = unlimited)
--   video_limit    video seeks a factory on the plan may post (1000 = unlimited)
--   free_slots     Basic only: how many approved factories get the Basic listing free; later ones pay
-- A NULL column falls back to the built-in value in ManufacturerPlan.
ALTER TABLE manufacturer_plan_prices
    ADD COLUMN IF NOT EXISTS product_limit INTEGER CHECK (product_limit BETWEEN 1 AND 1000),
    ADD COLUMN IF NOT EXISTS video_limit   INTEGER CHECK (video_limit BETWEEN 0 AND 1000),
    ADD COLUMN IF NOT EXISTS free_slots    INTEGER CHECK (free_slots >= 0);

-- The Basic listing's yearly fee was hard-coded on the plan card as USD 300 from the 501st factory;
-- it now lives here so admins can change it. Seeks were never capped, so videos start unlimited.
UPDATE manufacturer_plan_prices SET price_usd = 300, free_slots = 500
WHERE code = 'BASIC' AND price_usd = 0;
