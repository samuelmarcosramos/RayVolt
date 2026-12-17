ALTER TABLE deposit_accounts ADD COLUMN card_token VARCHAR(64);
ALTER TABLE deposit_accounts ADD COLUMN card_last4 VARCHAR(4);

ALTER TABLE trips ADD COLUMN pending_charge NUMERIC(12, 2) NOT NULL DEFAULT 0.00;
