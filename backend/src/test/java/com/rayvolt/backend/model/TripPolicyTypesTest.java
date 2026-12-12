package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ForbiddenException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Set;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("PT-51")
class TripPolicyTypesTest {
    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

    private static TripPolicy allTypes() {
        return new TripPolicy(RiderCategory.SECURITY_GUARD, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon", 30,
                Set.of("standard", "cargo", "patrol"));
    }

    @Test
    void typesAreSavedInLowerCaseAndListedInTheFixedOrder() {
        TripPolicy policy = allTypes();

        policy.changeTypes(Set.of(" Patrol ", "STANDARD"));

        assertThat(policy.getAllowedTypes()).containsExactly("standard", "patrol");
    }

    @Test
    void aRemovedTypeCanNoLongerBeBookedOrStarted() {
        TripPolicy policy = allTypes();

        policy.changeTypes(Set.of("patrol"));

        assertThatThrownBy(() -> policy.requireAllowed(NOW, "Cargo", 80, 10))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("This rider category cannot use scooter type Cargo");
        policy.requireAllowed(NOW, "Patrol", 80, 10);
    }

    @Test
    void anEmptyListIsRejectedAndTheTypesStayTheSame() {
        TripPolicy policy = allTypes();

        assertThatThrownBy(() -> policy.changeTypes(Set.of()))
                .isInstanceOf(BadRequestException.class).hasMessage(TripPolicy.TYPES_REQUIRED);
        assertThat(policy.getAllowedTypes()).containsExactly("standard", "cargo", "patrol");
    }

    @Test
    void aMissingListIsRejected() {
        TripPolicy policy = allTypes();

        assertThatThrownBy(() -> policy.changeTypes(null))
                .isInstanceOf(BadRequestException.class).hasMessage(TripPolicy.TYPES_REQUIRED);
    }

    @Test
    void anUnknownTypeIsRejectedAndTheTypesStayTheSame() {
        TripPolicy policy = allTypes();

        assertThatThrownBy(() -> policy.changeTypes(Set.of("standard", "bus")))
                .isInstanceOf(BadRequestException.class).hasMessage(TripPolicy.UNKNOWN_TYPE);
        assertThat(policy.getAllowedTypes()).containsExactly("standard", "cargo", "patrol");
    }

    @Test
    void aNullEntryIsRejectedAsUnknown() {
        TripPolicy policy = allTypes();
        Set<String> types = new HashSet<>();
        types.add(null);

        assertThatThrownBy(() -> policy.changeTypes(types))
                .isInstanceOf(BadRequestException.class).hasMessage(TripPolicy.UNKNOWN_TYPE);
    }
}
