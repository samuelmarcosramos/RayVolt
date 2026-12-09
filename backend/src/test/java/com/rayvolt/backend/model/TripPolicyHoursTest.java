package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ForbiddenException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Set;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-50")
class TripPolicyHoursTest {
    private final TripPolicy policy = new TripPolicy(RiderCategory.WORKER, LocalTime.MIN, LocalTime.MIN,
            "Europe/Lisbon", 10, 30, new BigDecimal("0.50"), Set.of("Standard"));

    /** Europe/Lisbon is UTC in November. */
    private static Instant at(String time) {
        return Instant.parse("2026-11-25T" + time + "Z");
    }

    @Test
    void startAndEndHourAreRequired() {
        assertThatThrownBy(() -> policy.changeHours(null, LocalTime.of(18, 0)))
                .isInstanceOf(BadRequestException.class).hasMessage("Start and end hour are required");
        assertThatThrownBy(() -> policy.changeHours(LocalTime.of(8, 0), null))
                .isInstanceOf(BadRequestException.class).hasMessage("Start and end hour are required");
        assertThat(policy.getAllowedFrom()).as("Hours unchanged").isEqualTo(LocalTime.MIN);
    }

    @ParameterizedTest(name = "{0} is allowed: {1}")
    @CsvSource({"07:59:59,false", "08:00:00,true", "17:59:59,true", "18:00:00,false"})
    void newHoursDecideWhenUseIsAllowed(String time, boolean allowed) {
        policy.changeHours(LocalTime.of(8, 0), LocalTime.of(18, 0));
        if (allowed) {
            assertThatCode(() -> policy.requireAllowed(at(time), "Standard", 80)).doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> policy.requireAllowed(at(time), "Standard", 80))
                    .isInstanceOf(ForbiddenException.class)
                    .hasMessage("Scooter use is allowed from 08:00 until 18:00 (Europe/Lisbon)");
        }
    }

    @ParameterizedTest(name = "night shift at {0} is allowed: {1}")
    @CsvSource({"21:59:59,false", "22:00:00,true", "05:59:59,true", "06:00:00,false"})
    void anEndBeforeTheStartCrossesMidnight(String time, boolean allowed) {
        policy.changeHours(LocalTime.of(22, 0), LocalTime.of(6, 0));
        if (allowed) {
            assertThatCode(() -> policy.requireAllowed(at(time), "Standard", 80)).doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> policy.requireAllowed(at(time), "Standard", 80))
                    .isInstanceOf(ForbiddenException.class).hasMessageContaining("from 22:00 until 06:00");
        }
    }
}
