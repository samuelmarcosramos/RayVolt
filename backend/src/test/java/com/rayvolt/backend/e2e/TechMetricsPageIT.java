package com.rayvolt.backend.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.Options;
import com.microsoft.playwright.junit.OptionsFactory;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ReducedMotion;
import com.rayvolt.backend.errors.ServiceUnavailableException;
import com.rayvolt.backend.model.MetricPoint;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import com.rayvolt.backend.model.TechMetric;
import com.rayvolt.backend.service.MetricsGateway;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(TechMetricsPageIT.NoAnimations.class)
@Tag("PT-54")
class TechMetricsPageIT {

    private static final Path FRONTEND_BUILD = Path.of("../frontend/dist/index.html");
    private static final String RED = "rgb(255, 107, 107)";

    @LocalServerPort private int port;
    @MockitoBean private MetricsGateway metrics;
    @Autowired private UserAccountRepository users;
    @Autowired private PasswordEncoder passwords;
    private final Instant now = Instant.now();

    public static class NoAnimations implements OptionsFactory {
        @Override
        public Options getOptions() {
            return new Options().setContextOptions(new Browser.NewContextOptions()
                    .setReducedMotion(ReducedMotion.REDUCE));
        }
    }

    @BeforeAll
    static void frontendIsBuilt() {
        Assertions.assertThat(FRONTEND_BUILD)
                .as("Build the frontend first: cd frontend && npm ci && npm run build")
                .exists();
    }

    @BeforeEach
    void everySloIsMet() {
        history(TechMetric.API_LATENCY, new MetricPoint(now, 0.12));
        history(TechMetric.ERROR_RATE, new MetricPoint(now, 0.002));
        history(TechMetric.TELEMETRY_LAG, new MetricPoint(now, 1.5));
    }

    @Test
    void everyMetricIsShownNextToItsSlo(Page page) {
        openMetrics(page);

        assertThat(metric(page, "API latency")).containsText("120 ms");
        assertThat(metric(page, "API latency")).containsText("SLO ≤ 500 ms");
        assertThat(metric(page, "Error rate")).containsText("0.2%");
        assertThat(metric(page, "Error rate")).containsText("SLO < 1%");
        assertThat(metric(page, "Telemetry lag")).containsText("1.5 s");
        assertThat(metric(page, "Telemetry lag")).containsText("SLO ≤ 5 s");
    }

    @Test
    void onlyTheMetricThatBreaksItsSloIsRed(Page page) {
        history(TechMetric.API_LATENCY, new MetricPoint(now, 0.8));
        openMetrics(page);

        assertThat(metric(page, "API latency")).containsText("SLO broken");
        assertThat(value(page, "API latency", "800 ms")).hasCSS("color", RED);
        assertThat(metric(page, "Error rate")).containsText("SLO met");
        assertThat(value(page, "Error rate", "0.2%")).not().hasCSS("color", RED);
        assertThat(metric(page, "Telemetry lag")).containsText("SLO met");
        assertThat(value(page, "Telemetry lag", "1.5 s")).not().hasCSS("color", RED);
    }

    @Test
    void chartOfThePickedMetricGoesBack24Hours(Page page) {
        history(TechMetric.TELEMETRY_LAG, dayWithFirstTwoHoursAt(3.2, 1.5));
        openMetrics(page);
        assertThat(chart(page, "API latency")).isVisible();

        metric(page, "Telemetry lag").click();

        assertThat(chart(page, "API latency")).not().isVisible();
        assertThat(chart(page, "Telemetry lag")).containsText("SLO ≤ 5 s");
        chart(page, "Telemetry lag").hover(new Locator.HoverOptions().setPosition(100, 200));
        assertThat(chart(page, "Telemetry lag").getByText("3.2 s · ")).isVisible();
    }

    @Test
    void unavailableMetricsShowAMessage(Page page) {
        when(metrics.history(any(), any(), any(), any())).thenThrow(new ServiceUnavailableException(
                "Metrics are not available right now", new IOException("Synthetic connection refused")));
        openMetrics(page);

        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Metrics are not available right now. Try again later.");
    }

    private void history(TechMetric metric, MetricPoint... points) {
        when(metrics.history(eq(metric), any(), any(), any())).thenReturn(List.of(points));
    }

    private MetricPoint[] dayWithFirstTwoHoursAt(double firstValue, double value) {
        Instant twoHoursIn = now.minus(Duration.ofHours(22));
        return Stream.iterate(now.minus(Duration.ofHours(24)), time -> !time.isAfter(now),
                        time -> time.plus(Duration.ofMinutes(5)))
                .map(time -> new MetricPoint(time, time.isBefore(twoHoursIn) ? firstValue : value))
                .toArray(MetricPoint[]::new);
    }

    private void openMetrics(Page page) {
        E2eLogin.as(page, port, Role.CLIENT_MANAGER, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Metrics").setExact(true)).click();
    }

    private Locator metric(Page page, String name) {
        return page.getByRole(AriaRole.LIST, new Page.GetByRoleOptions().setName("Tech metrics"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name));
    }

    private Locator value(Page page, String name, String value) {
        return metric(page, name).getByText(value, new Locator.GetByTextOptions().setExact(true));
    }

    private Locator chart(Page page, String name) {
        return page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName(name + " over the last 24 hours"));
    }
}
