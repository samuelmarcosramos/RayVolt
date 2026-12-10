package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "One tech metric over the last 24 h against its SLO limit", example = """

        {"metric": "API_LATENCY", "limit": 0.5, "current": 0.12, "broken": false, "points": [{"time": "2026-12-10T09:55:00Z", "value": 0.14}, {"time": "2026-12-10T10:00:00Z", "value": 0.12}]}""")

public record TechMetricReport(TechMetric metric, double limit, Double current, boolean broken,
        List<MetricPoint> points) {
}
