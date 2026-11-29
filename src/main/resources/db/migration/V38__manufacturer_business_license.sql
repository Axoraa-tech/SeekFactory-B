-- Business licence document uploaded with the verification form. Stored privately (never public):
-- only the factory itself and admins can open it.
ALTER TABLE manufacturers ADD COLUMN IF NOT EXISTS business_license_key VARCHAR(255);
ALTER TABLE manufacturers ADD COLUMN IF NOT EXISTS business_license_name VARCHAR(255);
ALTER TABLE manufacturers ADD COLUMN IF NOT EXISTS business_license_uploaded_at TIMESTAMP WITH TIME ZONE;
