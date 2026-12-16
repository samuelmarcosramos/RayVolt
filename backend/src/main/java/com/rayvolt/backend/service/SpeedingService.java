package com.rayvolt.backend.service;

import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.model.SpeedZone;
import com.rayvolt.backend.model.TelemetryReading;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.repository.SpeedZoneRepository;
import com.rayvolt.backend.repository.TripRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Charges riders who go over a zone's speed limit, from the telemetry of their trip (PT-69). */
@Service
public class SpeedingService {
    private static final Logger LOG = LoggerFactory.getLogger(SpeedingService.class);
    private final SpeedZoneRepository zones;
    private final TripRepository trips;

    public SpeedingService(SpeedZoneRepository zones, TripRepository trips) {
        this.zones = zones;
        this.trips = trips;
    }

    /** Called with the scooter row locked, so a trip end cannot run at the same time. */
    @Transactional
    public void check(Scooter scooter, TelemetryReading reading) {
        if (scooter.getStatus() != ScooterStatus.IN_USE || reading.speedKmh() <= 0) {
            return;
        }
        Trip trip = trips.findByScooterIdAndEndedAtIsNullAndCancelledAtIsNull(scooter.getId()).orElse(null);
        if (trip == null || reading.timestamp().isBefore(trip.getStartedAt())) {
            return;
        }
        boolean charged = false;
        for (SpeedZone zone : zones.findAllByOrderByIdAsc()) {
            if (zone.contains(reading.lat(), reading.lon())
                    && trip.chargeSpeeding(zone, reading.speedKmh(), reading.timestamp())) {
                LOG.info("Trip {} charged for {} km/h in zone {} (limit {} km/h)", trip.getId(),
                        reading.speedKmh(), zone.getName(), zone.getSpeedLimitKmh());
                charged = true;
            }
        }
        if (charged) {
            trips.save(trip);
        }
    }
}
