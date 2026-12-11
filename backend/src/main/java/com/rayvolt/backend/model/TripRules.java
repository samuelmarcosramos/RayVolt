package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;

@Entity
@Immutable
@Table(name = "trip_rules")
@Schema(description = "One revision of the trip rules; changedBy is the id of the client manager", example = """
        {"id": 3, "values": {"minimumBattery": 20, "graceMinutes": 5, "overtimeRate": 0.25, "noHubFee": 5.00, "damageFee": 50.00, "speedingFee": 10.00, "depositAmount": 20.00}, "changedBy": "7", "changedAt": "2026-12-01T09:00:00Z"}""")
public class TripRules {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Embedded private RuleValues values;
    private String changedBy;
    private Instant changedAt;

    protected TripRules() { }

    public TripRules(RuleValues values, String changedBy, Instant changedAt) {
        if (values == null || changedBy == null || changedBy.isBlank() || changedAt == null) {
            throw new IllegalArgumentException("Rules, author and change time are required");
        }
        this.values = values;
        this.changedBy = changedBy;
        this.changedAt = changedAt;
    }

    public Long getId() { return id; }
    public RuleValues getValues() { return values; }
    public String getChangedBy() { return changedBy; }
    public Instant getChangedAt() { return changedAt; }
}
