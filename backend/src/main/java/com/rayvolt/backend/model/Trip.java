package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ConflictException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.*;
import org.hibernate.annotations.BatchSize;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "trips")
@Schema(description = "A rider's trip; the end fields stay null while it runs. Charges are in EUR", example = """
        {"id": 57, "riderId": 4, "scooterId": 12, "startedAt": "2026-12-10T10:00:00Z", "startHubId": 1, "rules": {"id": 3, "values": {"minimumBattery": 20, "graceMinutes": 5, "overtimeRate": 0.25, "noHubFee": 5.00, "damageFee": 50.00, "speedingFee": 10.00, "depositAmount": 20.00}, "changedBy": "7", "changedAt": "2026-12-01T09:00:00Z"}, "endedAt": "2026-12-10T10:41:00Z", "cancelledAt": null, "cancellationReason": null, "unlockConfirmed": true, "endHubId": 2, "endLat": 40.6302, "endLon": -8.6571, "kmRidden": 3.4, "overtimeMinutes": 6, "overtimeCharge": 1.50, "noHubCharge": 0.00, "depositSettlement": {"heldAmount": 20.00, "capturedAmount": 1.50, "releasedAmount": 18.50}, "totalCharge": 1.50}""")
public class Trip {
    public static final int GRACE_MINUTES = 5;
    public static final BigDecimal NO_HUB_FEE = new BigDecimal("5.00");
    public static final BigDecimal SPEEDING_FEE = new BigDecimal("2.00");
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long riderId;
    private Long scooterId;
    private Instant startedAt;
    private Long startHubId;
    private double startOdometerKm;
    private int maxMinutes;
    private BigDecimal overtimeRate;
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "rules_id")
    private TripRules rules;
    private Instant endedAt;
    private Instant cancelledAt;
    private String cancellationReason;
    private boolean unlockConfirmed;
    private Long endHubId;
    private Double endLat;
    private Double endLon;
    private Double kmRidden;
    private long overtimeMinutes;
    private BigDecimal overtimeCharge;
    private BigDecimal noHubCharge;
    private BigDecimal damageCharge;
    private BigDecimal pendingCharge = BigDecimal.ZERO;
    private BigDecimal clientPricePerKm;
    @Embedded private DepositSettlement depositSettlement;
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "trip_id", nullable = false)
    @OrderBy("recordedAt, id")
    // EAGER because open-in-view is off and trips are serialized after the transaction; BatchSize loads the
    // charges of up to 50 trips in one query instead of one query per trip (trip history, KPIs).
    @BatchSize(size = 50)
    private List<SpeedingCharge> speedingCharges = new ArrayList<>();

    protected Trip() { }

    public Trip(Long scooterId, Instant startedAt, Long startHubId, double startOdometerKm,
            int maxMinutes, BigDecimal overtimeRate) {
        if (scooterId == null || scooterId <= 0 || startedAt == null || startHubId == null
                || startHubId <= 0 || !Double.isFinite(startOdometerKm) || startOdometerKm < 0
                || maxMinutes <= 0 || overtimeRate == null || overtimeRate.signum() < 0) {
            throw new IllegalArgumentException("Valid trip start and pricing are required");
        }
        this.scooterId = scooterId;
        this.startedAt = startedAt;
        this.startHubId = startHubId;
        this.startOdometerKm = startOdometerKm;
        this.maxMinutes = maxMinutes;
        this.overtimeRate = overtimeRate;
    }

    public Trip(Long riderId, Long scooterId, Instant startedAt, Long startHubId, double startOdometerKm,
            int maxMinutes, BigDecimal overtimeRate) {
        this(scooterId, startedAt, startHubId, startOdometerKm, maxMinutes, overtimeRate);
        if (riderId == null || riderId <= 0) {
            throw new IllegalArgumentException("Rider ID must be positive");
        }
        this.riderId = riderId;
    }

    public Trip(Long riderId, Long scooterId, Instant startedAt, Long startHubId, double startOdometerKm,
            int maxMinutes, TripRules rules) {
        this(riderId, scooterId, startedAt, startHubId, startOdometerKm, maxMinutes, rules.getValues().overtimeRate());
        this.rules = rules;
    }

    public TripRules getRules() { return rules; }

    @JsonIgnore
    public BigDecimal getClientPricePerKm() { return clientPricePerKm; }

    public Long getRiderId() { return riderId; }

    public void requireActive() {
        if (endedAt != null || cancelledAt != null) {
            throw new ConflictException("Trip has already ended");
        }
    }

    public void end(Instant now, ScooterState state, Long hubId) {
        end(now, state, hubId, ClientPricing.DEFAULT_PRICE);
    }

    public void end(Instant now, ScooterState state, Long hubId, BigDecimal clientPrice) {
        requireActive();
        BigDecimal rate = ClientPricing.requirePrice(clientPrice);
        if (now.isBefore(startedAt) || state.getOdometerKm() < startOdometerKm) {
            throw new ConflictException("Trip time or telemetry distance is inconsistent");
        }
        Duration extra = Duration.between(startedAt.plus(Duration.ofMinutes((long) maxMinutes + (rules == null ? GRACE_MINUTES : rules.getValues().graceMinutes()))), now);
        overtimeMinutes = extra.isNegative() || extra.isZero() ? 0
                : extra.toMinutes() + (extra.minusMinutes(extra.toMinutes()).isZero() ? 0 : 1);
        overtimeCharge = overtimeRate.multiply(BigDecimal.valueOf(overtimeMinutes));
        noHubCharge = hubId == null ? (rules == null ? NO_HUB_FEE : rules.getValues().noHubFee()) : new BigDecimal("0.00");
        clientPricePerKm = rate;
        endedAt = now;
        endHubId = hubId;
        endLat = state.getLat();
        endLon = state.getLon();
        kmRidden = state.getOdometerKm() - startOdometerKm;
    }

    public BigDecimal maxDamageFee() {
        return rules == null ? BigDecimal.ZERO : rules.getValues().damageFee();
    }

    public void chargeDamage(BigDecimal fee) {
        if (endedAt == null) {
            throw new ConflictException("Damage can only be charged on an ended trip");
        }
        if (damageCharge != null) {
            throw new ConflictException("Damage has already been charged on this trip");
        }
        if (fee == null || fee.signum() <= 0) {
            throw new BadRequestException("Damage fee must be more than 0");
        }
        if (fee.stripTrailingZeros().scale() > 2) {
            throw new BadRequestException("Damage fee can have at most 2 decimal places");
        }
        BigDecimal max = maxDamageFee();
        if (fee.compareTo(max) > 0) {
            throw new BadRequestException("Damage fee must be at most " + max.setScale(2) + " EUR");
        }
        damageCharge = fee.setScale(2);
    }

    /**
     * Charges the trip's speeding fee when the speed is over the zone's limit.
     * Returns false when the speed is allowed or this trip was already charged in that zone.
     */
    public boolean chargeSpeeding(SpeedZone zone, double speedKmh, Instant at) {
        requireActive();
        if (!zone.isSpeeding(speedKmh)
                || speedingCharges.stream().anyMatch(charge -> charge.getZoneId().equals(zone.getId()))) {
            return false;
        }
        BigDecimal fee = rules == null ? SPEEDING_FEE : rules.getValues().speedingFee();
        speedingCharges.add(new SpeedingCharge(zone, speedKmh, fee, at));
        return true;
    }

    public void confirmUnlock() {
        requireActive();
        unlockConfirmed = true;
    }

    public void cancel(Instant now, String reason) {
        requireActive();
        cancelledAt = now;
        cancellationReason = reason;
    }

    public void settleDeposit(DepositSettlement settlement) {
        if (endedAt == null) throw new IllegalStateException("A deposit is settled only after the trip ends");
        depositSettlement = settlement;
    }

    public void setPendingCharge(BigDecimal pendingCharge) {
        if (pendingCharge == null || pendingCharge.signum() < 0) {
            throw new IllegalArgumentException("Pending charge must not be negative");
        }
        this.pendingCharge = pendingCharge.setScale(2);
    }

    public DepositSettlement getDepositSettlement() { return depositSettlement; }
    public BigDecimal getTotalCharge() {
        if (endedAt == null) return BigDecimal.ZERO;
        BigDecimal total = overtimeCharge.add(noHubCharge).add(getSpeedingCharge());
        return damageCharge == null ? total : total.add(damageCharge);
    }

    public Instant getCancelledAt() { return cancelledAt; }
    public String getCancellationReason() { return cancellationReason; }
    public boolean isUnlockConfirmed() { return unlockConfirmed; }
    public Long getId() { return id; }
    public Long getScooterId() { return scooterId; }
    public Instant getStartedAt() { return startedAt; }
    public Long getStartHubId() { return startHubId; }
    public Instant getEndedAt() { return endedAt; }
    public Long getEndHubId() { return endHubId; }
    public Double getEndLat() { return endLat; }
    public Double getEndLon() { return endLon; }
    public Double getKmRidden() { return kmRidden; }
    public long getOvertimeMinutes() { return overtimeMinutes; }
    public BigDecimal getOvertimeCharge() { return overtimeCharge; }
    public BigDecimal getNoHubCharge() { return noHubCharge; }
    public BigDecimal getDamageCharge() { return damageCharge; }
    public BigDecimal getPendingCharge() { return pendingCharge == null ? BigDecimal.ZERO : pendingCharge; }
    public List<SpeedingCharge> getSpeedingCharges() { return List.copyOf(speedingCharges); }

    /** Sum of the speeding fees of this trip. */
    public BigDecimal getSpeedingCharge() {
        return speedingCharges.stream().map(SpeedingCharge::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
