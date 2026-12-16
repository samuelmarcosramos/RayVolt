package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("PT-68")
class SpeedZoneTest {
    /** Metres per degree of latitude with the Earth radius used for odometer distances. */
    private static final double METRES_PER_DEGREE = Math.toRadians(1) * 6371008.8;

    private static SpeedZone zone(int limit) {
        return new SpeedZone(2L, "Production yard", 40.6043, -8.7202, 100, limit);
    }

    @ParameterizedTest
    @ValueSource(ints = {5, 6, 24, 25})
    void aLimitFrom5To25KmhIsSaved(int limit) {
        SpeedZone zone = zone(10);
        zone.changeSpeedLimit(limit);
        assertThat(zone.getSpeedLimitKmh()).as("Speed limit in km/h").isEqualTo(limit);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 4, 26, 100})
    void aLimitOutside5To25KmhIsRejectedAndTheOldOneKept(int limit) {
        SpeedZone zone = zone(10);
        assertThatThrownBy(() -> zone.changeSpeedLimit(limit)).isInstanceOf(BadRequestException.class)
                .hasMessage("Speed limit must be between 5 and 25 km/h");
        assertThat(zone.getSpeedLimitKmh()).as("Limit kept after a rejected change").isEqualTo(10);
    }

    @Test
    void aMissingLimitIsRejected() {
        SpeedZone zone = zone(10);
        assertThatThrownBy(() -> zone.changeSpeedLimit(null)).isInstanceOf(BadRequestException.class)
                .hasMessage("Speed limit must be between 5 and 25 km/h");
    }

    @Test
    void aZoneCannotBeCreatedWithALimitOutsideTheRange() {
        assertThatThrownBy(() -> zone(26)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void onlyASpeedAboveTheLimitIsSpeeding() {
        SpeedZone zone = zone(10);
        assertThat(zone.isSpeeding(9.9)).as("Under the limit").isFalse();
        assertThat(zone.isSpeeding(10)).as("Exactly at the limit").isFalse();
        assertThat(zone.isSpeeding(10.1)).as("Just above the limit").isTrue();
    }

    @Test
    void pointsUpToTheRadiusAreInsideTheZone() {
        SpeedZone zone = zone(10);
        assertThat(zone.contains(40.6043, -8.7202)).as("Centre").isTrue();
        assertThat(zone.contains(40.6043 + 99 / METRES_PER_DEGREE, -8.7202)).as("99 m from the centre").isTrue();
        assertThat(zone.contains(40.6043 + 101 / METRES_PER_DEGREE, -8.7202)).as("101 m from the centre").isFalse();
    }
}
