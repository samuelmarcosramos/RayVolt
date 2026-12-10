ALTER TABLE trips ADD COLUMN damage_charge NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE trips ADD COLUMN held_amount NUMERIC(12,2);
ALTER TABLE trips ADD COLUMN captured_amount NUMERIC(12,2);
ALTER TABLE trips ADD COLUMN released_amount NUMERIC(12,2);
ALTER TABLE trips ADD CONSTRAINT trip_deposit_settlement_valid CHECK (
    (held_amount IS NULL AND captured_amount IS NULL AND released_amount IS NULL)
    OR (held_amount IS NOT NULL AND captured_amount IS NOT NULL AND released_amount IS NOT NULL
        AND held_amount >= 0 AND captured_amount >= 0 AND released_amount >= 0
        AND captured_amount + released_amount = held_amount)
);
