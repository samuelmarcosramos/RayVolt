package com.rayvolt.backend.model;

import java.time.Instant;

public record MetricPoint(Instant time, double value) {
}
