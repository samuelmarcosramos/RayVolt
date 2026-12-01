INSERT INTO trip_policies (category, allowed_from, allowed_until, time_zone,
                           minimum_battery, max_minutes, overtime_rate)
SELECT defaults.category, TIME '00:00:00', TIME '00:00:00', 'Europe/Lisbon', 10, 30, 0.50
FROM (VALUES ('WORKER'), ('SECURITY_GUARD'), ('CONTRACTOR'), ('VISITOR')) AS defaults(category)
WHERE NOT EXISTS (SELECT 1 FROM trip_policies existing WHERE existing.category = defaults.category);

-- Preserve configured type restrictions when upgrading an existing database.
INSERT INTO trip_policy_types (category, scooter_type)
SELECT policies.category, types.scooter_type
FROM trip_policies policies
CROSS JOIN (VALUES ('standard'), ('cargo'), ('patrol')) AS types(scooter_type)
WHERE policies.category IN ('WORKER', 'SECURITY_GUARD', 'CONTRACTOR', 'VISITOR')
  AND NOT EXISTS (SELECT 1 FROM trip_policy_types existing WHERE existing.category = policies.category);
