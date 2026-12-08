-- Comments on products (the photo cards in the feed), in the same table as seek comments so
-- replies and comment likes work unchanged. A comment belongs to exactly one seek or one product;
-- replies copy their top-level comment's seek or product.
ALTER TABLE comments ALTER COLUMN reel_id DROP NOT NULL;
ALTER TABLE comments ADD COLUMN IF NOT EXISTS product_id VARCHAR(64) REFERENCES products(id) ON DELETE CASCADE;

ALTER TABLE comments DROP CONSTRAINT IF EXISTS comments_one_target;
ALTER TABLE comments ADD CONSTRAINT comments_one_target CHECK ((reel_id IS NULL) <> (product_id IS NULL));

CREATE INDEX IF NOT EXISTS idx_comments_product_id ON comments(product_id) WHERE product_id IS NOT NULL;
