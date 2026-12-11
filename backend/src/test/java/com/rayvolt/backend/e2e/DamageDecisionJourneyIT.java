package com.rayvolt.backend.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.TripRepository;
import com.rayvolt.backend.repository.TripRiderRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import com.rayvolt.backend.service.TripRulesService;
import com.rayvolt.backend.support.TestRiders;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-59")
class DamageDecisionJourneyIT {
    private static final String TECHNICIAN = "pt59-technician@e2e.valdren.example";
    private static final long RIDER_ID = 8593L;

    @LocalServerPort private int port;
    @Autowired private UserAccountRepository users;
    @Autowired private PasswordEncoder passwords;
    @Autowired private JdbcClient jdbc;
    @Autowired private TripRiderRepository riders;
    @Autowired private TripRepository trips;
    @Autowired private TripRulesService rules;
    private Long tripId;
    private Long ticketId;

    @BeforeAll
    static void frontendIsBuilt() {
        Assertions.assertThat(Path.of("../frontend/dist/index.html"))
                .as("Build the frontend first: cd frontend && npm ci && npm run build")
                .exists();
    }

    @BeforeEach
    void damageReportedOnAnEndedTrip() {
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "maintenance_tickets",
                "trips", "trip_riders", "scooter_state_history", "scooter_state", "scooters")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        TestRiders.deleteAccounts(jdbc);
        jdbc.sql("DELETE FROM users WHERE email LIKE 'pt59-%@e2e.valdren.example'").update();
        E2eLogin.account(users, passwords, TECHNICIAN, Role.TECHNICIAN, null);
        Long technicianId = users.findByEmail(TECHNICIAN).orElseThrow().getId();
        TestRiders.save(jdbc, riders, new TripRider(RIDER_ID, RiderCategory.WORKER, true, null));
        rules.update(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"), new BigDecimal("40.00"),
                new BigDecimal("2.00"), new BigDecimal("20.00")), "ana");

        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES ('Standard', 1, 'MAINTENANCE')").update();
        Long scooter = jdbc.sql("SELECT max(id) FROM scooters").query(Long.class).single();
        Instant end = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Trip trip = new Trip(RIDER_ID, scooter, end.minusSeconds(600), 1L, 0, 30, rules.current());
        trip.end(end, new ScooterState(new TelemetryReading(scooter, end, 80, true, 0, 1L, 40.6108, -8.7175,
                PositionStatus.AT_HUB, false), end), 1L);
        tripId = trips.save(trip).getId();
        jdbc.sql("""
                INSERT INTO maintenance_tickets
                    (scooter_id, ticket_type, description, priority, created_at, sla_deadline,
                     assigned_technician_id, status, trip_id, damage_status)
                VALUES (:scooter, 'REPAIR', 'Synthetic cracked grip', 'MEDIUM', CURRENT_TIMESTAMP,
                        DATEADD('DAY', 1, CURRENT_TIMESTAMP), :technician, 'IN_PROGRESS', :trip, 'PENDING')
                """).param("scooter", scooter).param("technician", technicianId).param("trip", tripId).update();
        ticketId = jdbc.sql("SELECT id FROM maintenance_tickets WHERE trip_id = :trip")
                .param("trip", tripId).query(Long.class).single();
    }

    private Locator card(Page page) {
        return page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText("Ticket #" + ticketId));
    }

    private Locator open(Page page, String button, String title) {
        E2eLogin.submit(page, port, TECHNICIAN, E2eLogin.PASSWORD);
        assertThat(card(page)).containsText("Reported by the rider, to check");
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Close ticket #" + ticketId)))
                .not().isVisible();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(button + " on ticket #" + ticketId)).click();
        return page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName(title + " the damage on ticket #" + ticketId + "?"));
    }

    private BigDecimal damageCharge() {
        return trips.findById(tripId).orElseThrow().getDamageCharge();
    }

    private String damageStatus() {
        return jdbc.sql("SELECT damage_status FROM maintenance_tickets WHERE id = :id")
                .param("id", ticketId).query(String.class).single();
    }

    @Test
    void technicianConfirmsTheDamageWithAFeeAndTheRiderIsCharged(Page page) {
        Locator dialog = open(page, "Confirm damage", "Confirm");
        assertThat(dialog).containsText("At most €40.00, set by the client manager.");
        dialog.getByLabel("Fee (€)").fill("25.50");
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Charge the rider")).click();

        assertThat(page.getByRole(AriaRole.STATUS))
                .hasText("Damage on ticket #" + ticketId + " confirmed. The rider is charged €25.50.");
        assertThat(card(page)).containsText("Confirmed, rider charged");
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Confirm damage on ticket #" + ticketId)))
                .not().isVisible();
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Close ticket #" + ticketId)))
                .isVisible();
        Assertions.assertThat(damageCharge()).isEqualByComparingTo("25.50");
        Assertions.assertThat(damageStatus()).isEqualTo("CONFIRMED");
    }

    @Test
    void feeAboveTheClientManagersDamageFeeIsNotSent(Page page) {
        Locator dialog = open(page, "Confirm damage", "Confirm");
        dialog.getByLabel("Fee (€)").fill("40.01");
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Charge the rider")).click();

        assertThat(dialog.getByRole(AriaRole.ALERT)).hasText("The fee (€) must be between 0.01 and 40.");
        assertThat(dialog).isVisible();
        Assertions.assertThat(damageCharge()).isNull();
        Assertions.assertThat(damageStatus()).isEqualTo("PENDING");
    }

    @Test
    void technicianRejectsTheDamageAndNothingIsCharged(Page page) {
        Locator dialog = open(page, "Reject damage", "Reject");
        assertThat(dialog).containsText("The rider will not be charged for this damage.");
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("No charge")).click();

        assertThat(page.getByRole(AriaRole.STATUS))
                .hasText("Damage on ticket #" + ticketId + " not confirmed. The rider is not charged.");
        assertThat(card(page)).containsText("Not confirmed, no charge");
        Assertions.assertThat(damageCharge()).isNull();
        Assertions.assertThat(damageStatus()).isEqualTo("REJECTED");
    }
}
