package com.rayvolt.backend.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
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
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-40")
class TechnicianQueueIT {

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
        jdbc.sql("DELETE FROM users WHERE email LIKE 'pt40-%@e2e.valdren.example'").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Test
    void technicianQueueShowsTicketDetailsInDeadlineOrderAndStartsTicket(Page page) {
        Long technicianId = addTechnician("pt40-technician@e2e.valdren.example");
        Long otherTechnicianId = addTechnician("pt40-other-technician@e2e.valdren.example");
        Long earlierScooter = addScooter("Standard", 1);
        Long laterScooter = addScooter("Cargo", 3);
        Long otherScooter = addScooter("Patrol", 4);
        Long earlierTicket = addAssignedTicket(earlierScooter, "Synthetic earlier ticket",
                "2026-12-09T14:00:00Z", technicianId);
        addAssignedTicket(laterScooter, "Synthetic later ticket", "2026-12-11T10:00:00Z", technicianId);
        addAssignedTicket(otherScooter, "Synthetic other technician ticket",
                "2026-12-09T12:00:00Z", otherTechnicianId);

        E2eLogin.submit(page, port, "pt40-technician@e2e.valdren.example", E2eLogin.PASSWORD);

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
        Assertions.assertThat(jdbc.sql("SELECT status FROM maintenance_tickets WHERE id = :id")
                .param("id", earlierTicket).query(String.class).single()).isEqualTo("IN_PROGRESS");
    }

    private Long addTechnician(String email) {
        E2eLogin.account(users, passwords, email, Role.TECHNICIAN, null);
        return users.findByEmail(email).orElseThrow().getId();
    }

    private Long addScooter(String type, long hubId) {
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES (?, ?, 'MAINTENANCE')")
                .params(type, hubId).update();
        return jdbc.sql("SELECT max(id) FROM scooters").query(Long.class).single();
    }

    private Long addAssignedTicket(Long scooterId, String description, String deadline, Long technicianId) {
        jdbc.sql("""
                INSERT INTO maintenance_tickets
                    (scooter_id, ticket_type, description, priority, created_at, sla_deadline,
                     assigned_technician_id, status)
                VALUES (:scooterId, 'REPAIR', :description, 'HIGH',
                        CAST('2026-12-09T10:00:00Z' AS TIMESTAMP WITH TIME ZONE),
                        CAST(:deadline AS TIMESTAMP WITH TIME ZONE), :technicianId, 'OPEN')
                """)
                .param("scooterId", scooterId)
                .param("description", description)
                .param("deadline", deadline)
                .param("technicianId", technicianId)
                .update();
        return jdbc.sql("SELECT id FROM maintenance_tickets WHERE description = :description")
                .param("description", description).query(Long.class).single();
    }
}
