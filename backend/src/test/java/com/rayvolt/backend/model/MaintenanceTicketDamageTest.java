package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.ConflictException;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("PT-59")
class MaintenanceTicketDamageTest {
    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private static MaintenanceTicket ticket() {
        return new MaintenanceTicket(11L, 7L, MaintenanceTicketType.REPAIR, "Front brake does not work",
                MaintenanceTicketPriority.MEDIUM, NOW);
    }

    private static MaintenanceTicket damageReport() {
        MaintenanceTicket ticket = ticket();
        ticket.reportedFromTrip(21L);
        return ticket;
    }

    @Test
    void ticketFromADamageReportKeepsItsTripAndWaitsForTheTechnician() {
        MaintenanceTicket ticket = damageReport();
        assertThat(ticket.getTripId()).isEqualTo(21L);
        assertThat(ticket.getDamageStatus()).isEqualTo(DamageStatus.PENDING);
    }

    @Test
    void operatorTicketHasNoTripAndNoDamageToDecide() {
        MaintenanceTicket ticket = ticket();
        assertThat(ticket.getTripId()).isNull();
        assertThat(ticket.getDamageStatus()).isNull();
        assertThatThrownBy(() -> ticket.decideDamage(true)).isInstanceOf(ConflictException.class)
                .hasMessage("Only a ticket from a rider's damage report can charge for damage");
    }

    @Test
    void technicianConfirmsOrRejectsTheDamage() {
        MaintenanceTicket confirmed = damageReport();
        confirmed.decideDamage(true);
        assertThat(confirmed.getDamageStatus()).isEqualTo(DamageStatus.CONFIRMED);

        MaintenanceTicket rejected = damageReport();
        rejected.decideDamage(false);
        assertThat(rejected.getDamageStatus()).isEqualTo(DamageStatus.REJECTED);
    }

    @Test
    void damageIsDecidedOnlyOnce() {
        MaintenanceTicket ticket = damageReport();
        ticket.decideDamage(false);
        assertThatThrownBy(() -> ticket.decideDamage(true)).isInstanceOf(ConflictException.class);
        assertThat(ticket.getDamageStatus()).isEqualTo(DamageStatus.REJECTED);
    }

    @Test
    void ticketCannotCloseWhileTheDamageIsUndecided() {
        MaintenanceTicket ticket = damageReport();
        ticket.startWork();
        assertThatThrownBy(() -> ticket.close("Brake pads replaced", NOW.plusSeconds(60)))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Confirm or reject the reported damage before closing the ticket");

        ticket.decideDamage(true);
        ticket.close("Brake pads replaced", NOW.plusSeconds(60));
        assertThat(ticket.getStatus()).isEqualTo(MaintenanceTicketStatus.CLOSED);
    }
}
