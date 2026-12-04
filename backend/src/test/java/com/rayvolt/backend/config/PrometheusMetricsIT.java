package com.rayvolt.backend.config;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.service.TokenService;
import com.rayvolt.backend.support.TestTokens;
import org.springframework.beans.factory.annotation.Autowired;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Tag("PT-563")
class PrometheusMetricsIT {
    @LocalServerPort private int port;
    @LocalManagementPort private int managementPort;
    @Autowired private TokenService tokens;
    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void requestLatencyIsExportedWithTheSloBuckets() throws Exception {
        get(port, "/api/hubs");

        HttpResponse<String> metrics = get(managementPort, "/actuator/prometheus");

        assertThat(metrics.statusCode()).isEqualTo(200);
        assertThat(metrics.body())
                .contains("http_server_requests_seconds_bucket{")
                .contains("uri=\"/api/hubs\"")
                .contains("le=\"0.005\"", "le=\"0.01\"", "le=\"0.025\"", "le=\"0.05\"")
                .contains("le=\"0.1\"", "le=\"0.25\"", "le=\"0.5\"", "le=\"1.0\"", "le=\"2.0\"", "le=\"5.0\"");
    }

    @Test
    void telemetryLagIsExportedWithTheSloBuckets() throws Exception {
        HttpResponse<String> metrics = get(managementPort, "/actuator/prometheus");

        assertThat(metrics.body())
                .contains("rayvolt_telemetry_lag_seconds_bucket{le=\"0.1\"}")
                .contains("rayvolt_telemetry_lag_seconds_bucket{le=\"0.25\"}")
                .contains("rayvolt_telemetry_lag_seconds_bucket{le=\"0.5\"}")
                .contains("rayvolt_telemetry_lag_seconds_bucket{le=\"1.0\"}")
                .contains("rayvolt_telemetry_lag_seconds_bucket{le=\"2.0\"}")
                .contains("rayvolt_telemetry_lag_seconds_bucket{le=\"5.0\"}")
                .contains("rayvolt_telemetry_lag_seconds_bucket{le=\"10.0\"}");
    }

    @Test
    void metricsAreNotServedOnTheApiPort() throws Exception {
        HttpResponse<String> metrics = get(port, "/actuator/prometheus");

        assertThat(metrics.statusCode()).isEqualTo(404);
        assertThat(metrics.body()).doesNotContain("http_server_requests");
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", TestTokens.bearer(tokens, Role.OPERATOR)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
