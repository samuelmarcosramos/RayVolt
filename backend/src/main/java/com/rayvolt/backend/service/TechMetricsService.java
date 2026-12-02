package com.rayvolt.backend.service;

import com.rayvolt.backend.model.MetricPoint;
import com.rayvolt.backend.model.TechMetric;
import com.rayvolt.backend.model.TechMetricReport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

@Service
public class TechMetricsService {
    private static final Duration PERIOD = Duration.ofHours(24);
    private static final Duration STEP = Duration.ofMinutes(5);
    private final MetricsGateway metrics;
    private final Clock clock;

    public TechMetricsService(MetricsGateway metrics, Clock clock) {
        this.metrics = metrics;
        this.clock = clock;
    }

    public List<TechMetricReport> last24Hours() {
        Instant now = clock.instant();
        return Stream.of(TechMetric.values()).map(metric -> report(metric, now)).toList();
    }

    private TechMetricReport report(TechMetric metric, Instant now) {
        List<MetricPoint> points = metrics.history(metric, now.minus(PERIOD), now, STEP);
        Double current = latest(points, now);
        boolean broken = current != null && metric.isBrokenBy(current);
        return new TechMetricReport(metric, metric.limit(), current, broken, points);
    }

    private static Double latest(List<MetricPoint> points, Instant now) {
        if (points.isEmpty() || !points.getLast().time().isAfter(now.minus(STEP))) {
            return null;
        }
        return points.getLast().value();
    }
}
