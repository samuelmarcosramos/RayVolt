package com.rayvolt.backend.prometheus;

import com.rayvolt.backend.errors.ServiceUnavailableException;
import com.rayvolt.backend.model.MetricPoint;
import com.rayvolt.backend.model.TechMetric;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("PT-54")
class PrometheusMetricsAdapterTest {
    private static final Instant TO = Instant.parse("2026-12-02T10:00:00Z");
    private static final Instant FROM = TO.minus(Duration.ofHours(24));
    private static final String EMPTY = """
            {"status":"success","data":{"resultType":"matrix","result":[]}}""";
    private HttpServer server;
    private PrometheusMetricsAdapter adapter;
    private volatile String receivedPath;
    private volatile String receivedQuery;
    private volatile int status = 200;
    private volatile String body = EMPTY;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            receivedPath = exchange.getRequestURI().getPath();
            receivedQuery = exchange.getRequestURI().getQuery();
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        adapter = new PrometheusMetricsAdapter("http://localhost:" + server.getAddress().getPort());
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @ParameterizedTest
    @CsvSource({
            "API_LATENCY, 'histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{'",
            "ERROR_RATE, 'status=~\"5..\"'",
            "TELEMETRY_LAG, 'rate(rayvolt_telemetry_lag_seconds_bucket[5m])'"
    })
    void eachMetricAsksPrometheusForItsOwnQueryOverThePeriod(TechMetric metric, String expected) {
        history(metric);

        assertThat(receivedPath).isEqualTo("/api/v1/query_range");
        assertThat(receivedQuery).contains(expected)
                .contains("&start=2026-12-01T10:00:00Z&end=2026-12-02T10:00:00Z&step=300");
    }

    @Test
    void samplesBecomePointsWithTimeAndValue() {
        body = matrix("[1796205600,\"0.017\"],[1796205900.5,\"0.25\"]");

        assertThat(history(TechMetric.API_LATENCY)).containsExactly(
                new MetricPoint(Instant.ofEpochSecond(1796205600), 0.017),
                new MetricPoint(Instant.ofEpochMilli(1796205900500L), 0.25));
    }

    @Test
    void periodsWithoutTrafficAreLeftOut() {
        body = matrix("[1796205600,\"NaN\"],[1796206200,\"0\"]");

        assertThat(history(TechMetric.ERROR_RATE)).as("No traffic is a gap, zero errors is a value")
                .containsExactly(new MetricPoint(Instant.ofEpochSecond(1796206200), 0));
    }

    @Test
    void noDataGivesNoPoints() {
        assertThat(history(TechMetric.TELEMETRY_LAG)).isEmpty();
    }

    @Test
    void prometheusErrorIsReportedAsUnavailable() {
        status = 500;

        assertThatThrownBy(() -> history(TechMetric.API_LATENCY)).isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void prometheusDownIsReportedAsUnavailable() {
        server.stop(0);

        assertThatThrownBy(() -> history(TechMetric.API_LATENCY)).isInstanceOf(ServiceUnavailableException.class);
    }

    private List<MetricPoint> history(TechMetric metric) {
        return adapter.history(metric, FROM, TO, Duration.ofMinutes(5));
    }

    private static String matrix(String samples) {
        return """
                {"status":"success","data":{"resultType":"matrix","result":[{"metric":{},"values":[%s]}]}}"""
                .formatted(samples);
    }
}
