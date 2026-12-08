ALTER TABLE maintenance_tickets
    ADD COLUMN assigned_technician_id BIGINT REFERENCES users(id);

CREATE INDEX maintenance_tickets_status_deadline_idx
    ON maintenance_tickets(status, sla_deadline);
