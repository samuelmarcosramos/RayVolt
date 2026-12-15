package com.rayvolt.backend.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.model.DamageStatus;
import com.rayvolt.backend.model.Hub;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.HubRepository;
import com.rayvolt.backend.repository.MaintenanceTicketRepository;
import com.rayvolt.backend.repository.ScooterRepository;
import com.rayvolt.backend.repository.ScooterStateRepository;
import com.rayvolt.backend.model.DepositSettlement;
import com.rayvolt.backend.repository.TripRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("PT-59")
class MaintenanceTicketDamageServiceTest {
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final long TECHNICIAN = 31L;
    private final MaintenanceTicketRepository tickets = mock(MaintenanceTicketRepository.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final ScooterRepository scooters = mock(ScooterRepository.class);
    private final HubRepository hubs = mock(HubRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final PaymentGateway payments = mock(PaymentGateway.class);
    private final MaintenanceTicketService service = new MaintenanceTicketService(tickets, users, scooters, hubs,
            states, mock(BookingService.class), mock(FleetService.class), mock(SseService.class),
            mock(CommandService.class), trips, payments, Clock.fixed(NOW, ZoneOffset.UTC), new BusinessEvents(meters));

    @BeforeEach
    void technicianAccount() {
        UserAccount technician = mock(UserAccount.class);
        when(technician.getRole()).thenReturn(Role.TECHNICIAN);
        when(users.findById(TECHNICIAN)).thenReturn(Optional.of(technician));
        when(tickets.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private MaintenanceTicket damageTicket(Long tripId) {
        MaintenanceTicket ticket = new MaintenanceTicket(11L, 7L, MaintenanceTicketType.REPAIR,
                "Front brake does not work", MaintenanceTicketPriority.MEDIUM, NOW);
        if (tripId != null) {
            ticket.reportedFromTrip(tripId);
        }
        ticket.assignToTechnician(TECHNICIAN);
        when(tickets.findByIdForUpdate(11L)).thenReturn(Optional.of(ticket));
        return ticket;
    }

    @Test
    void damageReportOpensAMediumRepairTicketThatKeepsTheTrip() {
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(new Scooter(7L, "Standard", 1L, ScooterStatus.IN_USE)));

        service.createFromDamageReport(21L, 7L, "Front brake does not work");

        ArgumentCaptor<MaintenanceTicket> saved = ArgumentCaptor.forClass(MaintenanceTicket.class);
        verify(tickets).save(saved.capture());
        assertThat(saved.getValue().getTripId()).isEqualTo(21L);
        assertThat(saved.getValue().getDamageStatus()).isEqualTo(DamageStatus.PENDING);
        assertThat(saved.getValue().getType()).isEqualTo(MaintenanceTicketType.REPAIR);
        assertThat(saved.getValue().getPriority()).isEqualTo(MaintenanceTicketPriority.MEDIUM);
    }

    @Test
    void confirmingChargesTheFeeToTheTripTheTicketWasOpenedFrom() {
        MaintenanceTicket ticket = damageTicket(21L);
        Trip trip = mock(Trip.class);
        when(trip.getId()).thenReturn(21L);
        when(trip.getTotalCharge()).thenReturn(new BigDecimal("30.00"));
        when(trips.findByIdForUpdate(21L)).thenReturn(Optional.of(trip));
        DepositSettlement settlement = new DepositSettlement(new BigDecimal("20.00"), new BigDecimal("20.00"), BigDecimal.ZERO);
        when(payments.settle(21L, new BigDecimal("30.00"))).thenReturn(settlement);

        MaintenanceTicket result = service.confirmDamage(11L, TECHNICIAN, new BigDecimal("25.00"));

        assertThat(result.getDamageStatus()).isEqualTo(DamageStatus.CONFIRMED);
        InOrder order = inOrder(trip, payments);
        order.verify(trip).chargeDamage(new BigDecimal("25.00"));
        order.verify(payments).settle(21L, new BigDecimal("30.00"));
        order.verify(trip).settleDeposit(settlement);
        verify(trips).save(trip);
        verify(trips).findByIdForUpdate(21L);
        verifyNoMoreInteractions(trips);
        assertThat(ticket.getDamageStatus()).isEqualTo(DamageStatus.CONFIRMED);
        assertThat(counted("damage_confirmed")).isEqualTo(1);
    }

    @Test
    void rejectingSettlesTheDepositWithoutADamageFee() {
        damageTicket(21L);
        Trip trip = mock(Trip.class);
        when(trip.getId()).thenReturn(21L);
        when(trip.getTotalCharge()).thenReturn(new BigDecimal("5.00"));
        when(trips.findByIdForUpdate(21L)).thenReturn(Optional.of(trip));
        DepositSettlement settlement = new DepositSettlement(new BigDecimal("20.00"), new BigDecimal("5.00"), new BigDecimal("15.00"));
        when(payments.settle(21L, new BigDecimal("5.00"))).thenReturn(settlement);

        MaintenanceTicket result = service.rejectDamage(11L, TECHNICIAN);

        assertThat(result.getDamageStatus()).isEqualTo(DamageStatus.REJECTED);
        verify(trip, never()).chargeDamage(any());
        verify(trip).settleDeposit(settlement);
        verify(trips).save(trip);
        assertThat(counted("damage_confirmed")).isZero();
    }

    @Test
    void operatorTicketCannotCharge() {
        damageTicket(null);

        assertThatThrownBy(() -> service.confirmDamage(11L, TECHNICIAN, new BigDecimal("25.00")))
                .isInstanceOf(ConflictException.class);
        verifyNoInteractions(trips, payments);
    }

    @Test
    void ticketCanChargeOnlyOnce() {
        damageTicket(21L);
        when(trips.findByIdForUpdate(21L)).thenReturn(Optional.of(mock(Trip.class)));
        service.confirmDamage(11L, TECHNICIAN, new BigDecimal("25.00"));

        assertThatThrownBy(() -> service.confirmDamage(11L, TECHNICIAN, new BigDecimal("25.00")))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.rejectDamage(11L, TECHNICIAN)).isInstanceOf(ConflictException.class);
        verify(trips, times(1)).save(any());
        verify(payments, times(1)).settle(any(), any());
    }

    @Test
    void onlyTheAssignedTechnicianDecides() {
        MaintenanceTicket ticket = damageTicket(21L);
        ticket.assignToTechnician(32L);

        assertThatThrownBy(() -> service.confirmDamage(11L, TECHNICIAN, new BigDecimal("25.00")))
                .isInstanceOf(ForbiddenException.class);
        assertThat(ticket.getDamageStatus()).isEqualTo(DamageStatus.PENDING);
        verifyNoInteractions(trips);
    }

    @Test
    void technicianListShowsTheDamageAndTheLimitOnlyWhileUndecided() {
        MaintenanceTicket pending = damageTicket(21L);
        Trip trip = mock(Trip.class);
        when(trip.maxDamageFee()).thenReturn(new BigDecimal("40.00"));
        when(trips.findById(21L)).thenReturn(Optional.of(trip));
        when(tickets.findByAssignedTechnicianIdAndStatusNotOrderBySlaDeadlineAsc(TECHNICIAN,
                MaintenanceTicketStatus.CLOSED)).thenReturn(List.of(pending));
        when(scooters.findById(7L)).thenReturn(Optional.of(new Scooter(7L, "Standard", 1L, ScooterStatus.MAINTENANCE)));
        when(hubs.findById(1L)).thenReturn(Optional.of(new Hub(1L, "Main Gate", 20, 40.0, -8.0)));

        assertThat(service.assignedTickets(TECHNICIAN)).singleElement().satisfies(row -> {
            assertThat(row.damageStatus()).isEqualTo(DamageStatus.PENDING);
            assertThat(row.maxDamageFee()).isEqualByComparingTo("40.00");
        });

        pending.decideDamage(false);
        assertThat(service.assignedTickets(TECHNICIAN)).singleElement().satisfies(row -> {
            assertThat(row.damageStatus()).isEqualTo(DamageStatus.REJECTED);
            assertThat(row.maxDamageFee()).isNull();
        });
    }

    private double counted(String event) {
        return meters.get("rayvolt.business.events").tag("event", event).counter().count();
    }
}
