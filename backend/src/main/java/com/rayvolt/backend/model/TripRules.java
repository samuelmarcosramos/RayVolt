package com.rayvolt.backend.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;

@Entity
@Immutable
@Table(name = "trip_rules")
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
