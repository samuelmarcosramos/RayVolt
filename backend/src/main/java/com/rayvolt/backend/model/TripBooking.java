package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import com.rayvolt.backend.errors.ConflictException;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.Duration;

@Entity
@Table(name = "trip_bookings")
@Schema(description = "A rider's booking of a scooter, valid until expiresAt", example = """
        {"scooterId": 12, "riderId": 4, "expiresAt": "2026-12-10T10:10:00Z"}""")
public class TripBooking {
    @Id private Long scooterId;
    private Long riderId;
    private Instant expiresAt;

    protected TripBooking() { }

    public TripBooking(Long scooterId, Long riderId, Instant expiresAt) {
        if (scooterId == null || scooterId <= 0 || riderId == null || riderId <= 0 || expiresAt == null) {
            throw new IllegalArgumentException("Booking scooter, rider and expiry are required");
        }
        this.scooterId = scooterId;
        this.riderId = riderId;
        this.expiresAt = expiresAt;
    }

    public static TripBooking reserve(Long scooterId, Long riderId, Instant now) {
        return new TripBooking(scooterId, riderId, now.plus(Duration.ofMinutes(10)));
    }

    public boolean isExpiredAt(Instant now) { return !now.isBefore(expiresAt); }

    public void requireOwnedBy(Long riderId, Instant now) {
        if (!this.riderId.equals(riderId) || isExpiredAt(now)) {
            throw new ConflictException("Booking belongs to another rider or has expired");
        }
    }

    public Long getRiderId() { return riderId; }
    public Instant getExpiresAt() { return expiresAt; }
    public Long getScooterId() { return scooterId; }
}
