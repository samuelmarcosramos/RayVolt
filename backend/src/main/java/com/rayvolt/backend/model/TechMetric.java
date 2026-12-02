package com.rayvolt.backend.model;

public enum TechMetric {
    API_LATENCY(0.5), ERROR_RATE(0.01), TELEMETRY_LAG(5);

    private final double limit;

    TechMetric(double limit) {
        this.limit = limit;
    }

    public double limit() {
        return limit;
    }

    public boolean isBrokenBy(double value) {
        return this == ERROR_RATE ? value >= limit : value > limit;
    }
}
