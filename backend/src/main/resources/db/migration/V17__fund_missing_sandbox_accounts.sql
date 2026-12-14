-- One-time fictitious sandbox credit. Existing balances and holds are preserved.
INSERT INTO deposit_accounts (rider_id, available_balance)
SELECT r.id, 40.00
FROM trip_riders r
WHERE r.category IN ('CONTRACTOR', 'VISITOR')
  AND NOT EXISTS (SELECT 1 FROM deposit_accounts a WHERE a.rider_id = r.id);
