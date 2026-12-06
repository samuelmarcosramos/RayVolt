package com.rayvolt.backend.e2e;

import com.microsoft.playwright.*;
import com.microsoft.playwright.junit.*;
import com.microsoft.playwright.options.*;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.support.TestRiders;
import org.junit.jupiter.api.*;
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
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/",
        "spring.datasource.url=jdbc:h2:mem:report-damage-journey", "rayvolt.bookings.expiry-enabled=false"})
@UsePlaywright(ReportDamageJourneyIT.NoAnimations.class)
@Tag("PT-37")
class ReportDamageJourneyIT {
    static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    static final long RIDER_ID = 8137L;
    static final String RIDER_EMAIL = "rider.8137@e2e.valdren.example";
    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired TripRiderRepository riders;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired MaintenanceTicketRepository tickets;
    @Autowired PasswordEncoder passwords;
    @TestBean java.time.Clock clock;
    private Long scooterId;
    private Long hubId;

    static java.time.Clock clock() { return new DamageClock(); }

    static class DamageClock extends java.time.Clock {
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

    @BeforeEach void riderOnATrip(Page page) {
        ((DamageClock) clock).now.set(NOW);
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "trips", "trip_riders",
                "maintenance_tickets", "scooter_state_history", "scooter_state", "scooters")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        TestRiders.deleteAccounts(jdbc);
        TestRiders.ensureDefaultWorkerPolicy(jdbc);
        TestRiders.save(jdbc, riders, new TripRider(RIDER_ID, RiderCategory.WORKER, true, null));
        jdbc.sql("UPDATE users SET email = :email, password_hash = :hash WHERE id = :id")
                .param("email", RIDER_EMAIL).param("hash", passwords.encode(E2eLogin.PASSWORD)).param("id", RIDER_ID).update();
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
        states.save(new ScooterState(new TelemetryReading(scooterId, NOW, 80, true, 0, hubId,
                40, -8, PositionStatus.AT_HUB, false), NOW));

        page.clock().setFixedTime(Date.from(NOW));
        E2eLogin.submit(page, port, RIDER_EMAIL, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Find a scooter").setExact(true)).click();
        page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Valdren Works site map"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Main Gate")).click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start trip on scooter #" + scooterId).setExact(true)).click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();

        ((DamageClock) clock).now.set(NOW.plusSeconds(120));
        page.clock().setFixedTime(Date.from(NOW.plusSeconds(120)));
        jdbc.sql("UPDATE scooter_state SET reading_at = :now WHERE scooter_id = :id")
                .param("now", NOW.plusSeconds(120)).param("id", scooterId).update();
    }

    private Locator openEndDialog(Page page) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("End trip").setExact(true)).click();
        return page.getByRole(AriaRole.DIALOG);
    }

    private Locator confirmEnd(Locator dialog) {
        return dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("End trip").setExact(true));
    }

    @Test void reportingDamageNeedsADescriptionAndOpensARepairTicket(Page page) {
        Locator dialog = openEndDialog(page);
        Locator reportDamage = dialog.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("Report damage"));
        assertThat(reportDamage).not().isChecked();
        assertThat(dialog.getByLabel("What happened?")).not().isVisible();

        reportDamage.check();
        Locator description = dialog.getByLabel("What happened?");
        assertThat(description).hasAttribute("maxlength", "500");
        assertThat(confirmEnd(dialog)).isDisabled();
        description.fill("   ");
        assertThat(confirmEnd(dialog)).isDisabled();

        description.fill("Front brake does not work");
        assertThat(dialog).containsText("25/500 characters");
        assertThat(confirmEnd(dialog)).isEnabled();
        confirmEnd(dialog).click();

        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Trip complete"))).isVisible();
        assertThat(page.getByText("Damage reported, the scooter goes to repair.")).isVisible();
        org.assertj.core.api.Assertions.assertThat(tickets.findAll()).singleElement().satisfies(ticket -> {
            org.assertj.core.api.Assertions.assertThat(ticket.getScooterId()).isEqualTo(scooterId);
            org.assertj.core.api.Assertions.assertThat(ticket.getType()).isEqualTo(MaintenanceTicketType.REPAIR);
            org.assertj.core.api.Assertions.assertThat(ticket.getDescription()).isEqualTo("Front brake does not work");
        });
        org.assertj.core.api.Assertions.assertThat(scooters.findById(scooterId).orElseThrow().getStatus())
                .isEqualTo(ScooterStatus.MAINTENANCE);
    }

    @Test void untickingReportDamageEndsTheTripWithoutATicket(Page page) {
        Locator dialog = openEndDialog(page);
        Locator reportDamage = dialog.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("Report damage"));
        reportDamage.check();
        dialog.getByLabel("What happened?").fill("Scratched handle");
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Keep riding")).click();
        assertThat(dialog).not().isVisible();

        dialog = openEndDialog(page);
        assertThat(dialog.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("Report damage"))).not().isChecked();
        confirmEnd(dialog).click();

        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Trip complete"))).isVisible();
        assertThat(page.getByText("Trip ended.", new Page.GetByTextOptions().setExact(true))).isVisible();
        org.assertj.core.api.Assertions.assertThat(tickets.findAll()).isEmpty();
        org.assertj.core.api.Assertions.assertThat(scooters.findById(scooterId).orElseThrow().getStatus())
                .isEqualTo(ScooterStatus.AVAILABLE);
    }

    @Test void damageReportIsKeptAfterAFailedEndAndSentWithTheRetry(Page page) {
        jdbc.sql("UPDATE scooter_state SET position_status = 'MOVING', hub_id = NULL WHERE scooter_id = :id")
                .param("id", scooterId).update();
        Locator dialog = openEndDialog(page);
        dialog.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("Report damage")).check();
        dialog.getByLabel("What happened?").fill("Front brake does not work");
        confirmEnd(dialog).click();

        assertThat(page.getByRole(AriaRole.ALERT)).containsText("The scooter position is still updating");
        assertThat(dialog).not().isVisible();
        org.assertj.core.api.Assertions.assertThat(tickets.findAll()).isEmpty();

        jdbc.sql("UPDATE scooter_state SET position_status = 'AT_HUB', hub_id = :hub WHERE scooter_id = :id")
                .param("hub", hubId).param("id", scooterId).update();
        dialog = openEndDialog(page);
        assertThat(dialog.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName("Report damage"))).isChecked();
        assertThat(dialog.getByLabel("What happened?")).hasValue("Front brake does not work");
        confirmEnd(dialog).click();

        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Trip complete"))).isVisible();
        assertThat(page.getByText("Damage reported, the scooter goes to repair.")).isVisible();
        org.assertj.core.api.Assertions.assertThat(tickets.findAll()).singleElement().satisfies(ticket -> {
            org.assertj.core.api.Assertions.assertThat(ticket.getScooterId()).isEqualTo(scooterId);
            org.assertj.core.api.Assertions.assertThat(ticket.getType()).isEqualTo(MaintenanceTicketType.REPAIR);
            org.assertj.core.api.Assertions.assertThat(ticket.getDescription()).isEqualTo("Front brake does not work");
        });
        org.assertj.core.api.Assertions.assertThat(scooters.findById(scooterId).orElseThrow().getStatus())
                .isEqualTo(ScooterStatus.MAINTENANCE);
    }
}
