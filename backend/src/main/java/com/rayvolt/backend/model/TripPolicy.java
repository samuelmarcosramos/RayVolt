package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.ForbiddenException;
import jakarta.persistence.*;
import java.time.*;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Entity
@Table(name = "trip_policies")
public class TripPolicy {
    public static final String MAX_MINUTES_POSITIVE = "Max trip time must be greater than 0 minutes";
    public static final String HOURS_REQUIRED = "Start and end hour are required";
    public static final String TYPES_REQUIRED = "Choose at least one scooter type";
    public static final String UNKNOWN_TYPE = "Unknown scooter type";

    @Id @Enumerated(EnumType.STRING) private RiderCategory category;
    private LocalTime allowedFrom;
    private LocalTime allowedUntil;
    private String timeZone;
    private int maxMinutes;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "trip_policy_types", joinColumns = @JoinColumn(name = "category"))
    @Column(name = "scooter_type")
    private Set<String> allowedTypes;

    protected TripPolicy() { }

    public TripPolicy(RiderCategory category, LocalTime allowedFrom, LocalTime allowedUntil,
            String timeZone, int maxMinutes, Set<String> allowedTypes) {
        if (category == null || allowedFrom == null || allowedUntil == null || timeZone == null
                || maxMinutes <= 0
                || allowedTypes == null
                || allowedTypes.isEmpty() || allowedTypes.stream().anyMatch(t -> t == null || t.isBlank())) {
            throw new IllegalArgumentException("Valid trip policy values are required");
        }
        ZoneId.of(timeZone);
        this.category = category;
        this.allowedFrom = allowedFrom;
        this.allowedUntil = allowedUntil;
        this.timeZone = timeZone;
        this.maxMinutes = maxMinutes;
        this.allowedTypes = allowedTypes.stream().map(t -> t.strip().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
    }

    /** Trips keep the max time they started with, so a change applies to new trips only. */
    public void changeMaxMinutes(Integer minutes) {
        if (minutes == null || minutes <= 0) {
            throw new BadRequestException(MAX_MINUTES_POSITIVE);
        }
        this.maxMinutes = minutes;
    }

    /**
     * Bookings and trip starts are refused outside these hours; trips already running are not stopped.
     * The same start and end hour means all day, and an end before the start crosses midnight.
     */
    public void changeHours(LocalTime from, LocalTime until) {
        if (from == null || until == null) {
            throw new BadRequestException(HOURS_REQUIRED);
        }
        this.allowedFrom = from;
        this.allowedUntil = until;
    }

    /** A booking or trip start on a removed type is refused; trips already running are not stopped. */
    public void changeTypes(Set<String> types) {
        if (types == null || types.isEmpty()) {
            throw new BadRequestException(TYPES_REQUIRED);
        }
        Set<String> normalized = types.stream()
                .map(type -> type == null ? "" : type.strip().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        if (!Scooter.TYPES.containsAll(normalized)) {
            throw new BadRequestException(UNKNOWN_TYPE);
        }
        allowedTypes.clear();
        allowedTypes.addAll(normalized);
    }

    public List<String> getAllowedTypes() {
        return Scooter.TYPES.stream().filter(allowedTypes::contains).toList();
    }

    public void requireAllowed(Instant now, String type, int battery, int minimumBattery) {
        if (!allowedTypes.contains(type.toLowerCase(Locale.ROOT))) {
            throw new ForbiddenException("This rider category cannot use scooter type " + type);
        }
        LocalTime time = now.atZone(zone()).toLocalTime();
        boolean allowed = allowedFrom.equals(allowedUntil)
                || (allowedFrom.isBefore(allowedUntil)
                    ? !time.isBefore(allowedFrom) && time.isBefore(allowedUntil)
                    : !time.isBefore(allowedFrom) || time.isBefore(allowedUntil));
        if (!allowed) {
            throw new ForbiddenException("Scooter use is allowed from " + allowedFrom + " until "
                    + allowedUntil + " (" + timeZone + ")");
        }
        if (battery < minimumBattery) {
            throw new ConflictException("Battery must be at least " + minimumBattery + "%");
        }
    }

    public ZoneId zone() { return ZoneId.of(timeZone); }
    public LocalTime getAllowedFrom() { return allowedFrom; }
    public LocalTime getAllowedUntil() { return allowedUntil; }
    public String getTimeZone() { return timeZone; }
    public RiderCategory getCategory() { return category; }
    public boolean allowsType(String type) { return allowedTypes.contains(type.toLowerCase(Locale.ROOT)); }
    public int getMaxMinutes() { return maxMinutes; }
}
