package com.rayvolt.backend.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import com.rayvolt.backend.model.MaintenanceTicketType;
import java.time.Instant;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Tag("PT-43")
class PostgresOpenTicketsRepositoryIT {
    private static final Instant CREATED = Instant.parse("2026-12-08T10:00:00Z");
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");
    static { POSTGRES.start(); }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired private MaintenanceTicketRepository tickets;
    @Autowired private JdbcClient jdbc;

    @BeforeEach
    void clean() {
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooter_state").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Test
    void notClosedTicketsComeBackOrderedByDeadlineWithoutClosedOnes() {
        Long lowOpen = tickets.save(ticket(MaintenanceTicketPriority.LOW, CREATED)).getId();
        Long highInProgress = tickets.save(started(ticket(MaintenanceTicketPriority.HIGH, CREATED))).getId();
        Long mediumOpen = tickets.save(ticket(MaintenanceTicketPriority.MEDIUM, CREATED)).getId();
        MaintenanceTicket closed = started(ticket(MaintenanceTicketPriority.HIGH, CREATED.minusSeconds(3600)));
        closed.close("Synthetic repair done", CREATED);
        tickets.save(closed);

        assertThat(tickets.findByStatusNotOrderBySlaDeadlineAsc(MaintenanceTicketStatus.CLOSED))
                .as("OPEN and IN_PROGRESS tickets, earliest SLA deadline first, CLOSED left out")
                .extracting(MaintenanceTicket::getId)
                .containsExactly(highInProgress, mediumOpen, lowOpen);
    }

    @Test
    void lateInProgressTicketComesBeforeAnOpenTicketDueLater() {
        Long dueLater = tickets.save(ticket(MaintenanceTicketPriority.HIGH, CREATED)).getId();
        Long late = tickets.save(started(ticket(MaintenanceTicketPriority.HIGH, CREATED.minusSeconds(5 * 3600))))
                .getId();

        assertThat(tickets.findByStatusNotOrderBySlaDeadlineAsc(MaintenanceTicketStatus.CLOSED))
                .extracting(MaintenanceTicket::getId, MaintenanceTicket::getStatus)
                .containsExactly(
                        tuple(late, MaintenanceTicketStatus.IN_PROGRESS),
                        tuple(dueLater, MaintenanceTicketStatus.OPEN));
    }

    private MaintenanceTicket ticket(MaintenanceTicketPriority priority, Instant createdAt) {
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES ('Standard', 1, 'MAINTENANCE')").update();
        Long scooter = jdbc.sql("SELECT max(id) FROM scooters").query(Long.class).single();
        return new MaintenanceTicket(null, scooter, MaintenanceTicketType.REPAIR, "Synthetic fault", priority, createdAt);
    }

    private static MaintenanceTicket started(MaintenanceTicket ticket) {
        ticket.startWork();
        return ticket;
    }

    @AfterAll
    static void stopDatabase() { POSTGRES.stop(); }
}
