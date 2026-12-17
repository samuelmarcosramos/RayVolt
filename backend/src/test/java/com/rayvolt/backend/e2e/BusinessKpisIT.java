package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.Options;
import com.microsoft.playwright.junit.OptionsFactory;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ReducedMotion;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import com.rayvolt.backend.support.TestRiders;
import java.nio.file.Path;
import java.sql.Timestamp;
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

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(BusinessKpisIT.NoAnimations.class)
@Tag("PT-53")
class BusinessKpisIT {
    private static final Path FRONTEND_BUILD = Path.of("../frontend/dist/index.html");

    @LocalServerPort private int port;
    @Autowired private UserAccountRepository users;
    @Autowired private PasswordEncoder passwords;
    @Autowired private JdbcClient jdbc;

    public static class NoAnimations implements OptionsFactory {
        @Override
        public Options getOptions() {
            return new Options().setContextOptions(
                    new Browser.NewContextOptions().setReducedMotion(ReducedMotion.REDUCE));
        }
    }

    @BeforeAll
    static void frontendIsBuilt() {
        Assertions.assertThat(FRONTEND_BUILD)
                .as("Build the frontend first: cd frontend && npm ci && npm run build")
                .exists();
    }

    @BeforeEach
    void cleanDatabase() {
        jdbc.sql("DELETE FROM deposit_holds").update();
        jdbc.sql("DELETE FROM deposit_accounts").update();
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooter_state").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Test
    void clientManagerSeesBusinessKpisAndSwitchesPeriod(Page page) {
        E2eLogin.account(users, passwords, "manager.kpis@e2e.valdren.example", Role.CLIENT_MANAGER, null);
        Long riderId = createRiderAccount("rider.kpis@e2e.valdren.example");

        List<Long> hubIds = jdbc.sql("SELECT id FROM hubs ORDER BY id ASC LIMIT 2").query(Long.class).list();
        Long firstHubId = hubIds.get(0);
        Long secondHubId = hubIds.size() > 1 ? hubIds.get(1) : firstHubId;
        String firstHubName = jdbc.sql("SELECT name FROM hubs WHERE id = :id")
                .param("id", firstHubId).query(String.class).single();

        Long inUseId = addScooter("IN_USE", firstHubId);
        addScooter("AVAILABLE", firstHubId);

        Instant now = Instant.now();
        // Today trip with overtime (€2.00)
        insertTrip(riderId, inUseId, firstHubId, secondHubId,
                now.minus(30, ChronoUnit.MINUTES), now.minus(10, ChronoUnit.MINUTES), 4, "2.00", "0.00");
        // 5 days ago trip with no-hub (€5.00)
        insertTrip(riderId, inUseId, firstHubId, null,
                now.minus(5, ChronoUnit.DAYS).minus(15, ChronoUnit.MINUTES),
                now.minus(5, ChronoUnit.DAYS), 0, "0.00", "5.00");

        // 1 on-time closed ticket today -> 100% SLA
        String ticketType = MaintenanceTicketType.values()[0].name();
        jdbc.sql("""
                INSERT INTO maintenance_tickets
                    (scooter_id, ticket_type, description, priority, created_at, sla_deadline,
                     fault_related, close_note, closed_at, closed_late, status)
                VALUES (:sc, :type, 'Brake check', 'HIGH', :c, :d, false, 'Fixed', :cl, false, 'CLOSED')
                """)
                .param("sc", inUseId)
                .param("type", ticketType)
                .param("c", Timestamp.from(now.minus(2, ChronoUnit.HOURS)))
                .param("d", Timestamp.from(now.plus(2, ChronoUnit.HOURS)))
                .param("cl", Timestamp.from(now.minus(1, ChronoUnit.HOURS)))
                .update();

        E2eLogin.submit(page, port, "manager.kpis@e2e.valdren.example", E2eLogin.PASSWORD);
        page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Main"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("KPIs").setExact(true))
                .click();

        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Business KPIs"))).isVisible();
        assertThat(page.getByLabel("Completed trips")).containsText("2");
        assertThat(page.getByLabel("Fleet usage")).containsText("50%");
        assertThat(page.getByLabel("Maintenance SLA")).containsText("100%");
        assertThat(page.getByLabel("Trips per hub")).containsText(firstHubName);
        assertThat(page.getByLabel("Penalties by type")).containsText("€2.00");
        assertThat(page.getByLabel("Penalties by type")).containsText("€5.00");

        // Switch period to Today -> only 1 completed trip
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Today").setExact(true)).click();
        assertThat(page.getByLabel("Completed trips")).containsText("1");
    }

    private Long createRiderAccount(String email) {
        jdbc.sql("DELETE FROM trip_riders WHERE id IN (SELECT id FROM users WHERE email = :email)")
                .param("email", email).update();
        E2eLogin.account(users, passwords, email, Role.USER, null);
        Long id = users.findByEmail(email).orElseThrow().getId();
        jdbc.sql("INSERT INTO trip_riders (id, category, enabled) VALUES (:id, 'WORKER', TRUE)")
                .param("id", id).update();
        TestRiders.ensureDefaultWorkerPolicy(jdbc);
        return id;
    }

    private Long addScooter(String status, Long hubId) {
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES ('Standard', :hubId, :status)")
                .param("hubId", hubId)
                .param("status", status)
                .update();
        return jdbc.sql("SELECT MAX(id) FROM scooters").query(Long.class).single();
    }

    private void insertTrip(Long riderId, Long scooterId, Long startHubId, Long endHubId,
            Instant startedAt, Instant endedAt, long otMin, String otCharge, String noHubCharge) {
        jdbc.sql("""
                INSERT INTO trips (rider_id, scooter_id, started_at, start_hub_id, start_odometer_km,
                                   max_minutes, overtime_rate, ended_at, end_hub_id, km_ridden,
                                   overtime_minutes, overtime_charge, no_hub_charge, unlock_confirmed,
                                   client_price_per_km)
                VALUES (:rider, :scooter, :started, :startHub, 10.0,
                        15, 0.50, :ended, :endHub, 2.0,
                        :otMin, CAST(:ot AS NUMERIC), CAST(:nh AS NUMERIC), true, 0.25)
                """)
                .param("rider", riderId).param("scooter", scooterId)
                .param("started", Timestamp.from(startedAt)).param("startHub", startHubId)
                .param("ended", Timestamp.from(endedAt)).param("endHub", endHubId)
                .param("otMin", otMin).param("ot", otCharge).param("nh", noHubCharge)
                .update();
    }
}