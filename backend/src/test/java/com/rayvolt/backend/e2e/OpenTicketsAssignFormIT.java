package com.rayvolt.backend.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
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
@Tag("PT-43")
class OpenTicketsAssignFormIT {

    private static final Path FRONTEND_BUILD = Path.of("../frontend/dist/index.html");
    private static final String TECHNICIAN = "pt43-assign-technician@e2e.valdren.example";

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
    void emptyTickets() {
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM users WHERE email LIKE 'pt43-assign-%@e2e.valdren.example'").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Test
    void inProgressTicketIsListedWithoutTheAssignForm(Page page) {
        E2eLogin.account(users, passwords, TECHNICIAN, "Synthetic Technician", Role.TECHNICIAN, null);
        Long technician = users.findByEmail(TECHNICIAN).orElseThrow().getId();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Long inProgress = addTicket(now.minusSeconds(3600), "IN_PROGRESS", technician);
        Long open = addTicket(now.plusSeconds(3 * 3600), "OPEN", null);

        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();
        page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Fleet view"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Tickets").setExact(true))
                .click();

        Locator inProgressCard = card(page, inProgress);
        assertThat(inProgressCard).containsText("In progress");
        assertThat(inProgressCard.locator("dt:text-is('Technician') + dd")).hasText("Synthetic Technician");
        assertThat(inProgressCard.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Assign ticket #" + inProgress))).hasCount(0);

        Locator openCard = card(page, open);
        assertThat(openCard).containsText("To start");
        assertThat(openCard.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Assign ticket #" + open))).isVisible();
    }

    private Locator card(Page page, Long ticketId) {
        return page.getByRole(AriaRole.ARTICLE, new Page.GetByRoleOptions().setName("Ticket #" + ticketId + " · Repair"));
    }

    private Long addTicket(Instant deadline, String status, Long technician) {
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES ('Standard', 1, 'MAINTENANCE')").update();
        Long scooter = jdbc.sql("SELECT max(id) FROM scooters").query(Long.class).single();
        jdbc.sql("""
                INSERT INTO maintenance_tickets
                    (scooter_id, ticket_type, description, priority, created_at, sla_deadline, status, assigned_technician_id)
                VALUES (:scooter, 'REPAIR', 'Synthetic fault', 'HIGH', :created, :deadline, :status, :technician)
                """)
                .param("scooter", scooter)
                .param("created", deadline.minusSeconds(4 * 3600).atOffset(ZoneOffset.UTC))
                .param("deadline", deadline.atOffset(ZoneOffset.UTC))
                .param("status", status)
                .param("technician", technician)
                .update();
        return jdbc.sql("SELECT id FROM maintenance_tickets WHERE scooter_id = :scooter")
                .param("scooter", scooter).query(Long.class).single();
    }
}
