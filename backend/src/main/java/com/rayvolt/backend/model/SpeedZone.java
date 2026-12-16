package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.*;

/** A fixed circular zone of the site with a speed limit set by the client manager. */
@Entity
@Table(name = "speed_zones")
@Schema(description = "Fixed zone of the site where a speed limit applies", example = """
        {"id": 2, "name": "Production yard", "lat": 40.6043, "lon": -8.7202, "radiusMeters": 120, "speedLimitKmh": 10}""")
public class SpeedZone {
    public static final int MIN_LIMIT_KMH = 5;
    public static final int MAX_LIMIT_KMH = 25;
    static final String LIMIT_RULE = "Speed limit must be between " + MIN_LIMIT_KMH + " and " + MAX_LIMIT_KMH + " km/h";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private double lat;
    private double lon;
    private int radiusMeters;
    private int speedLimitKmh;

    protected SpeedZone() { }

    public SpeedZone(Long id, String name, double lat, double lon, int radiusMeters, int speedLimitKmh) {
        this.id = id;
        this.name = name;
        this.lat = lat;
        this.lon = lon;
        this.radiusMeters = radiusMeters;
        changeSpeedLimit(speedLimitKmh);
    }

    public void changeSpeedLimit(Integer kmh) {
        if (kmh == null || kmh < MIN_LIMIT_KMH || kmh > MAX_LIMIT_KMH) {
            throw new BadRequestException(LIMIT_RULE);
        }
        speedLimitKmh = kmh;
    }

    /** True when the point lies inside the zone or on its edge. */
    public boolean contains(double pointLat, double pointLon) {
        return ScooterState.distanceKm(lat, lon, pointLat, pointLon) * 1000 <= radiusMeters;
    }

    /** True when the speed is above the limit; a speed at the limit is allowed. */
    public boolean isSpeeding(double speedKmh) {
        return speedKmh > speedLimitKmh;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public double getLat() { return lat; }
    public double getLon() { return lon; }
    public int getRadiusMeters() { return radiusMeters; }
    public int getSpeedLimitKmh() { return speedLimitKmh; }
}
