package com.rayvolt.backend.config;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationPredicate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TracingConfig {

    @Bean
    ObservationPredicate databaseCallsOnlyInsideRequests() {
        return (name, context) -> !name.startsWith("jdbc.")
                || (context.getParentObservation() instanceof Observation parent && !parent.isNoop());
    }
}
