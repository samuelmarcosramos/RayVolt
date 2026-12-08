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
@Tag("PT-41")
class TicketClosingIT {

    private static final Path FRONTEND_BUILD = Path.of("../frontend/dist/index.html");
    private static final String TECHNICIAN = "pt41-technician@e2e.valdren.example";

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
        jdbc.sql("DELETE FROM users WHERE email LIKE 'pt41-%@e2e.valdren.example'").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Test
    void technicianClosesTicketWithNoteAndTheScooterIsAvailableAgain(Page page) {
        E2eLogin.account(users, passwords, TECHNICIAN, Role.TECHNICIAN, null);
        Long technicianId = users.findByEmail(TECHNICIAN).orElseThrow().getId();
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES ('Standard', 1, 'MAINTENANCE')").update();
        Long scooter = jdbc.sql("SELECT max(id) FROM scooters").query(Long.class).single();
        jdbc.sql("""
                INSERT INTO maintenance_tickets
                    (scooter_id, ticket_type, description, priority, created_at, sla_deadline,
                     assigned_technician_id, status)
                VALUES (:scooterId, 'REPAIR', 'Synthetic brake issue', 'LOW', CURRENT_TIMESTAMP,
                        DATEADD('DAY', 3, CURRENT_TIMESTAMP), :technicianId, 'IN_PROGRESS')
                """).param("scooterId", scooter).param("technicianId", technicianId).update();
        Long ticket = jdbc.sql("SELECT id FROM maintenance_tickets WHERE scooter_id = :scooterId")
                .param("scooterId", scooter).query(Long.class).single();
        Instant before = Instant.now();

        E2eLogin.submit(page, port, TECHNICIAN, E2eLogin.PASSWORD);
        Locator row = page.getByRole(AriaRole.ROW).filter(
                new Locator.FilterOptions().setHasText("#" + scooter + " · Standard"));
        assertThat(row).containsText("Synthetic brake issue");
        page.getByLabel("Close note for ticket #" + ticket).fill("Synthetic brake pads replaced");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Close ticket #" + ticket)).click();

        assertThat(page.getByRole(AriaRole.STATUS)).containsText("Ticket #" + ticket + " closed at");
        assertThat(row).not().isVisible();
        Assertions.assertThat(column("status", ticket, String.class)).isEqualTo("CLOSED");
        Assertions.assertThat(column("close_note", ticket, String.class)).isEqualTo("Synthetic brake pads replaced");
        Assertions.assertThat(column("closed_late", ticket, Boolean.class)).isFalse();
        Assertions.assertThat(column("closed_at", ticket, Instant.class)).isAfterOrEqualTo(before.minusSeconds(1));
        Assertions.assertThat(jdbc.sql("SELECT status FROM scooters WHERE id = :id")
                .param("id", scooter).query(String.class).single()).isEqualTo("AVAILABLE");
    }

    private <T> T column(String name, Long ticket, Class<T> type) {
        return jdbc.sql("SELECT " + name + " FROM maintenance_tickets WHERE id = :id")
                .param("id", ticket).query(type).single();
    }
}
