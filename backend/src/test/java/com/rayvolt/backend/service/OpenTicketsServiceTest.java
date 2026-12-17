package com.rayvolt.backend.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.repository.HubRepository;
import com.rayvolt.backend.repository.MaintenanceTicketRepository;
import com.rayvolt.backend.repository.ScooterRepository;
import com.rayvolt.backend.repository.ScooterStateRepository;
import com.rayvolt.backend.repository.TripRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("PT-43")
class OpenTicketsServiceTest {
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
    private final MaintenanceTicketRepository tickets = mock(MaintenanceTicketRepository.class);
    private final MaintenanceTicketService service = new MaintenanceTicketService(
            tickets, mock(UserAccountRepository.class), mock(ScooterRepository.class), mock(HubRepository.class),
            mock(ScooterStateRepository.class), mock(BookingService.class), mock(FleetService.class),
            mock(SseService.class), mock(CommandService.class), mock(TripRepository.class), mock(PaymentGateway.class),
            Clock.fixed(NOW, ZoneOffset.UTC), new BusinessEvents(meters));

    @Test
    void operatorListLeavesOutOnlyClosedTickets() {
        MaintenanceTicket open = ticket(11L);
        MaintenanceTicket inProgress = ticket(12L);
        inProgress.startWork();
        when(tickets.findByStatusNotOrderBySlaDeadlineAsc(MaintenanceTicketStatus.CLOSED))
                .thenReturn(List.of(inProgress, open));

        assertThat(service.openTickets())
                .as("Open tickets for the operator are OPEN and IN_PROGRESS, in the repository's deadline order")
                .containsExactly(inProgress, open);
        verify(tickets).findByStatusNotOrderBySlaDeadlineAsc(MaintenanceTicketStatus.CLOSED);
    }

    private static MaintenanceTicket ticket(Long id) {
        return new MaintenanceTicket(id, 7L, MaintenanceTicketType.REPAIR, "Synthetic brake fault",
                MaintenanceTicketPriority.HIGH, NOW.minusSeconds(3600));
    }
}
