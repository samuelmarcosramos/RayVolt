package com.rayvolt.backend.model;

import java.util.List;

public record TechMetricReport(TechMetric metric, double limit, Double current, boolean broken,
        List<MetricPoint> points) {
}
