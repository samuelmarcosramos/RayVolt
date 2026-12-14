package com.rayvolt.backend.mqtt;

import com.rayvolt.backend.model.CommandReply;
import com.rayvolt.backend.model.ScooterCommand;
import com.rayvolt.backend.service.CommandService;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {"rayvolt.mqtt.enabled=true", "management.tracing.export.otlp.enabled=false"})
@AutoConfigureTracing
@Tag("PT-1647")
class MqttTracingIT {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final GenericContainer<?> BROKER = startBroker();

    @Autowired private CommandService commands;
    @Autowired private ObservationRegistry observations;
    @Autowired private InMemorySpanExporter exporter;
    @Autowired private SdkTracerProvider tracerProvider;

    @TestConfiguration
    static class Exporter {
        @Bean
        InMemorySpanExporter inMemorySpanExporter() {
            return InMemorySpanExporter.create();
        }
    }

    @DynamicPropertySource
    static void brokerUrl(DynamicPropertyRegistry registry) {
        registry.add("rayvolt.mqtt.url", MqttTracingIT::brokerUrl);
    }

    private static GenericContainer<?> startBroker() {
        GenericContainer<?> container = new GenericContainer<>("eclipse-mosquitto:2")
                .withCommand("mosquitto", "-c", "/mosquitto-no-auth.conf")
                .withExposedPorts(1883);
        container.start();
        return container;
    }

    private static String brokerUrl() {
        return "tcp://" + BROKER.getHost() + ":" + BROKER.getMappedPort(1883);
    }

    @AfterAll
    static void stopBroker() {
        BROKER.stop();
    }

    @BeforeEach
    void setUp() {
        flush();
        exporter.reset();
    }

    @Test
    void aCommandCarriesTheTraceAndTheScootersReplyJoinsIt() throws Exception {
        String scooterSpan = "00f067aa0ba902b7";
        Map<String, JsonNode> received = new ConcurrentHashMap<>();
        MqttClient scooter = fakeScooter(received, command -> command.get("traceparent").asString()
                .replaceAll("-[0-9a-f]{16}-", "-" + scooterSpan + "-"));
        try {
            CompletableFuture<CommandReply> future = Observation.createNotStarted("test.request", observations)
                    .observe(() -> commands.send(7L, ScooterCommand.UNLOCK));
            future.get(5, TimeUnit.SECONDS);
        } finally {
            close(scooter);
        }

        SpanData publish = span("mqtt publish UNLOCK");
        SpanData reply = span("mqtt reply UNLOCK");
        assertThat(received.get("command").get("traceparent").asString())
                .startsWith("00-" + publish.getTraceId() + "-" + publish.getSpanId() + "-");
        assertThat(reply.getTraceId()).isEqualTo(publish.getTraceId());
        assertThat(reply.getParentSpanId()).isEqualTo(scooterSpan);
    }

    @Test
    void aReplyWithoutATraceStillReachesTheCallerWithoutAReplySpan() throws Exception {
        MqttClient scooter = fakeScooter(new ConcurrentHashMap<>(), command -> null);
        CommandReply reply;
        try {
            reply = commands.send(7L, ScooterCommand.UNLOCK).get(5, TimeUnit.SECONDS);
        } finally {
            close(scooter);
        }

        assertThat(reply.rejected()).isTrue();
        flush();
        assertThat(exporter.getFinishedSpanItems()).extracting(SpanData::getName)
                .contains("mqtt publish UNLOCK").doesNotContain("mqtt reply UNLOCK");
    }

    private MqttClient fakeScooter(Map<String, JsonNode> received,
            Function<JsonNode, String> replyTraceparent) throws Exception {
        MqttClient scooter = new MqttClient(brokerUrl(), MqttClient.generateClientId(), new MemoryPersistence());
        scooter.connect();
        scooter.subscribe("rayvolt/scooters/7/commands", 1, (topic, message) -> {
            JsonNode command = JSON.readTree(new String(message.getPayload(), StandardCharsets.UTF_8));
            received.put("command", command);
            String traceparent = replyTraceparent.apply(command);
            String trace = traceparent == null ? "" : ", \"traceparent\": \"" + traceparent + "\"";
            MqttMessage reply = new MqttMessage("""
                    {"scooterId": 7, "timestamp": "2026-12-12T10:00:00Z", "commandId": "%s",
                     "command": "UNLOCK", "status": "REJECTED", "reason": "SCOOTER_FAULT"%s}"""
                    .formatted(command.get("commandId").asString(), trace).getBytes(StandardCharsets.UTF_8));
            reply.setQos(1);
            new Thread(() -> {
                try {
                    scooter.publish("rayvolt/scooters/7/responses", reply);
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            }).start();
        });
        return scooter;
    }

    private void close(MqttClient scooter) throws Exception {
        scooter.disconnect();
        scooter.close();
    }

    private SpanData span(String name) {
        flush();
        return exporter.getFinishedSpanItems().stream().filter(span -> span.getName().equals(name))
                .findFirst().orElseThrow(() -> new AssertionError("No span named " + name));
    }

    private void flush() {
        tracerProvider.forceFlush().join(5, TimeUnit.SECONDS);
    }
}
