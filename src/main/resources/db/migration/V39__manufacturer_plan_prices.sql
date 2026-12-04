-- Factory membership plan prices, editable by admins (Admin > Pricing Config).
-- Seeded with the prices that were hard-coded in ManufacturerPlan. Payments read the price from
-- here, so a change applies to the next payment; payments already submitted keep their amount.
CREATE TABLE IF NOT EXISTS manufacturer_plan_prices (
    code       VARCHAR(20)    PRIMARY KEY,
    price_usd  NUMERIC(12, 2) NOT NULL CHECK (price_usd >= 0),
    updated_at TIMESTAMP      NOT NULL DEFAULT NOW()
);

INSERT INTO manufacturer_plan_prices (code, price_usd) VALUES
    ('BASIC', 0),
    ('PREMIUM', 1000),
    ('VIP', 10000),
    ('STRATEGIC', 20000)
ON CONFLICT (code) DO NOTHING;
