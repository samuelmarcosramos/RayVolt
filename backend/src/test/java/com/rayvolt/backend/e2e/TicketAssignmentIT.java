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
@Tag("PT-39") @Tag("PT-84")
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
        addUserAccount("pt39-technician-a@e2e.valdren.example", Role.TECHNICIAN, "Synthetic Technician A");
        Long secondTechnician = addUserAccount(
                "pt39-technician-b@e2e.valdren.example", Role.TECHNICIAN, "Synthetic Technician B");
        Locator row = openFleet(page, scooter);
        showView(page, "Tickets");

        Long ticketId = createTicket(page, scooter, "Synthetic brake fault");
        Locator card = ticketCard(page, ticketId);
        assertThat(technicianOf(card)).hasText("Not assigned");
        String dropdown = "Technician for ticket #" + ticketId;
        E2eSelect.dropdown(page, dropdown).click();
        Assertions.assertThat(page.getByRole(AriaRole.OPTION).allInnerTexts())
                .contains("Synthetic Technician A", "Synthetic Technician B")
                .doesNotContain("Synthetic Operator");
        page.getByRole(AriaRole.OPTION, new Page.GetByRoleOptions().setName("Synthetic Technician A")).click();
        assign(page, ticketId);
        assertThat(technicianOf(card)).hasText("Synthetic Technician A");

        E2eSelect.choose(page, dropdown, "Synthetic Technician B");
        assign(page, ticketId);
        assertThat(technicianOf(card)).hasText("Synthetic Technician B");
        Assertions.assertThat(jdbc.sql("""
                SELECT assigned_technician_id FROM maintenance_tickets WHERE id = :ticketId
                """).param("ticketId", ticketId).query(Long.class).single())
                .as("An open ticket can be reassigned to another technician")
                .isEqualTo(secondTechnician);

        showView(page, "Dashboard");
        assertThat(row).containsText("Maintenance");
    }

    @Test
    void operatorSeesBackendDetailWhenTicketAssignmentFails(Page page) {
        Long scooter = addScooterAtMainGate();
        addUserAccount("pt39-error-technician@e2e.valdren.example", Role.TECHNICIAN, "Synthetic Technician Error");
        openFleet(page, scooter);
        showView(page, "Tickets");
        Long ticketId = createTicket(page, scooter, "Synthetic maintenance issue");
        page.route("**/api/maintenance-tickets/*/assignee", route -> route.fulfill(
                new Route.FulfillOptions()
                        .setStatus(409)
                        .setContentType("application/json")
                        .setBody("{\"detail\":\"Synthetic assignment rejected by backend\"}")));

        E2eSelect.choose(page, "Technician for ticket #" + ticketId, "Synthetic Technician Error");
        assign(page, ticketId);

        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Synthetic assignment rejected by backend");
    }

    @Test
    void technicianHasNoTicketsViewOnTheFleetPage(Page page) {
        E2eLogin.as(page, port, Role.TECHNICIAN, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();

        Locator views = page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Fleet view"));
        assertThat(views.getByRole(AriaRole.BUTTON)).hasText(new String[] {"Dashboard", "Map"});
        assertThat(page.getByRole(AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("Create maintenance ticket"))).not().isVisible();
        assertThat(page.getByRole(AriaRole.ALERT)).not().isVisible();
    }

    private Long createTicket(Page page, Long scooter, String description) {
        E2eSelect.choose(page, "Scooter", "#" + scooter + " ·");
        page.getByLabel("Description").fill(description);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create ticket")).click();
        assertThat(page.getByText(Pattern.compile("Ticket #\\d+ created\\."))).isVisible();
        return ticketOf(scooter);
    }

    private Locator ticketCard(Page page, Long ticketId) {
        return page.getByRole(AriaRole.ARTICLE, new Page.GetByRoleOptions().setName("Ticket #" + ticketId + " · Repair"));
    }

    private Locator technicianOf(Locator card) {
        return card.locator("dt:text-is('Technician') + dd");
    }

    private void assign(Page page, Long ticketId) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Assign ticket #" + ticketId)).click();
    }

    private void showView(Page page, String view) {
        page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Fleet view"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(view).setExact(true))
                .click();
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
