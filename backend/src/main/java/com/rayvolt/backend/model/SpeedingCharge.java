package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

/** A fee charged to the rider for going over a zone's speed limit during a trip. */
@Entity
@Table(name = "speeding_charges")
@Schema(description = "Speeding fee of a trip: the zone, the speed telemetry reported and the limit at that time",
        example = """
        {"zoneId": 2, "zoneName": "Production yard", "speedKmh": 18.4, "limitKmh": 10, "amount": 2.00,
         "recordedAt": "2026-12-12T10:04:12Z"}""")
public class SpeedingCharge {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long zoneId;
    private String zoneName;
    private double speedKmh;
    private int limitKmh;
    private BigDecimal amount;
    private Instant recordedAt;

    protected SpeedingCharge() { }

    SpeedingCharge(SpeedZone zone, double speedKmh, BigDecimal amount, Instant recordedAt) {
        this.zoneId = zone.getId();
        this.zoneName = zone.getName();
        this.speedKmh = speedKmh;
        this.limitKmh = zone.getSpeedLimitKmh();
        this.amount = amount;
        this.recordedAt = recordedAt;
    }

    public Long getZoneId() { return zoneId; }
    public String getZoneName() { return zoneName; }
    public double getSpeedKmh() { return speedKmh; }
    public int getLimitKmh() { return limitKmh; }
    public BigDecimal getAmount() { return amount; }
    public Instant getRecordedAt() { return recordedAt; }
}
