package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Set;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-49")
class TripPolicyMaxMinutesTest {
    private final TripPolicy policy = new TripPolicy(RiderCategory.VISITOR, LocalTime.MIN, LocalTime.MIN,
            "Europe/Lisbon", 10, 30, new BigDecimal("0.50"), Set.of("Standard"));

    @ParameterizedTest(name = "{0} minutes is rejected")
    @ValueSource(ints = {-1, 0})
    void maxTripTimeMustBeGreaterThanZero(int minutes) {
        assertThatThrownBy(() -> policy.changeMaxMinutes(minutes))
                .isInstanceOf(BadRequestException.class).hasMessage("Max trip time must be greater than 0 minutes");
        assertThat(policy.getMaxMinutes()).as("Max time unchanged").isEqualTo(30);
    }

    @Test
    void aMissingMaxTripTimeIsRejected() {
        assertThatThrownBy(() -> policy.changeMaxMinutes(null))
                .isInstanceOf(BadRequestException.class).hasMessage("Max trip time must be greater than 0 minutes");
    }

    @ParameterizedTest(name = "{0} minutes is accepted")
    @ValueSource(ints = {1, 2, 45})
    void anyMaxTripTimeFromOneMinuteIsAccepted(int minutes) {
        policy.changeMaxMinutes(minutes);
        assertThat(policy.getMaxMinutes()).isEqualTo(minutes);
    }
}
