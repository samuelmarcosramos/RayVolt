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
@UsePlaywright(RideJourneySupport.NoAnimations.class)
abstract class RideJourneySupport {

    static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    static final String RIDER_EMAIL = "rider.8103@e2e.valdren.example";
    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired TripRiderRepository riders;
    @Autowired TripPolicyRepository policies;
    @Autowired DepositAccountRepository accounts;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired StubScooterGateway gateway;
    @Autowired PasswordEncoder passwords;
    @TestBean java.time.Clock clock;
    protected Long scooterId;
    protected Long hubId;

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
                30, Set.of("Standard", "Cargo", "Patrol")));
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

    protected void open(Page page) {
        page.clock().setFixedTime(Date.from(NOW));
        E2eLogin.submit(page, port, RIDER_EMAIL, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Find a scooter").setExact(true)).click();
        mapHub(page).click();
    }

    protected Locator mapHub(Page page) {
        return page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Valdren Works site map"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Main Gate"));
    }

    protected Locator book(Page page) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Book scooter #" + scooterId).setExact(true));
    }

    protected void start(Page page) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start trip on scooter #" + scooterId).setExact(true)).click();
        confirmStart(page);
    }

    protected void confirmStart(Page page) {
        Locator dialog = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Start this trip?"));
        assertThat(dialog).containsText("€20.00");
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Start trip").setExact(true)).click();
    }

    protected void advance(Page page, long seconds) {
        ((RideClock) clock).now.set(NOW.plusSeconds(seconds));
        page.clock().setFixedTime(Date.from(NOW.plusSeconds(seconds)));
    }

    protected void finish(Page page) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("End trip").setExact(true)).click();
        page.getByRole(AriaRole.DIALOG).getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("End trip").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Trip complete"))).isVisible();
    }

}
