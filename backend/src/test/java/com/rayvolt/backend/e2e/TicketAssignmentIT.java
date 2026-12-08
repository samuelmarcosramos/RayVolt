package com.rayvolt.backend.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import java.nio.file.Path;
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
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-39")
class TicketAssignmentIT {

    private static final Path FRONTEND_BUILD = Path.of("../frontend/dist/index.html");

    @LocalServerPort private int port;
    @Autowired private UserAccountRepository users;
    @Autowired private PasswordEncoder passwords;
    @Autowired private JdbcClient jdbc;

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
        jdbc.sql("DELETE FROM users WHERE email LIKE 'pt39-%@e2e.valdren.example'").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Test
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
        Long ticketId = ticketOf(scooter);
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
    void operatorSeesBackendDetailWhenTicketAssignmentFails(Page page) {
        Long scooter = addScooterAtMainGate();
        Long technicianId = addUserAccount("pt39-error-technician@e2e.valdren.example", Role.TECHNICIAN,
                "Synthetic Technician");
        openFleet(page, scooter);

        page.getByLabel("Scooter").selectOption(scooter.toString());
        page.getByLabel("Description").fill("Synthetic maintenance issue");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create ticket")).click();

        assertThat(page.getByText(Pattern.compile("Ticket #\\d+ created\\."))).isVisible();
        Long ticketId = ticketOf(scooter);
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
    void technicianDoesNotSeeTheAssignmentPanelOnTheFleetPage(Page page) {
        E2eLogin.as(page, port, Role.TECHNICIAN, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();

        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Fleet").setExact(true)))
                .isVisible();
        assertThat(page.getByRole(AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("Open maintenance tickets"))).not().isVisible();
        assertThat(page.getByRole(AriaRole.ALERT)).not().isVisible();
    }

    private Long addScooterAtMainGate() {
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES ('Standard', 1, 'AVAILABLE')").update();
        return jdbc.sql("SELECT max(id) FROM scooters").query(Long.class).single();
    }

    private Long addUserAccount(String email, Role role, String name) {
        E2eLogin.account(users, passwords, email, name, role, null);
        return users.findByEmail(email).orElseThrow().getId();
    }

    private Long ticketOf(Long scooter) {
        return jdbc.sql("SELECT id FROM maintenance_tickets WHERE scooter_id = :scooterId")
                .param("scooterId", scooter).query(Long.class).single();
    }

    private Locator openFleet(Page page, Long scooter) {
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();
        assertThat(page.getByText("Live", new Page.GetByTextOptions().setExact(true))).isVisible();
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText("#" + scooter));
    }
}
