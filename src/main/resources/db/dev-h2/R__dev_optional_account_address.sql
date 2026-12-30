ALTER TABLE account_addresses ALTER COLUMN postal_code DROP NOT NULL;
ALTER TABLE account_addresses ALTER COLUMN street DROP NOT NULL;
ALTER TABLE account_addresses ALTER COLUMN house_number DROP NOT NULL;
ALTER TABLE account_addresses ALTER COLUMN neighborhood DROP NOT NULL;
ALTER TABLE account_addresses ALTER COLUMN city DROP NOT NULL;
ALTER TABLE account_addresses ALTER COLUMN state DROP NOT NULL;
