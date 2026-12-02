package com.rayvolt.backend.prometheus;

import com.rayvolt.backend.errors.ServiceUnavailableException;
import com.rayvolt.backend.model.MetricPoint;
import com.rayvolt.backend.model.TechMetric;
import com.rayvolt.backend.service.MetricsGateway;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class PrometheusMetricsAdapter implements MetricsGateway {
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final String API_REQUESTS = "uri!~\"/actuator.*|/api/scooters/stream\"";
    private static final String LATENCY_P95 =
            "histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{" + API_REQUESTS + "}[5m])))";
    private static final String ERROR_RATE =
            "(sum(rate(http_server_requests_seconds_count{" + API_REQUESTS + ",status=~\"5..\"}[5m])) or vector(0))"
            + " / sum(rate(http_server_requests_seconds_count{" + API_REQUESTS + "}[5m]))";
    private static final String TELEMETRY_LAG_P95 =
            "histogram_quantile(0.95, sum by (le) (rate(rayvolt_telemetry_lag_seconds_bucket[5m])))";
    private final RestClient client;

    public PrometheusMetricsAdapter(@Value("${rayvolt.prometheus.url}") String url) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        requests.setReadTimeout(TIMEOUT);
        client = RestClient.builder().baseUrl(url).requestFactory(requests).build();
    }

    @Override
    public List<MetricPoint> history(TechMetric metric, Instant from, Instant to, Duration step) {
        try {
            QueryResponse response = client.get()
                    .uri("/api/v1/query_range?query={query}&start={start}&end={end}&step={step}",
                            query(metric), from, to, step.toSeconds())
                    .retrieve()
                    .body(QueryResponse.class);
            return points(response);
        } catch (RestClientException exception) {
            throw new ServiceUnavailableException("Metrics are not available right now", exception);
        }
    }

    private static String query(TechMetric metric) {
        return switch (metric) {
            case API_LATENCY -> LATENCY_P95;
            case ERROR_RATE -> ERROR_RATE;
            case TELEMETRY_LAG -> TELEMETRY_LAG_P95;
        };
    }

    private static List<MetricPoint> points(QueryResponse response) {
        return response.data().result().stream()
                .flatMap(series -> series.values().stream())
                .map(PrometheusMetricsAdapter::point)
                .filter(point -> !Double.isNaN(point.value()))
                .toList();
    }

    private static MetricPoint point(List<String> sample) {
        long millis = Math.round(Double.parseDouble(sample.get(0)) * 1000);
        return new MetricPoint(Instant.ofEpochMilli(millis), Double.parseDouble(sample.get(1)));
    }

    record QueryResponse(Data data) {
    }

    record Data(List<Series> result) {
    }

    record Series(List<List<String>> values) {
    }
}
