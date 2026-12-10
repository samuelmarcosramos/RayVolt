package com.rayvolt.backend.e2e;

import com.rayvolt.backend.support.TestRiders;
import com.microsoft.playwright.*;
import com.microsoft.playwright.junit.*;
import com.microsoft.playwright.options.*;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.StubScooterGateway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/",
        "spring.datasource.url=jdbc:h2:mem:ride-journey", "rayvolt.bookings.expiry-enabled=false"})
@UsePlaywright(RideJourneyIT.NoAnimations.class)
@Tag("PT-15") @Tag("PT-16") @Tag("PT-17")
class RideJourneyIT {
    static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    static final String RIDER_EMAIL = "rider.8103@e2e.valdren.example";
    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired UserAccountRepository users;
    @Autowired com.rayvolt.backend.service.TelemetryService telemetry;
    @Autowired TripRiderRepository riders;
    @Autowired TripPolicyRepository policies;
    @Autowired DepositAccountRepository accounts;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired StubScooterGateway gateway;
    @Autowired PasswordEncoder passwords;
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

    @BeforeAll static void frontendBuilt() {
        org.assertj.core.api.Assertions.assertThat(Path.of("../frontend/dist/index.html")).exists();
    }

    @BeforeEach void syntheticFleet() {
        ((RideClock) clock).now.set(NOW);
        gateway.rejectNextUnlock(null);
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "trips", "trip_riders",
                "trip_policy_types", "trip_policies", "maintenance_tickets", "scooter_state_history", "scooter_state", "scooters")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        TestRiders.deleteAccounts(jdbc);
        policies.save(new TripPolicy(RiderCategory.CONTRACTOR, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon",
                10, 30, new java.math.BigDecimal("0.50"), Set.of("Standard", "Cargo", "Patrol")));
        TestRiders.save(jdbc, riders, new TripRider(8103L, RiderCategory.CONTRACTOR, true, LocalDate.of(2026, 12, 25)));
        // The rider logs in through the real login page: their account id is the rider id.
        jdbc.sql("UPDATE users SET email = :email, password_hash = :hash WHERE id = 8103")
                .param("email", RIDER_EMAIL).param("hash", passwords.encode(E2eLogin.PASSWORD)).update();
        accounts.save(new DepositAccount(8103L, new java.math.BigDecimal("40.00")));
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
        states.save(new ScooterState(new TelemetryReading(scooterId, NOW, 80, true, 0, hubId,
                40, -8, PositionStatus.AT_HUB, false), NOW));
    }

    private void open(Page page) {
        page.clock().setFixedTime(Date.from(NOW));
        E2eLogin.submit(page, port, RIDER_EMAIL, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Find a scooter").setExact(true)).click();
        mapHub(page).click();
    }

    private Locator mapHub(Page page) {
        return page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Valdren Works site map"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Main Gate"));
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
        assertThat(mapHub(page)).hasAttribute("title", "Main Gate, 0 available scooters");
        advance(page, 5);
        assertThat(page.getByLabel("Time left on booking")).hasText("9:55");
        page.reload();
        assertThat(page.getByLabel("Time left on booking")).hasText("9:55");
        assertThat(page).hasURL(java.util.regex.Pattern.compile(".*[?&]hub=" + hubId + "(?:&.*)?$"));
        assertThat(mapHub(page)).isVisible();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel booking")).click();
        assertThat(page.getByText("Booking cancelled at no cost.")).isVisible();
        assertThat(mapHub(page)).hasAttribute("title", "Main Gate, 1 available scooter");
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

    @Test void anonymousUsersAreSentToLoginBeforeBooking(Page page) {
        E2eLogin.serveAppRoutes(page, port);
        page.navigate("http://localhost:" + port + "/availability");
        assertThat(page).hasURL("http://localhost:" + port + "/login");
        assertThat(book(page)).not().isVisible();
    }

    @Test void narrowKeyboardFlowAndLightThemeRemainUsable(Page page) {
        page.setViewportSize(390, 844);
        open(page);
        mapHub(page).focus();
        assertThat(mapHub(page)).isFocused();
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

    @ParameterizedTest @Tag("PT-57")
    @CsvSource({"1801,0,€0.00", "2100,0,€0.00", "2101,1,€0.50", "2160,1,€0.50", "2161,2,€1.00"})
    void savedOvertimeAppearsOnTripsPage(long seconds, int minutes, String charge, Page page) {
        open(page); start(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        advance(page, seconds);
        jdbc.sql("UPDATE scooter_state SET reading_at = :now WHERE scooter_id = :id")
                .param("now", NOW.plusSeconds(seconds)).param("id", scooterId).update();
        finish(page);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Trips").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.TABLE)).containsText(minutes + " min");
        assertThat(page.getByRole(AriaRole.TABLE)).containsText(charge);
        page.reload();
        assertThat(page.getByRole(AriaRole.TABLE)).containsText(minutes + " min");
        assertThat(page.getByRole(AriaRole.TABLE)).containsText(charge);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Next").setExact(true))).isDisabled();
    }


    @Test @Tag("PT-57")
    void tripsPageExplainsEmptyHistoryAndRecoversFromLoadFailure(Page page) {
        open(page);
        page.route("**/api/trips?page=0", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(503).setContentType("application/problem+json").setBody("{}")));
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Trips").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.ALERT)).containsText("Trips could not be loaded");
        page.unroute("**/api/trips?page=0");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Try again")).click();
        assertThat(page.getByText("No completed trips.")).isVisible();
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Previous").setExact(true))).isDisabled();
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Next").setExact(true))).isDisabled();
    }

    @ParameterizedTest @Tag("PT-58")
    @CsvSource({"OUTSIDE_HUB,€5.00,Outside hub", "AT_HUB,€0.00,At hub"})
    void outsideHubChargeIsSavedInHistoryAndTheOperatorSeesTheTelemetryPosition(
            PositionStatus position, String charge, String location, Page page) {
        open(page); start(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        try (BrowserContext operatorContext = page.context().browser().newContext()) {
            Page operator = operatorContext.newPage();
            operator.clock().setFixedTime(Date.from(NOW));
            E2eLogin.as(operator, port, Role.OPERATOR, users, passwords);
            operator.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();
            Locator fleetRow = operator.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHas(
                    operator.getByRole(AriaRole.ROWHEADER, new Page.GetByRoleOptions().setName("#" + scooterId).setExact(true))));
            assertThat(operator.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText("Live"))).isVisible();
            assertThat(fleetRow).containsText("In use");
            assertThat(fleetRow).containsText("At hub");
            operator.evaluate("() => { window.pt58Document = true }");
            advance(page, 600);
            operator.clock().setFixedTime(Date.from(NOW.plusSeconds(600)));
            // Outside telemetry can still carry the previous hub id; its position status is authoritative.
            telemetry.record(new TelemetryReading(scooterId, NOW.plusSeconds(600), 80, false, 0,
                    hubId, 40, -8, position, false));
            assertThat(fleetRow).containsText(location);
            finish(page);
            assertThat(fleetRow).containsText("Available");
            assertThat(fleetRow).containsText(location);
            org.assertj.core.api.Assertions.assertThat(operator.evaluate("() => window.pt58Document")).isEqualTo(true);
            page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Trips").setExact(true)).click();
            Locator trips = page.getByRole(AriaRole.TABLE);
            assertThat(trips.getByRole(AriaRole.COLUMNHEADER, new Locator.GetByRoleOptions().setName("Outside-hub charge"))).isVisible();
            assertThat(trips.getByRole(AriaRole.ROW).nth(1).getByRole(AriaRole.CELL).last()).hasText(charge);
            page.reload();
            assertThat(trips.getByRole(AriaRole.ROW).nth(1).getByRole(AriaRole.CELL).last()).hasText(charge);
            operator.reload();
            assertThat(fleetRow).containsText(location);
            assertThat(fleetRow).containsText("Available");
        }
    }
}
