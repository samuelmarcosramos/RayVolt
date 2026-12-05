package com.rayvolt.backend.prometheus;

import com.rayvolt.backend.model.MetricPoint;
import com.rayvolt.backend.model.PositionStatus;
import com.rayvolt.backend.model.TechMetric;
import com.rayvolt.backend.model.TelemetryReading;
import com.rayvolt.backend.service.FleetService;
import com.rayvolt.backend.service.TelemetryService;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.service.TokenService;
import com.rayvolt.backend.support.TestTokens;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Tag("PT-54")
class PrometheusMetricsAdapterIT {
    @LocalServerPort private int port;
    @LocalManagementPort private int managementPort;
    @Autowired private FleetService fleet;
    @Autowired private TelemetryService telemetry;
    @Autowired private JdbcClient jdbc;
    @Autowired private TokenService tokens;
    private final HttpClient client = HttpClient.newHttpClient();
    private GenericContainer<?> prometheus;
    private PrometheusMetricsAdapter adapter;

    @BeforeEach
    void startPrometheusScrapingThisBackend() {
        Testcontainers.exposeHostPorts(managementPort);
        prometheus = new GenericContainer<>("prom/prometheus:v3.16.0")
                .withCopyToContainer(Transferable.of("""
                        global:
                          scrape_interval: 1s
                        scrape_configs:
                          - job_name: backend
                            metrics_path: /actuator/prometheus
                            static_configs:
                              - targets: ["host.testcontainers.internal:%d"]
                        """.formatted(managementPort)), "/etc/prometheus/prometheus.yml")
                .withExposedPorts(9090)
                .waitingFor(Wait.forHttp("/-/ready").forPort(9090));
        prometheus.start();
        adapter = new PrometheusMetricsAdapter(
                "http://" + prometheus.getHost() + ":" + prometheus.getMappedPort(9090));
    }

    @AfterEach
    void cleanUp() {
        prometheus.stop();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooter_state").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Test
    void realTrafficComesBackAsLatencyErrorRateAndTelemetryLag() {
        Long scooter = fleet.add("Standard", 1L).getId();

        await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(500)).untilAsserted(() -> {
            requestHubs();
            telemetry.record(reading(scooter));
            assertThat(history(TechMetric.API_LATENCY)).as("API latency p95 in seconds").isNotEmpty()
                    .allSatisfy(point -> assertThat(point.value()).isBetween(0.0, 5.0));
            assertThat(history(TechMetric.ERROR_RATE)).as("No 5xx responses").isNotEmpty()
                    .allSatisfy(point -> assertThat(point.value()).isZero());
            assertThat(history(TechMetric.TELEMETRY_LAG)).as("Telemetry lag p95 in seconds").isNotEmpty()
                    .allSatisfy(point -> assertThat(point.value()).isBetween(0.0, 10.0));
        });
    }

    private List<MetricPoint> history(TechMetric metric) {
        Instant now = Instant.now();
        return adapter.history(metric, now.minusSeconds(60), now, Duration.ofSeconds(1));
    }

    private void requestHubs() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/hubs"))
                .header("Authorization", TestTokens.bearer(tokens, Role.OPERATOR)).build();
        assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);
    }

    private static TelemetryReading reading(Long scooterId) {
        return new TelemetryReading(scooterId, Instant.now(), 90, true, 0, 1L, 40.6108, -8.7175,
                PositionStatus.AT_HUB, false);
    }
}
