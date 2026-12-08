package com.rayvolt.backend.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.microsoft.playwright.junit.Options;
import com.microsoft.playwright.junit.OptionsFactory;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ReducedMotion;
import com.rayvolt.backend.model.PositionStatus;
import com.rayvolt.backend.model.TelemetryReading;
import com.rayvolt.backend.service.TelemetryService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.regex.Pattern;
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
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-46")
class FleetDashboardIT {

    private static final Path FRONTEND_BUILD = Path.of("../frontend/dist/index.html");

    @LocalServerPort private int port;
    @Autowired private UserAccountRepository users;
    @Autowired private PasswordEncoder passwords;
    @Autowired private TelemetryService telemetry;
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
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM users WHERE email LIKE 'pt39-%@e2e.valdren.example' "
                + "OR email LIKE 'pt40-%@e2e.valdren.example'").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Test
    void tableUpdatesLiveWithoutReloadingThePage(Page page) {
        Long scooter = addScooterAtMainGate();
        telemetry.record(reading(scooter, Instant.now(), 64, PositionStatus.AT_HUB, 40.612, -8.7175));
        Locator row = openFleet(page, scooter);
        assertThat(row).containsText("64%");
        assertThat(row).containsText("Main Gate");
        assertThat(row).containsText("At hub");

        page.evaluate("() => { window.sameDocument = true }");
        telemetry.record(reading(scooter, Instant.now().plusSeconds(1), 31, PositionStatus.MOVING, 40.610, -8.718));

        assertThat(row).containsText("31%");
        assertThat(row).containsText("Main Gate");
        assertThat(row).containsText("On the move");
        Assertions.assertThat(page.evaluate("() => window.sameDocument")).as("Page was not reloaded").isEqualTo(true);
    }

    @Test
    @Tag("PT-38")
    void operatorCreatesMaintenanceTicketFromFleetAndSeesStatusUpdate(Page page) {
        Long scooter = addScooterAtMainGate();
        Locator row = openFleet(page, scooter);
        assertThat(row).containsText("Available");

        page.getByLabel("Scooter").selectOption(scooter.toString());
        page.getByLabel("Ticket type").selectOption("REPAIR");
        page.getByLabel("Priority").selectOption("HIGH");
        page.getByLabel("Description").fill("Synthetic brake fault");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create ticket")).click();

        assertThat(page.getByText(Pattern.compile("Ticket #\\d+ created\\."))).isVisible();
        assertThat(row).containsText("Maintenance");
        Assertions.assertThat(jdbc.sql("""
                SELECT count(*) FROM maintenance_tickets
                WHERE scooter_id = :scooterId AND description = 'Synthetic brake fault'
                """).param("scooterId", scooter).query(Long.class).single())
                .as("The operator form persists the maintenance ticket").isEqualTo(1L);
    }

    @Test
    @Tag("PT-39")
    void operatorAssignsAndReassignsOpenTicketOnlyToTechnicians(Page page) {
        Long scooter = addScooterAtMainGate();
        addUserAccount("pt39-operator@e2e.valdren.example", Role.OPERATOR, "Synthetic Operator");
        Long firstTechnician = addUserAccount(
                "pt39-technician-a@e2e.valdren.example", Role.TECHNICIAN, "Synthetic Technician A");
        Long secondTechnician = addUserAccount(
                "pt39-technician-b@e2e.valdren.example", Role.TECHNICIAN, "Synthetic Technician B");
        Locator row = openFleet(page, scooter);

        page.getByLabel("Scooter").selectOption(scooter.toString());
        page.getByLabel("Ticket type").selectOption("REPAIR");
        page.getByLabel("Priority").selectOption("HIGH");
        page.getByLabel("Description").fill("Synthetic brake fault");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create ticket")).click();

        assertThat(page.getByText(Pattern.compile("Ticket #\\d+ created\\."))).isVisible();
        Long ticketId = jdbc.sql("""
                SELECT id FROM maintenance_tickets WHERE scooter_id = :scooterId
                """).param("scooterId", scooter).query(Long.class).single();
        Locator technician = page.getByLabel("Technician for ticket #" + ticketId);
        Assertions.assertThat(technician.locator("option").allInnerTexts())
                .contains("Synthetic Technician A", "Synthetic Technician B")
                .doesNotContain("Synthetic Operator");

        technician.selectOption(firstTechnician.toString());
        page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Assign ticket #" + ticketId)).click();
        assertThat(page.locator(".maintenance-ticket-assignment"))
                .containsText("Assigned to Synthetic Technician A");

        technician.selectOption(secondTechnician.toString());
        page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Assign ticket #" + ticketId)).click();
        assertThat(page.locator(".maintenance-ticket-assignment"))
                .containsText("Assigned to Synthetic Technician B");
        Assertions.assertThat(jdbc.sql("""
                SELECT assigned_technician_id FROM maintenance_tickets WHERE id = :ticketId
                """).param("ticketId", ticketId).query(Long.class).single())
                .as("An open ticket can be reassigned to another technician")
                .isEqualTo(secondTechnician);
        assertThat(row).containsText("Maintenance");
    }

    @Test
    @Tag("PT-39")
    void operatorSeesBackendDetailWhenTicketAssignmentFails(Page page) {
        Long scooter = addScooterAtMainGate();
        Long technicianId = addUserAccount("pt39-error-technician@e2e.valdren.example", Role.TECHNICIAN);
        openFleet(page, scooter);

        page.getByLabel("Scooter").selectOption(scooter.toString());
        page.getByLabel("Description").fill("Synthetic maintenance issue");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create ticket")).click();

        assertThat(page.getByText(Pattern.compile("Ticket #\\d+ created\\."))).isVisible();
        Long ticketId = jdbc.sql("""
                SELECT id FROM maintenance_tickets WHERE scooter_id = :scooterId
                """).param("scooterId", scooter).query(Long.class).single();
        page.route("**/api/maintenance-tickets/*/assignee", route -> route.fulfill(
                new Route.FulfillOptions()
                        .setStatus(409)
                        .setContentType("application/json")
                        .setBody("{\"detail\":\"Synthetic assignment rejected by backend\"}")));

        page.getByLabel("Technician for ticket #" + ticketId).selectOption(technicianId.toString());
        page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Assign ticket #" + ticketId)).click();

        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Synthetic assignment rejected by backend");
    }

    @Test
    @Tag("PT-40")
    void technicianQueueShowsTicketDetailsInDeadlineOrderAndStartsTicket(Page page) {
        Long technicianId = addUserAccount("pt40-technician@e2e.valdren.example", Role.TECHNICIAN);
        Long otherTechnicianId = addUserAccount("pt40-other-technician@e2e.valdren.example", Role.TECHNICIAN);
        Long earlierScooter = addScooter("Standard", 1, "MAINTENANCE");
        Long laterScooter = addScooter("Cargo", 3, "MAINTENANCE");
        Long otherScooter = addScooter("Patrol", 4, "MAINTENANCE");
        Long earlierTicket = addAssignedTicket(earlierScooter, "Synthetic earlier ticket",
                "2026-12-09T10:00:00Z", "2026-12-09T14:00:00Z", technicianId);
        addAssignedTicket(laterScooter, "Synthetic later ticket",
                "2026-12-09T10:00:00Z", "2026-12-11T10:00:00Z", technicianId);
        addAssignedTicket(otherScooter, "Synthetic other technician ticket",
                "2026-12-09T10:00:00Z", "2026-12-09T12:00:00Z", otherTechnicianId);

        E2eLogin.submit(page, port, "pt40-technician@e2e.valdren.example", E2eLogin.PASSWORD);
        page.getByRole(AriaRole.LINK,
                new Page.GetByRoleOptions().setName("Technician tickets").setExact(true)).click();

        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("My maintenance tickets")))
                .isVisible();
        Locator rows = page.getByRole(AriaRole.ROW);
        assertThat(rows).hasCount(3);
        assertThat(rows.nth(0)).containsText("Scooter");
        assertThat(rows.nth(0)).containsText("Hub");
        assertThat(rows.nth(0)).containsText("Type");
        assertThat(rows.nth(0)).containsText("Priority");
        assertThat(rows.nth(0)).containsText("SLA deadline");
        assertThat(rows.nth(1)).containsText("#" + earlierScooter + " · Standard");
        assertThat(rows.nth(1)).containsText("Main Gate");
        assertThat(rows.nth(1)).containsText("Synthetic earlier ticket");
        assertThat(rows.nth(2)).containsText("#" + laterScooter + " · Cargo");
        assertThat(page.getByText("Synthetic other technician ticket")).not().isVisible();

        page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Start ticket #" + earlierTicket)).click();

        assertThat(rows.nth(1)).containsText("IN PROGRESS");
        assertThat(page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Start ticket #" + earlierTicket))).not().isVisible();
    }

    @Test
    @Tag("PT-41")
    void technicianClosesTicketWithNoteAndItLeavesTheQueue(Page page) {
        page.route("**/api/maintenance-tickets/assigned", route -> route.fulfill(
                new Route.FulfillOptions()
                        .setStatus(200)
                        .setContentType("application/json")
                        .setBody("""
                                [{"id":11,"scooterId":7,"scooterType":"Standard","hubName":"Main Gate",
                                  "type":"REPAIR","priority":"HIGH","slaDeadline":"2026-12-03T14:00:00Z",
                                  "status":"IN_PROGRESS","description":"Synthetic brake issue",
                                  "assignedTechnicianId":31}]
                                """)));
        page.route("**/api/maintenance-tickets/11/close", route -> route.fulfill(
                new Route.FulfillOptions()
                        .setStatus(200)
                        .setContentType("application/json")
                        .setBody("""
                                {"id":11,"scooterId":7,"type":"REPAIR","description":"Synthetic brake issue",
                                 "priority":"HIGH","createdAt":"2026-12-03T10:00:00Z",
                                 "slaDeadline":"2026-12-03T14:00:00Z","status":"CLOSED",
                                 "assignedTechnicianId":31,"faultRelated":false,
                                 "closeNote":"Synthetic repair complete",
                                 "closedAt":"2026-12-03T11:00:00Z","closedLate":false}
                                """)));

        E2eLogin.as(page, port, Role.TECHNICIAN, users, passwords);
        page.getByRole(AriaRole.LINK,
                new Page.GetByRoleOptions().setName("Technician tickets").setExact(true)).click();
        Locator ticketRow = page.getByRole(AriaRole.ROW).filter(
                new Locator.FilterOptions().setHasText("#7 · Standard"));
        assertThat(ticketRow).containsText("Synthetic brake issue");
        page.getByLabel("Close note for ticket #11").fill("Synthetic repair complete");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Close ticket #11")).click();

        assertThat(ticketRow).not().isVisible();
        assertThat(page.getByRole(AriaRole.STATUS)).containsText("Ticket #11 closed");
    }

    @Test
    @Tag("PT-38")
    void operatorSeesBackendDetailWhenTicketCreationFails(Page page) {
        Long scooter = addScooterAtMainGate();
        openFleet(page, scooter);
        page.route("**/api/maintenance-tickets", route -> route.fulfill(
                new Route.FulfillOptions()
                        .setStatus(409)
                        .setContentType("application/json")
                        .setBody("{\"detail\":\"Synthetic request rejected by backend\"}")));

        page.getByLabel("Scooter").selectOption(scooter.toString());
        page.getByLabel("Description").fill("Synthetic maintenance request");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create ticket")).click();

        assertThat(page.getByRole(AriaRole.ALERT))
                .hasText("Synthetic request rejected by backend");
    }

    @Test
    @Tag("PT-36")
    void faultShowsToTheOperatorWithoutReloadingThePage(Page page) {
        Long scooter = addScooterAtMainGate();
        telemetry.record(reading(scooter, Instant.now(), 80, PositionStatus.AT_HUB, 40.612, -8.7175));
        Locator row = openFleet(page, scooter);
        assertThat(row).containsText("Available");

        page.evaluate("() => { window.sameDocument = true }");
        telemetry.record(faulty(reading(scooter, Instant.now().plusSeconds(1), 80, PositionStatus.AT_HUB, 40.612, -8.7175)));

        assertThat(row).containsText("Maintenance");
        assertThat(row).containsText("Fault");
        assertThat(page.getByText("1 fault", new Page.GetByTextOptions().setExact(true))).isVisible();
        Assertions.assertThat(page.evaluate("() => window.sameDocument")).as("Page was not reloaded").isEqualTo(true);
    }

    @Test
    @Tag("PT-36")
    void listShowsTypeAndHubOfEveryScooter(Page page) {
        Long scooter = addScooter("Cargo", 3, "AVAILABLE");
        Locator row = openFleet(page, scooter);
        assertThat(row).containsText("Cargo");
        assertThat(row).containsText("Warehouse");
    }

    @Test
    @Tag("PT-36")
    void hubCardsCountScootersPerHubAndState(Page page) {
        addScooter("Standard", 1, "AVAILABLE");
        addScooter("Standard", 1, "AVAILABLE");
        addScooter("Cargo", 1, "MAINTENANCE");
        addScooter("Patrol", 3, "AVAILABLE");
        openFleetPage(page);
        assertThat(hubCard(page, "Main Gate")).containsText("3");
        assertThat(hubCard(page, "Main Gate")).containsText("2 available · 1 maintenance");
        assertThat(hubCard(page, "Warehouse")).containsText("1 available");
        assertThat(hubCard(page, "Security Post")).containsText("No scooters");
    }

    @Test
    @Tag("PT-36")
    void clickingAHubShowsOnlyItsScootersAndClickingAgainShowsAll(Page page) {
        Long atMainGate = addScooter("Standard", 1, "AVAILABLE");
        Long atWarehouse = addScooter("Cargo", 3, "AVAILABLE");
        openFleetPage(page);
        Locator warehouse = hubCard(page, "Warehouse");

        warehouse.click();
        assertThat(warehouse).hasAttribute("aria-pressed", "true");
        assertThat(scooterRow(page, atWarehouse)).isVisible();
        assertThat(scooterRow(page, atMainGate)).not().isVisible();

        warehouse.click();
        assertThat(scooterRow(page, atMainGate)).isVisible();
        assertThat(scooterRow(page, atWarehouse)).isVisible();
    }

    @Test
    @Tag("PT-36")
    void hubCountsFollowAScooterArrivingAtAnotherHub(Page page) {
        Long scooter = addScooter("Standard", 1, "AVAILABLE");
        openFleetPage(page);
        assertThat(hubCard(page, "Warehouse")).containsText("No scooters");

        telemetry.record(new TelemetryReading(scooter, Instant.now(), 70, true, 0, 3L, 40.601, -8.714,
                PositionStatus.AT_HUB, false));

        assertThat(hubCard(page, "Warehouse")).containsText("1 available");
        assertThat(hubCard(page, "Main Gate")).containsText("No scooters");
        assertThat(scooterRow(page, scooter)).containsText("Warehouse");
    }

    @Test
    @Tag("PT-36")
    void scooterBelowTheMinimumBatteryIsMarkedLow(Page page) {
        Long low = addScooterAtMainGate();
        Long atMinimum = addScooterAtMainGate();
        telemetry.record(reading(low, Instant.now(), 9, PositionStatus.AT_HUB, 40.612, -8.7175));
        telemetry.record(reading(atMinimum, Instant.now(), 10, PositionStatus.AT_HUB, 40.612, -8.7175));
        openFleetPage(page);
        assertThat(scooterRow(page, low).getByText("Low", new Locator.GetByTextOptions().setExact(true))).isVisible();
        assertThat(scooterRow(page, atMinimum).getByText("Low", new Locator.GetByTextOptions().setExact(true)))
                .not().isVisible();
    }

    @Test
    @Tag("PT-426")
    void mapViewShowsTheFourHubs(Page page) {
        openFleetMap(page);
        for (String hub : new String[] {"Main Gate", "Production Hall", "Warehouse", "Security Post"}) {
            assertThat(mapHub(page, hub)).isVisible();
        }
    }

    @Test
    @Tag("PT-426")
    void scooterOnTheMoveIsADotThatMovesAndTurnsRedOnFault(Page page) {
        Long moving = addScooterAtMainGate();
        Long parked = addScooterAtMainGate();
        telemetry.record(reading(moving, Instant.now(), 70, PositionStatus.MOVING, 40.6090, -8.7170));
        telemetry.record(reading(parked, Instant.now(), 70, PositionStatus.AT_HUB, 40.6108, -8.7175));
        openFleetMap(page);
        Locator dots = siteMap(page).locator(".map-scooter");
        assertThat(dots).hasCount(1);
        String before = dots.getAttribute("d");

        telemetry.record(reading(moving, Instant.now().plusSeconds(1), 69, PositionStatus.MOVING, 40.6070, -8.7170));
        assertThat(dots).not().hasAttribute("d", before);
        dots.hover();
        assertThat(page.locator(".leaflet-tooltip")).hasText("#" + moving + " · 69% · On the move");

        telemetry.record(faulty(reading(moving, Instant.now().plusSeconds(2), 69, PositionStatus.MOVING, 40.6070, -8.7170)));
        assertThat(siteMap(page).locator(".map-scooter--alert")).hasCount(1);
    }

    @Test
    @Tag("PT-426")
    void scooterLeavingAHubIsNoLongerCountedOnItsBadge(Page page) {
        Long leaving = addScooterAtMainGate();
        addScooterAtMainGate();
        telemetry.record(reading(leaving, Instant.now(), 70, PositionStatus.AT_HUB, 40.6108, -8.7175));
        openFleetMap(page);
        assertThat(mapHub(page, "Main Gate")).hasAttribute("title", "Main Gate, 2 scooters");

        telemetry.record(reading(leaving, Instant.now().plusSeconds(1), 70, PositionStatus.MOVING, 40.6090, -8.7170));
        assertThat(mapHub(page, "Main Gate")).hasAttribute("title", "Main Gate, 1 scooter");
        assertThat(siteMap(page).locator(".map-scooter")).hasCount(1);
    }

    @Test
    @Tag("PT-426")
    void clickingAHubOnTheMapShowsOnlyItsScooters(Page page) {
        Long atMainGate = addScooter("Standard", 1, "AVAILABLE");
        Long atWarehouse = addScooter("Cargo", 3, "AVAILABLE");
        openFleetMap(page);

        mapHub(page, "Warehouse").click();
        assertThat(scooterRow(page, atWarehouse)).isVisible();
        assertThat(scooterRow(page, atMainGate)).not().isVisible();

        mapHub(page, "Warehouse").click();
        assertThat(scooterRow(page, atMainGate)).isVisible();
    }

    private void openFleetMap(Page page) {
        openFleetPage(page);
        page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Fleet view"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Map").setExact(true))
                .click();
    }

    private Locator siteMap(Page page) {
        return page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Valdren Works site map"));
    }

    private Locator mapHub(Page page, String hub) {
        return siteMap(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(hub));
    }

    private void openFleetPage(Page page) {
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();
        assertThat(page.getByText("Live", new Page.GetByTextOptions().setExact(true))).isVisible();
    }

    private Locator hubCard(Page page, String hub) {
        return page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Filter by hub"))
                .getByRole(AriaRole.BUTTON).filter(new Locator.FilterOptions().setHasText(hub));
    }

    private Locator scooterRow(Page page, Long scooter) {
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHas(
                page.getByRole(AriaRole.ROWHEADER, new Page.GetByRoleOptions().setName("#" + scooter).setExact(true))));
    }

    private Long addScooter(String type, long hubId, String status) {
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES (?, ?, ?)").params(type, hubId, status).update();
        return jdbc.sql("SELECT max(id) FROM scooters").query(Long.class).single();
    }

    private Long addUserAccount(String email, Role role) {
        return addUserAccount(email, role, "E2E " + role.name().toLowerCase(java.util.Locale.ROOT));
    }

    private Long addUserAccount(String email, Role role, String name) {
        E2eLogin.account(users, passwords, email, name, role, null);
        return users.findByEmail(email).orElseThrow().getId();
    }

    private Long addAssignedTicket(Long scooterId, String description, String createdAt, String deadline,
            Long technicianId) {
        jdbc.sql("""
                INSERT INTO maintenance_tickets
                    (scooter_id, ticket_type, description, priority, created_at, sla_deadline,
                     assigned_technician_id, status)
                VALUES (:scooterId, 'REPAIR', :description, 'HIGH',
                        CAST(:createdAt AS TIMESTAMP WITH TIME ZONE),
                        CAST(:deadline AS TIMESTAMP WITH TIME ZONE), :technicianId, 'OPEN')
                """)
                .param("scooterId", scooterId)
                .param("description", description)
                .param("createdAt", createdAt)
                .param("deadline", deadline)
                .param("technicianId", technicianId)
                .update();
        return jdbc.sql("SELECT id FROM maintenance_tickets WHERE description = :description")
                .param("description", description)
                .query(Long.class).single();
    }

    private Locator openFleet(Page page, Long scooter) {
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();
        assertThat(page.getByText("Live", new Page.GetByTextOptions().setExact(true))).isVisible();
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText("#" + scooter));
    }

    private Long addScooterAtMainGate() {
        return addScooter("Standard", 1, "AVAILABLE");
    }

    private static TelemetryReading faulty(TelemetryReading reading) {
        return new TelemetryReading(reading.scooterId(), reading.timestamp(), reading.battery(), reading.locked(),
                reading.speedKmh(), reading.hubId(), reading.lat(), reading.lon(), reading.status(), true);
    }

    private static TelemetryReading reading(Long scooter, Instant at, int battery, PositionStatus status,
            double lat, double lon) {
        return new TelemetryReading(scooter, at, battery, status == PositionStatus.AT_HUB,
                status == PositionStatus.MOVING ? 15 : 0, status == PositionStatus.AT_HUB ? 1L : null,
                lat, lon, status, false);
    }
}
