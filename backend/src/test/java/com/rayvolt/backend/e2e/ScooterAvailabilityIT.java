package com.rayvolt.backend.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.microsoft.playwright.junit.Options;
import com.microsoft.playwright.junit.OptionsFactory;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ReducedMotion;
import java.nio.file.Path;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(ScooterAvailabilityIT.NoAnimations.class)
@Tag("PT-14")
class ScooterAvailabilityIT {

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
    void emptyFleet() {
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Test
    void userCanFindAvailableScootersAndFilterByType(Page page) {
        Long standard = addScooter("Standard", 1, "AVAILABLE", 10);
        Long patrol = addScooter("Patrol", 1, "AVAILABLE", 50);
        Long belowThreshold = addScooter("Standard", 1, "AVAILABLE", 9);
        Long inUse = addScooter("Patrol", 1, "IN_USE", 90);
        Long otherHub = addScooter("Standard", 2, "AVAILABLE", 90);
        Long unknown = addScooter("Cargo", 1, "AVAILABLE", null);

        logInAsRider(page);
        findAvailabilityPage(page);
        pickHub(page, "Main Gate");

        Locator scooters = page.getByRole(AriaRole.LIST,
                new Page.GetByRoleOptions().setName("Available scooters at Main Gate"));
        assertThat(scooters).containsText("#" + standard);
        assertThat(scooters).containsText("Standard");
        assertThat(scooters).containsText("#" + patrol);
        assertThat(scooters).containsText("Patrol");
        assertThat(scooters).containsText("#" + unknown);
        assertThat(scooters).containsText("Unknown");
        assertThat(scooters).not().containsText("#" + belowThreshold);
        assertThat(scooters).not().containsText("#" + inUse);
        assertThat(scooters).not().containsText("#" + otherHub);

        pickType(page, "Patrol");
        assertThat(scooters).containsText("#" + patrol);
        assertThat(scooters).containsText("50%");
        assertThat(scooters).not().containsText("#" + standard);
    }

    @Test
    void userSeesEmptyStateWhenNoScootersMatch(Page page) {
        addScooter("Standard", 2, "AVAILABLE", 100);

        logInAsRider(page);
        findAvailabilityPage(page);
        pickHub(page, "Production Hall");
        pickType(page, "Cargo");

        assertThat(page.getByText("No scooters of this type here right now.", new Page.GetByTextOptions().setExact(true)))
                .isVisible();
    }

    @Test
    @Tag("PT-426")
    void mapShowsTheFourHubsWithAvailableScootersOfTheChosenType(Page page) {
        addScooter("Standard", 1, "AVAILABLE", 80);
        addScooter("Patrol", 1, "AVAILABLE", 80);
        addScooter("Patrol", 1, "IN_USE", 80);

        logInAsRider(page);
        findAvailabilityPage(page);
        for (String hub : new String[] {"Production Hall", "Warehouse", "Security Post"}) {
            assertThat(mapHub(page, hub)).isVisible();
        }
        assertThat(mapHub(page, "Main Gate")).hasAttribute("title", "Main Gate, 2 available scooters");

        pickType(page, "Patrol");
        assertThat(mapHub(page, "Main Gate")).hasAttribute("title", "Main Gate, 1 available scooter");
    }

    @Test
    @Tag("PT-426")
    void mapNeverShowsWhereScootersInUseAre(Page page) {
        Long inUse = addScooter("Standard", 1, "IN_USE", null);
        jdbc.sql("""
                INSERT INTO scooter_state
                    (scooter_id, reading_at, received_at, battery, locked, speed_kmh, hub_id, lat, lon,
                     position_status, fault, odometer_km)
                VALUES (:id, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 70, false, 15, NULL, 40.6090, -8.7170,
                        'MOVING', false, 0)
                """).param("id", inUse).update();

        logInAsRider(page);
        findAvailabilityPage(page);
        assertThat(mapHub(page, "Main Gate")).isVisible();
        assertThat(siteMap(page).locator(".map-scooter")).hasCount(0);
    }

    private Locator siteMap(Page page) {
        return page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Valdren Works site map"));
    }

    private Locator mapHub(Page page, String name) {
        return siteMap(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name));
    }

    /** A USER account with the trip_riders row of the same id, which the rider endpoints look up. */
    private void logInAsRider(Page page) {
        String email = "rider.availability@e2e.valdren.example";
        jdbc.sql("DELETE FROM trip_riders WHERE id IN (SELECT id FROM users WHERE email = :email)")
                .param("email", email).update();
        E2eLogin.account(users, passwords, email, Role.USER, null);
        Long id = users.findByEmail(email).orElseThrow().getId();
        jdbc.sql("INSERT INTO trip_riders (id, category, enabled) VALUES (:id, 'WORKER', TRUE)").param("id", id).update();
        ensureDefaultWorkerPolicy();
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
    }

    /** Other tests in this JVM may clear trip_policies; put back the seeded WORKER policy (V9). */
    private void ensureDefaultWorkerPolicy() {
        jdbc.sql("""
                INSERT INTO trip_policies (category, allowed_from, allowed_until, time_zone,
                                           minimum_battery, max_minutes, overtime_rate)
                SELECT 'WORKER', TIME '00:00:00', TIME '00:00:00', 'Europe/Lisbon', 10, 30, 0.50
                WHERE NOT EXISTS (SELECT 1 FROM trip_policies WHERE category = 'WORKER')""").update();
        jdbc.sql("""
                INSERT INTO trip_policy_types (category, scooter_type)
                SELECT 'WORKER', types.scooter_type FROM (VALUES ('standard'), ('cargo'), ('patrol')) AS types(scooter_type)
                WHERE NOT EXISTS (SELECT 1 FROM trip_policy_types WHERE category = 'WORKER')""").update();
    }

    private void findAvailabilityPage(Page page) {
        page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Main"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Find a scooter").setExact(true))
                .click();
    }

    private void pickHub(Page page, String name) {
        mapHub(page, name).click();
    }

    private void pickType(Page page, String type) {
        page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Filter by scooter type"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(type))
                .click();
    }

    private Long addScooter(String type, int hubId, String status, Integer batteryPercent) {
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES (:type, :hubId, :status)")
                .param("type", type)
                .param("hubId", hubId)
                .param("status", status)
                .update();
        Long id = jdbc.sql("SELECT MAX(id) FROM scooters").query(Long.class).single();
        if (batteryPercent != null) {
            jdbc.sql("""
                    INSERT INTO scooter_state
                        (scooter_id, reading_at, received_at, battery, locked, speed_kmh, hub_id, lat, lon,
                         position_status, fault, odometer_km)
                    VALUES (:id, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, :battery, false, 0, :hub, 0, 0,
                            'AT_HUB', false, 0)
                    """).param("id", id).param("battery", batteryPercent).param("hub", hubId).update();
        }
        return id;
    }
}
