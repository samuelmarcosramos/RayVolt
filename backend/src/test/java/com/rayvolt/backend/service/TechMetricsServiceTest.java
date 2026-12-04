package com.rayvolt.backend.service;

import com.rayvolt.backend.model.MetricPoint;
import com.rayvolt.backend.model.TechMetric;
import com.rayvolt.backend.model.TechMetricReport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("PT-54")
class TechMetricsServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
    private static final Duration STEP = Duration.ofMinutes(5);
    private final MetricsGateway metrics = mock(MetricsGateway.class);
    private final TechMetricsService service = new TechMetricsService(metrics, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void reportsEveryMetricWithItsLimitAndTheLast24Hours() {
        List<MetricPoint> latency = List.of(new MetricPoint(NOW.minus(STEP), 0.2), new MetricPoint(NOW, 0.1));
        List<MetricPoint> errors = List.of(new MetricPoint(NOW, 0));
        List<MetricPoint> lag = List.of(new MetricPoint(NOW, 1.5));
        history(TechMetric.API_LATENCY, latency);
        history(TechMetric.ERROR_RATE, errors);
        history(TechMetric.TELEMETRY_LAG, lag);

        assertThat(service.last24Hours()).containsExactly(
                new TechMetricReport(TechMetric.API_LATENCY, 0.5, 0.1, false, latency),
                new TechMetricReport(TechMetric.ERROR_RATE, 0.01, 0.0, false, errors),
                new TechMetricReport(TechMetric.TELEMETRY_LAG, 5, 1.5, false, lag));
    }

    @Test
    void sloIsBrokenWhenTheLatestValueIsPastTheLimit() {
        history(TechMetric.API_LATENCY, List.of(new MetricPoint(NOW.minus(STEP), 0.1), new MetricPoint(NOW, 0.8)));

        assertThat(latency().current()).isEqualTo(0.8);
        assertThat(latency().broken()).as("SLO broken by the latest value").isTrue();
    }

    @Test
    void sloIsMetAgainWhenOnlyAnOlderValueWasPastTheLimit() {
        history(TechMetric.API_LATENCY, List.of(new MetricPoint(NOW.minus(STEP), 0.8), new MetricPoint(NOW, 0.1)));

        assertThat(latency().broken()).as("SLO broken by an older value").isFalse();
    }

    @Test
    void valueFromFiveMinutesAgoIsNotTheCurrentOne() {
        history(TechMetric.API_LATENCY, List.of(new MetricPoint(NOW.minus(STEP), 0.8)));

        assertThat(latency().current()).isNull();
        assertThat(latency().broken()).as("SLO broken without recent data").isFalse();
        assertThat(latency().points()).hasSize(1);
    }

    @Test
    void noDataHasNoCurrentValue() {
        assertThat(latency()).isEqualTo(new TechMetricReport(TechMetric.API_LATENCY, 0.5, null, false, List.of()));
    }

    private TechMetricReport latency() {
        return service.last24Hours().getFirst();
    }

    private void history(TechMetric metric, List<MetricPoint> points) {
        when(metrics.history(metric, NOW.minus(Duration.ofHours(24)), NOW, STEP)).thenReturn(points);
    }
}
