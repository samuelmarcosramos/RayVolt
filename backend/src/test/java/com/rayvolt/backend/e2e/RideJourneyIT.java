package com.rayvolt.backend.e2e;

import com.microsoft.playwright.*;
import com.microsoft.playwright.junit.*;
import com.microsoft.playwright.options.*;
import com.rayvolt.backend.config.DevRideData;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.StubScooterGateway;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.nio.file.Path;
import java.security.Principal;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/",
        "spring.datasource.url=jdbc:h2:mem:ride-journey", "rayvolt.bookings.expiry-enabled=false"})
@ActiveProfiles("dev")
@Import(RideJourneyIT.TestIdentity.class)
@UsePlaywright(RideJourneyIT.NoAnimations.class)
@Tag("PT-15") @Tag("PT-16") @Tag("PT-17")
class RideJourneyIT {
    static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired DevRideData seed;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired StubScooterGateway gateway;
    @TestBean java.time.Clock clock;
    private Long scooterId;
    private Long hubId;

    static java.time.Clock clock() { return new RideClock(); }

    static class RideClock extends java.time.Clock {
        final AtomicReference<Instant> now = new AtomicReference<>(NOW);
        @Override public Instant instant() { return now.get(); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public java.time.Clock withZone(ZoneId zone) { return java.time.Clock.fixed(instant(), zone); }
    }

    public static class NoAnimations implements OptionsFactory {
        @Override public Options getOptions() {
            return new Options().setContextOptions(new Browser.NewContextOptions().setReducedMotion(ReducedMotion.REDUCE));
        }
    }

    // This fixture supplies the PT-9 principal contract only in this test context.
    @TestConfiguration
    static class TestIdentity {
        @Bean FilterRegistrationBean<OncePerRequestFilter> syntheticPrincipal() {
            return new FilterRegistrationBean<>(new OncePerRequestFilter() {
                @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                        FilterChain chain) throws ServletException, IOException {
                    if ("true".equals(request.getHeader("X-Test-Anonymous"))) {
                        chain.doFilter(request, response);
                    } else {
                        chain.doFilter(new HttpServletRequestWrapper(request) {
                            @Override public Principal getUserPrincipal() { return () -> "8103"; }
                            @Override public String getRemoteUser() { return "8103"; }
                        }, response);
                    }
                }
            });
        }
    }

    @BeforeAll static void frontendBuilt() {
        org.assertj.core.api.Assertions.assertThat(Path.of("../frontend/dist/index.html")).exists();
    }

