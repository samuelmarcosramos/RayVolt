package com.rayvolt.backend.config;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("PT-1647")
class TracingConfigTest {
    private final ObservationRegistry registry = ObservationRegistry.create();

    @BeforeEach
    void setUp() {
        registry.observationConfig().observationHandler(context -> true);
        registry.observationConfig().observationPredicate(new TracingConfig().databaseCallsOnlyInsideRequests());
    }

    @Test
    void aDatabaseCallInsideARequestIsKept() {
        boolean[] noop = new boolean[1];

        Observation.createNotStarted("http.server.requests", registry)
                .observe(() -> noop[0] = Observation.createNotStarted("jdbc.query", registry).isNoop());

        assertThat(noop[0]).isFalse();
    }

    @Test
    void aDatabaseCallOutsideARequestIsDropped() {
        assertThat(Observation.createNotStarted("jdbc.connection", registry).isNoop()).isTrue();
    }

    @Test
    void aDatabaseCallUnderADroppedOneIsDropped() {
        boolean[] noop = new boolean[1];

        Observation.createNotStarted("jdbc.connection", registry)
                .observe(() -> noop[0] = Observation.createNotStarted("jdbc.query", registry).isNoop());

        assertThat(noop[0]).isTrue();
    }

    @Test
    void otherObservationsAreKeptWithoutAParent() {
        assertThat(Observation.createNotStarted("http.server.requests", registry).isNoop()).isFalse();
    }
}
