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

import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(MyTripsIT.NoAnimations.class)
@Tag("PT-19")
class MyTripsIT {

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
    void userSeesNoTripsYetWhenHistoryIsEmpty(Page page) {
        logInAsRider(page, "rider.empty.trips@e2e.valdren.example");
        openMyTripsPage(page);

        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("My trips"))).isVisible();
        assertThat(page.getByText("No trips yet", new Page.GetByTextOptions().setExact(true))).isVisible();
    }

    @Test
    void userSeesOwnTripsNewestFirstWithChargesAndNeverAnotherUsersTrips(Page page) {
        Long riderId = createRiderAccount("rider.history@e2e.valdren.example");
        Long otherRiderId = createRiderAccount("rider.other@e2e.valdren.example");

        List<Long> hubIds = jdbc.sql("SELECT id FROM hubs ORDER BY id ASC LIMIT 3")
                .query(Long.class)
                .list();
        Long firstHubId = hubIds.get(0);
        Long secondHubId = hubIds.get(1);
        Long thirdHubId = hubIds.size() > 2 ? hubIds.get(2) : firstHubId;

        String firstHubName = hubName(firstHubId);
        String secondHubName = hubName(secondHubId);
        String thirdHubName = hubName(thirdHubId);

        Long scooterId = addScooter("Standard", firstHubId);

        // Older trip for riderId: no charges
        Instant t1Start = Instant.parse("2026-12-10T08:00:00Z");
        Instant t1End = Instant.parse("2026-12-10T08:15:00Z");
        insertCompletedTrip(riderId, scooterId, t1Start, firstHubId, t1End, secondHubId,
                2.50, 0, "0.00", "0.00", null);

        // Newer trip for riderId: overtime + no hub charges
        Instant t2Start = Instant.parse("2026-12-10T10:00:00Z");
        Instant t2End = Instant.parse("2026-12-10T10:22:00Z");
        Long newerTripId = insertCompletedTrip(riderId, scooterId, t2Start, secondHubId, t2End, null,
                3.80, 2, "1.00", "5.00", "10.00");

        jdbc.sql("""
                INSERT INTO maintenance_tickets
                    (scooter_id, ticket_type, description, priority, created_at, sla_deadline,
                     fault_related, status, trip_id, damage_status)
                VALUES (:sc, :type, 'Scratched deck', 'HIGH', :c, :d, true, 'OPEN', :tripId, 'CONFIRMED')
                """)
                .param("sc", scooterId)
                .param("type", MaintenanceTicketType.values()[0].name())
                .param("c", Timestamp.from(t2End))
                .param("d", Timestamp.from(t2End.plus(4, ChronoUnit.HOURS)))
                .param("tripId", newerTripId)
                .update();

        // Trip belonging to another rider (must never appear)
        Instant t3Start = Instant.parse("2026-12-10T11:00:00Z");
        Instant t3End = Instant.parse("2026-12-10T11:40:00Z");
        insertCompletedTrip(otherRiderId, scooterId, t3Start, thirdHubId, t3End, firstHubId,
                9.99, 0, "0.00", "0.00", null);

        E2eLogin.submit(page, port, "rider.history@e2e.valdren.example", E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();

        openMyTripsPage(page);

        Locator cards = page.locator(".trip-card");
        assertThat(cards).hasCount(2);

        // First card is the newest trip (secondHub -> Outside hub, 22 min, 3.80 km, 6.00 EUR)
        Locator newestCard = cards.nth(0);
        assertThat(newestCard).containsText(secondHubName + " → Outside hub");
        assertThat(newestCard).containsText("22 min");
        assertThat(newestCard).containsText("3.80 km");
        assertThat(newestCard).containsText("Confirmed");
        assertThat(newestCard).containsText("€16.00");
        assertThat(newestCard).containsText("Overtime");
        assertThat(newestCard).containsText("€1.00");
        assertThat(newestCard).containsText("No hub");
        assertThat(newestCard).containsText("€5.00");
        assertThat(newestCard).containsText("Damage");
        assertThat(newestCard).containsText("€10.00");

        // Second card is the older trip (firstHub -> secondHub, 15 min, 2.50 km, no charges)
        Locator olderCard = cards.nth(1);
        assertThat(olderCard).containsText(firstHubName + " → " + secondHubName);
        assertThat(olderCard).containsText("15 min");
        assertThat(olderCard).containsText("2.50 km");
        assertThat(olderCard).containsText("No damage");
        assertThat(olderCard).containsText("No charges applied");

        // Another rider's trip distance is never rendered
        assertThat(page.locator(".trips-list")).not().containsText("9.99 km");
    }

    private void openMyTripsPage(Page page) {
        page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Main"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("My trips").setExact(true))
                .click();
    }

    private void logInAsRider(Page page, String email) {
        createRiderAccount(email);
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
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

    private Long addScooter(String type, Long hubId) {
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES (:type, :hubId, 'AVAILABLE')")
                .param("type", type)
                .param("hubId", hubId)
                .update();
        return jdbc.sql("SELECT MAX(id) FROM scooters").query(Long.class).single();
    }

    private String hubName(Long hubId) {
        return jdbc.sql("SELECT name FROM hubs WHERE id = :id")
                .param("id", hubId)
                .query(String.class)
                .single();
    }

        private Long insertCompletedTrip(Long riderId, Long scooterId, Instant startedAt, Long startHubId,
            Instant endedAt, Long endHubId, double kmRidden, long overtimeMinutes,
            String overtimeCharge, String noHubCharge, String damageCharge) {
        jdbc.sql("""
                INSERT INTO trips (rider_id, scooter_id, started_at, start_hub_id, start_odometer_km,
                                   max_minutes, overtime_rate, ended_at, end_hub_id, km_ridden,
                                   overtime_minutes, overtime_charge, no_hub_charge, damage_charge,
                                   unlock_confirmed, client_price_per_km)
                VALUES (:rider, :scooter, :started, :startHub, 10.0,
                        30, 0.50, :ended, :endHub, :km,
                        :otMin, :otCharge, :noHubCharge, :damageCharge,
                        true, 0.25)
                """)
                .param("rider", riderId)
                .param("scooter", scooterId)
                .param("started", Timestamp.from(startedAt))
                .param("startHub", startHubId)
                .param("ended", Timestamp.from(endedAt))
                .param("endHub", endHubId)
                .param("km", kmRidden)
                .param("otMin", overtimeMinutes)
                .param("otCharge", overtimeCharge)
                .param("noHubCharge", noHubCharge)
                .param("damageCharge", damageCharge)
                .update();
        return jdbc.sql("SELECT MAX(id) FROM trips").query(Long.class).single();
    }
}