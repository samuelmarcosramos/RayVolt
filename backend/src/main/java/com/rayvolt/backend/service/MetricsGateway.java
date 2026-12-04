package com.rayvolt.backend.service;

import com.rayvolt.backend.model.MetricPoint;
import com.rayvolt.backend.model.TechMetric;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

public interface MetricsGateway {
    List<MetricPoint> history(TechMetric metric, Instant from, Instant to, Duration step);
}
