package com.rayvolt.backend.config;

import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.HubRepository;
import com.rayvolt.backend.service.TokenService;
import com.rayvolt.backend.support.TestTokens;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "management.tracing.export.otlp.enabled=false",
        "rayvolt.prometheus.url=http://localhost:1"})
@AutoConfigureTracing
@ExtendWith(OutputCaptureExtension.class)
@Tag("PT-1647")
class TracingIT {
    @LocalServerPort private int port;
    @Autowired private TokenService tokens;
    @Autowired private InMemorySpanExporter exporter;
    @Autowired private SdkTracerProvider tracerProvider;
    @Autowired private HubRepository hubs;
    private final HttpClient client = HttpClient.newHttpClient();

    @TestConfiguration
    static class Exporter {
        @Bean
        InMemorySpanExporter inMemorySpanExporter() {
            return InMemorySpanExporter.create();
        }
    }

    @BeforeEach
    void setUp() {
        flush();
        exporter.reset();
    }

    @Test
    void anApiRequestIsExportedWithItsDatabaseQueries() throws Exception {
        get("/api/hubs", Role.OPERATOR);

        SpanData request = requestSpan("http get /api/hubs");
        assertThat(spansOf(request.getTraceId())).extracting(SpanData::getName).contains("connection", "query")
                .doesNotContain("result-set", "generated-keys");
    }

    @Test
    void databaseCallsOutsideARequestAreNotExported() {
        hubs.count();

        flush();
        assertThat(exporter.getFinishedSpanItems()).extracting(SpanData::getName)
                .doesNotContain("connection", "query", "result-set");
    }

    @Test
    void theTraceIdIsInTheLogLinesOfThatRequest(CapturedOutput output) throws Exception {
        HttpResponse<String> response = get("/api/metrics/tech", Role.ADMIN);

        assertThat(response.statusCode()).isEqualTo(503);
        String traceId = requestSpan("http get /api/metrics/tech").getTraceId();
        assertThat(output.getOut().lines().filter(line -> line.contains("Metrics are not available right now")))
                .singleElement().asString().contains(traceId);
    }

    private SpanData requestSpan(String name) {
        flush();
        return exporter.getFinishedSpanItems().stream().filter(span -> span.getName().equals(name))
                .findFirst().orElseThrow(() -> new AssertionError("No span named " + name));
    }

    private List<SpanData> spansOf(String traceId) {
        return exporter.getFinishedSpanItems().stream().filter(span -> span.getTraceId().equals(traceId)).toList();
    }

    private void flush() {
        tracerProvider.forceFlush().join(5, TimeUnit.SECONDS);
    }

    private HttpResponse<String> get(String path, Role role) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", TestTokens.bearer(tokens, role)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
