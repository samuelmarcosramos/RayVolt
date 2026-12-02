package com.rayvolt.backend.model;

import java.time.Duration;
import java.time.Instant;

public enum MaintenanceTicketPriority {
    HIGH(Duration.ofHours(4)),
    MEDIUM(Duration.ofHours(24)),
    LOW(Duration.ofHours(72));

    private final Duration sla;

    MaintenanceTicketPriority(Duration sla) {
        this.sla = sla;
    }

    public Instant deadlineFrom(Instant createdAt) {
        return createdAt.plus(sla);
    }
}
