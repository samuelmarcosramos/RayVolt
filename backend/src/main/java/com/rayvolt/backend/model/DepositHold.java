package com.rayvolt.backend.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "deposit_holds")
public class DepositHold {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    private Long riderId;
    private Long tripId;
    private BigDecimal amount;
    private Instant heldAt;
    private String status = "HELD";
    private BigDecimal capturedAmount = BigDecimal.ZERO;

    protected DepositHold() { }

    public DepositHold(Long riderId, BigDecimal amount, Instant heldAt) {
        this.riderId = riderId;
        this.amount = amount;
        this.heldAt = heldAt;
    }

    public void attachTo(Long tripId) {
        if (tripId == null || tripId <= 0 || this.tripId != null) {
            throw new IllegalArgumentException("A hold can be attached to one persisted trip");
        }
        this.tripId = tripId;
    }

    public boolean isHeld() { return "HELD".equals(status); }

    public void release() { status = "RELEASED"; }

    public void capture(BigDecimal captured) {
        capturedAmount = captured;
        status = "CAPTURED";
    }

    public Long getRiderId() { return riderId; }
    public String getStatus() { return status; }
    public BigDecimal getCapturedAmount() { return capturedAmount; }
    public Long getId() { return id; }
    public Long getTripId() { return tripId; }
    public BigDecimal getAmount() { return amount; }
    public Instant getHeldAt() { return heldAt; }
}
