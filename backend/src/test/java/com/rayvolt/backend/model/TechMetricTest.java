package com.rayvolt.backend.model;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("PT-54")
class TechMetricTest {
    @ParameterizedTest
    @CsvSource({
            "API_LATENCY, 0.499, false", "API_LATENCY, 0.5, false", "API_LATENCY, 0.501, true",
            "ERROR_RATE, 0.0099, false", "ERROR_RATE, 0.01, true", "ERROR_RATE, 0.0101, true",
            "TELEMETRY_LAG, 4.99, false", "TELEMETRY_LAG, 5, false", "TELEMETRY_LAG, 5.01, true"
    })
    void sloIsBrokenOnlyPastItsLimit(TechMetric metric, double value, boolean broken) {
        assertThat(metric.isBrokenBy(value)).as("%s at %s breaks its SLO", metric, value).isEqualTo(broken);
    }
}
