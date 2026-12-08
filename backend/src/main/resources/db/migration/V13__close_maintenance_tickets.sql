ALTER TABLE maintenance_tickets ADD COLUMN fault_related BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE maintenance_tickets ADD COLUMN close_note VARCHAR(500);
ALTER TABLE maintenance_tickets ADD COLUMN closed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE maintenance_tickets ADD COLUMN closed_late BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE maintenance_tickets
    ADD CONSTRAINT maintenance_tickets_close_fields_check CHECK (
        (status = 'CLOSED' AND close_note IS NOT NULL AND length(trim(close_note)) > 0 AND closed_at IS NOT NULL)
        OR
        (status <> 'CLOSED' AND close_note IS NULL AND closed_at IS NULL AND closed_late = FALSE)
    );
