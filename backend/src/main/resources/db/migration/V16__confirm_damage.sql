ALTER TABLE maintenance_tickets ADD COLUMN trip_id BIGINT REFERENCES trips(id) ON DELETE CASCADE;
ALTER TABLE maintenance_tickets ADD COLUMN damage_status VARCHAR(20)
    CHECK (damage_status IN ('PENDING', 'CONFIRMED', 'REJECTED'));

ALTER TABLE maintenance_tickets
    ADD CONSTRAINT maintenance_tickets_damage_fields_check CHECK ((trip_id IS NULL) = (damage_status IS NULL));

ALTER TABLE trips ADD COLUMN damage_charge NUMERIC(12, 2) CHECK (damage_charge > 0);
