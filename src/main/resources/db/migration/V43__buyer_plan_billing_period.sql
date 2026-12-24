-- Admin-editable billing period of each buyer plan (Admin > Pricing Config). Buyer plans were shown
-- as "/ month" but are paid once and never expire, so every plan starts as a one-time fee.
ALTER TABLE buyer_plans
    ADD COLUMN IF NOT EXISTS billing_period VARCHAR(16) NOT NULL DEFAULT 'ONE_TIME'
        CHECK (billing_period IN ('ONE_TIME', 'MONTHLY', 'YEARLY'));
