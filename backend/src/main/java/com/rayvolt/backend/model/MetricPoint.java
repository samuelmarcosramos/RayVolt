package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "Value of a metric at one time", example = """

        {"time": "2026-12-10T10:00:00Z", "value": 0.12}""")

public record MetricPoint(Instant time, double value) {
}
