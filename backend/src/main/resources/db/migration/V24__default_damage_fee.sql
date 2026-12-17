INSERT INTO trip_rules (minimum_battery, grace_minutes, overtime_rate, no_hub_fee,
                        damage_fee, speeding_fee, deposit_amount, changed_by, changed_at)
SELECT minimum_battery, grace_minutes, overtime_rate, no_hub_fee,
       50.00, speeding_fee, deposit_amount, 'system', CURRENT_TIMESTAMP
FROM trip_rules
WHERE id = (SELECT max(id) FROM trip_rules) AND damage_fee = 0 AND changed_by = 'system';
