CREATE TABLE client_pricing (
    id BIGINT PRIMARY KEY CHECK (id = 1),
    price_per_km NUMERIC(12,2) NOT NULL CHECK (price_per_km > 0),
    changed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    changed_by VARCHAR(120) NOT NULL
);
INSERT INTO client_pricing VALUES (1, 0.10, TIMESTAMP WITH TIME ZONE '1970-01-01 00:00:00+00', 'system');
ALTER TABLE trips ADD COLUMN client_price_per_km NUMERIC(12,2) CHECK (client_price_per_km > 0);
UPDATE trips SET client_price_per_km = 0.10 WHERE ended_at IS NOT NULL;
ALTER TABLE trips ADD CONSTRAINT trips_client_price_at_end CHECK (
    (ended_at IS NULL AND client_price_per_km IS NULL) OR
    (ended_at IS NOT NULL AND client_price_per_km IS NOT NULL)
);
