package com.rayvolt.backend.service;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.SpeedZoneRepository;
import com.rayvolt.backend.repository.TripRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("PT-69")
class SpeedingServiceTest {
    private static final Instant START = Instant.parse("2026-12-12T10:00:00Z");
    private static final double YARD_LAT = 40.6043;
    private static final double YARD_LON = -8.7202;
    private final SpeedZoneRepository zones = mock(SpeedZoneRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final SpeedingService service = new SpeedingService(zones, trips);
    private final Scooter scooter = new Scooter(7L, "Standard", 1L, ScooterStatus.IN_USE);
    private Trip trip;

    @BeforeEach
    void activeTrip() {
        when(zones.findAllByOrderByIdAsc()).thenReturn(List.of(
                new SpeedZone(2L, "Production yard", YARD_LAT, YARD_LON, 120, 10),
                new SpeedZone(3L, "Loading docks", 40.6020, -8.7135, 110, 15)));
        trip = new Trip(3L, 7L, START, 1L, 0, 30, new BigDecimal("0.50"));
        when(trips.findByScooterIdAndEndedAtIsNullAndCancelledAtIsNull(7L)).thenReturn(Optional.of(trip));
    }

    private static TelemetryReading reading(int second, double speed, double lat, double lon) {
        return new TelemetryReading(7L, START.plusSeconds(second), 80, false, speed, null, lat, lon,
                PositionStatus.MOVING, false);
    }

    @Test
    void aSpeedAboveTheLimitInsideTheZoneIsCharged() {
        service.check(scooter, reading(30, 10.5, YARD_LAT, YARD_LON));
        assertThat(trip.getSpeedingCharges()).extracting(SpeedingCharge::getZoneName, SpeedingCharge::getSpeedKmh)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Production yard", 10.5));
        verify(trips).save(trip);
    }

    @Test
    void aSpeedAtTheLimitIsNotCharged() {
        service.check(scooter, reading(30, 10, YARD_LAT, YARD_LON));
        assertThat(trip.getSpeedingCharges()).isEmpty();
        verify(trips, never()).save(any());
    }

    @Test
    void speedingOutsideEveryZoneIsNotCharged() {
        service.check(scooter, reading(30, 24, 40.6108, -8.7175));
        assertThat(trip.getSpeedingCharges()).isEmpty();
        verify(trips, never()).save(any());
    }

    @Test
    void theSameZoneIsChargedOnlyOnceInATrip() {
        service.check(scooter, reading(30, 14, YARD_LAT, YARD_LON));
        service.check(scooter, reading(35, 19, YARD_LAT, YARD_LON));
        assertThat(trip.getSpeedingCharges()).hasSize(1);
        verify(trips, times(1)).save(trip);
    }

    @Test
    void aScooterNotInUseIsNotChecked() {
        service.check(new Scooter(7L, "Standard", 1L, ScooterStatus.AVAILABLE), reading(30, 20, YARD_LAT, YARD_LON));
        verifyNoInteractions(trips);
    }

    @Test
    void aStoppedScooterIsNotChecked() {
        service.check(scooter, reading(30, 0, YARD_LAT, YARD_LON));
        verifyNoInteractions(trips);
    }

    @Test
    void telemetryFromBeforeTheTripStartIsIgnored() {
        service.check(scooter, reading(-5, 20, YARD_LAT, YARD_LON));
        assertThat(trip.getSpeedingCharges()).isEmpty();
    }

    @Test
    void noActiveTripMeansNoCharge() {
        when(trips.findByScooterIdAndEndedAtIsNullAndCancelledAtIsNull(7L)).thenReturn(Optional.empty());
        service.check(scooter, reading(30, 20, YARD_LAT, YARD_LON));
        verify(trips, never()).save(any());
    }
}