    @BeforeEach void syntheticFleet() {
        ((RideClock) clock).now.set(NOW);
        gateway.rejectNextUnlock(null);
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "trips", "trip_riders",
                "trip_policy_types", "trip_policies", "scooter_state_history", "scooter_state", "scooters")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        seed.run(new DefaultApplicationArguments());
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
        states.save(new ScooterState(new TelemetryReading(scooterId, NOW, 80, true, 0, hubId,
                40, -8, PositionStatus.AT_HUB, false), NOW));
    }

    private void open(Page page) {
        E2eLogin.serveAppRoutes(page, port);
        page.clock().setFixedTime(Date.from(NOW));
        page.navigate("http://localhost:" + port + "/");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Find a scooter").setExact(true)).click();
        assertThat(page.getByLabel("Hub")).isEnabled();
        page.getByLabel("Hub").selectOption(hubId.toString());
    }

    private Locator book(Page page) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Book scooter #" + scooterId).setExact(true));
    }

    private void start(Page page) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start trip on scooter #" + scooterId).setExact(true)).click();
        confirmStart(page);
    }

    private void confirmStart(Page page) {
        Locator dialog = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Start this trip?"));
        assertThat(dialog).containsText("€20.00");
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Start trip").setExact(true)).click();
    }

    private void advance(Page page, long seconds) {
        ((RideClock) clock).now.set(NOW.plusSeconds(seconds));
        page.clock().setFixedTime(Date.from(NOW.plusSeconds(seconds)));
    }

    private void finish(Page page) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("End trip").setExact(true)).click();
        page.getByRole(AriaRole.DIALOG).getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("End trip").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Trip complete"))).isVisible();
    }

    @Test void bookingCountdownSurvivesRefreshAndCancellationIsFree(Page page) {
        open(page);
        book(page).click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your booking"))).isVisible();
        assertThat(page.getByLabel("Time left on booking")).hasText("10:00");
        advance(page, 5);
        assertThat(page.getByLabel("Time left on booking")).hasText("9:55");
        page.reload();
        assertThat(page.getByLabel("Time left on booking")).hasText("9:55");
        assertThat(page.getByLabel("Hub")).hasValue(hubId.toString());
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel booking")).click();
        assertThat(page.getByText("Booking cancelled at no cost.")).isVisible();
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT COUNT(*) FROM deposit_holds").query(Integer.class).single()).isZero();
    }

    @Test void bookedRideCanStartAndEndWithSavedSummary(Page page) {
        open(page);
        book(page).click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start booked scooter")).click();
        confirmStart(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        advance(page, 120);
        jdbc.sql("UPDATE scooter_state SET reading_at = :now, odometer_km = 1.25 WHERE scooter_id = :id")
                .param("now", NOW.plusSeconds(120)).param("id", scooterId).update();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("End trip").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.DIALOG).getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Keep riding"))).isFocused();
        page.keyboard().press("Escape");
        assertThat(page.getByRole(AriaRole.DIALOG)).not().isVisible();
        finish(page);
        Locator summary = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Trip complete"));
        assertThat(summary).containsText("2 min 0 s");
        assertThat(summary).containsText("1.25 km");
        assertThat(summary).containsText("€0.00");
        page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("target/ride-journey-desktop.png")).setFullPage(true));
    }

    @Test void outsideHubAndOvertimeChargesAreShown(Page page) {
        open(page); start(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        advance(page, 2101);
        jdbc.sql("UPDATE scooter_state SET reading_at = :now, position_status = 'OUTSIDE_HUB', hub_id = NULL WHERE scooter_id = :id")
                .param("now", NOW.plusSeconds(2101)).param("id", scooterId).update();
        finish(page);
        Locator summary = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Trip complete"));
        assertThat(summary).containsText("Overtime (1 min)");
        assertThat(summary).containsText("€0.50");
        assertThat(summary).containsText("€5.00");
        assertThat(summary).containsText("€5.50");
    }

    @ParameterizedTest
    @CsvSource({"battery,Battery must be at least 10%", "hours,Scooter use is allowed from", "type,cannot use scooter type", "deposit,Deposit hold failed"})
    void refusalReasonIsVisibleWithoutAnActiveTrip(String kind, String message, Page page) {
        open(page);
        assertThat(book(page)).isEnabled();
        switch (kind) {
            case "battery" -> jdbc.sql("UPDATE scooter_state SET battery = 9 WHERE scooter_id = :id").param("id", scooterId).update();
            case "hours" -> jdbc.sql("UPDATE trip_policies SET allowed_from = '11:00', allowed_until = '12:00' WHERE category = 'CONTRACTOR'").update();
            case "type" -> {
                jdbc.sql("DELETE FROM trip_policy_types WHERE category = 'CONTRACTOR'").update();
                jdbc.sql("INSERT INTO trip_policy_types (category, scooter_type) VALUES ('CONTRACTOR', 'cargo')").update();
            }
            case "deposit" -> jdbc.sql("UPDATE deposit_accounts SET available_balance = 19.99 WHERE rider_id = 8103").update();
            default -> throw new IllegalArgumentException("Unknown refusal fixture");
        }
        start(page);
        assertThat(page.getByRole(AriaRole.ALERT)).containsText(message);
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT COUNT(*) FROM trips WHERE ended_at IS NULL AND cancelled_at IS NULL")
                .query(Integer.class).single()).isZero();
    }

    @Test void rejectedUnlockIsExplainedAndDepositIsReleased(Page page) {
        open(page);
        gateway.rejectNextUnlock("SCOOTER_FAULT");
        start(page);
        assertThat(page.getByRole(AriaRole.ALERT)).containsText("The scooter reported a fault");
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT available_balance FROM deposit_accounts WHERE rider_id = 8103")
                .query(java.math.BigDecimal.class).single()).isEqualByComparingTo("40.00");
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT status FROM deposit_holds").query(String.class).single()).isEqualTo("RELEASED");
    }

    @Test void anonymousUsersCanBrowseButCannotBook(Page page) {
        page.setExtraHTTPHeaders(Map.of("X-Test-Anonymous", "true"));
        open(page);
        assertThat(page.getByText("Sign in to book or start a ride.", new Page.GetByTextOptions().setExact(true))).isVisible();
        assertThat(book(page)).isDisabled();
    }

    @Test void narrowKeyboardFlowAndLightThemeRemainUsable(Page page) {
        page.setViewportSize(390, 844);
        open(page);
        page.getByLabel("Hub").focus();
        page.getByLabel("Hub").press("Space");
        page.keyboard().press("Escape");
        assertThat(page.getByLabel("Hub")).isFocused();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Switch to light theme")).click();
        book(page).focus(); book(page).press("Enter");
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your booking"))).isVisible();
        page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("target/ride-journey-mobile.png")).setFullPage(true));
        org.assertj.core.api.Assertions.assertThat((Boolean) page.evaluate("document.documentElement.scrollWidth <= innerWidth")).isTrue();
        org.assertj.core.api.Assertions.assertThat((String) page.evaluate("getComputedStyle(document.documentElement).scrollbarColor")).isNotEqualTo("auto");
    }

    @Test void offlineReadClosesUnsubmittedConfirmationAndRecovers(Page page) {
        open(page); book(page).click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start booked scooter")).click();
        assertThat(page.getByRole(AriaRole.DIALOG)).isVisible();
        page.context().setOffline(true);
        assertThat(page.getByRole(AriaRole.DIALOG)).not().isVisible();
        assertThat(page.getByRole(AriaRole.ALERT)).isVisible();
        page.context().setOffline(false);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Refresh ride")).click();
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start booked scooter"))).isEnabled();
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT COUNT(*) FROM trips").query(Integer.class).single()).isZero();
    }

    @Test void lostEndResponseReadsTheSavedOutcomeWithoutSendingAnotherEnd(Page page) {
        open(page); start(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        AtomicInteger endRequests = new AtomicInteger();
        page.route("**/api/trips/*/end", route -> {
            endRequests.incrementAndGet();
            route.fetch();
            route.abort("failed");
        });
        finish(page);
        org.assertj.core.api.Assertions.assertThat(endRequests.get()).isEqualTo(1);
    }
}
