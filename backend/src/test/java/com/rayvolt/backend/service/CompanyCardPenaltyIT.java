package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.support.TestRiders;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:company-card-penalty")
@Tag("PT-56")
class CompanyCardPenaltyIT {
    private static final long WORKER_ID = 8561L;
    private static final String TECHNICIAN_EMAIL = "pt56-technician@it.valdren.example";
    @Autowired JdbcClient jdbc;
    @Autowired TripRiderRepository riders;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired TripRepository trips;
    @Autowired DepositAccountRepository accounts;
    @Autowired MaintenanceTicketRepository tickets;
    @Autowired UserAccountRepository users;
    @Autowired TripRulesService rules;
    @Autowired TripService tripService;
    @Autowired TripStartTransaction tripStart;
    @Autowired MaintenanceTicketService ticketService;
    @Autowired WorkerWalletService wallet;
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private Long hubId;
    private Long scooterId;

    @BeforeEach
    void workerAndScooter() {
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "maintenance_tickets",
                "trips", "trip_riders", "scooter_state_history", "scooter_state", "scooters")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        TestRiders.deleteAccounts(jdbc);
        jdbc.sql("DELETE FROM users WHERE email = :email").param("email", TECHNICIAN_EMAIL).update();
        TestRiders.ensureDefaultWorkerPolicy(jdbc);
        TestRiders.save(jdbc, riders, new TripRider(WORKER_ID, RiderCategory.WORKER, true, LocalDate.of(2099, 12, 31)));
        rules.update(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"), new BigDecimal("40.00"),
                new BigDecimal("2.00"), new BigDecimal("20.00")), "ana");
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
    }

    private void balance(String amount) {
        DepositAccount account = new DepositAccount(WORKER_ID, new BigDecimal(amount));
        account.linkCard("sbx_tok_test", "4242");
        accounts.save(account);
    }

    private Long rideEndingAt(PositionStatus position, DamageReport damage) {
        jdbc.sql("UPDATE scooters SET status = 'IN_USE' WHERE id = :id").param("id", scooterId).update();
        Trip trip = new Trip(WORKER_ID, scooterId, now.minusSeconds(600), hubId, 0, 30, rules.current());
        trip.confirmUnlock();
        Long id = trips.save(trip).getId();
        states.save(new ScooterState(new TelemetryReading(scooterId, now, 80, true, 0,
                position == PositionStatus.AT_HUB ? hubId : null, 40.6108, -8.7175, position, false), now));
        if (damage == null) tripService.endForRider(id, WORKER_ID);
        else tripService.endForRider(id, WORKER_ID, damage);
        return id;
    }

    private void assertWallet(String balance, String pending) {
        WorkerWalletService.WalletSummary summary = wallet.summary(WORKER_ID);
        assertThat(summary.availableBalance()).as("Balance").isEqualByComparingTo(balance);
        assertThat(summary.pendingCharge()).as("Pending charge").isEqualByComparingTo(pending);
    }

    @Test
    void feeAboveTheBalanceStaysPendingAndBlocksTheNextTripUntilTheTopUp() {
        balance("2.00");

        rideEndingAt(PositionStatus.OUTSIDE_HUB, null);

        assertWallet("0.00", "3.00");
        assertThatThrownBy(() -> tripStart.prepare(WORKER_ID, scooterId))
                .isInstanceOf(ConflictException.class).hasMessageContaining("pending penalty charge of 3.00 EUR");

        wallet.topUp(WORKER_ID, new BigDecimal("10.00"));

        assertWallet("7.00", "0.00");
    }

    @Test
    void feeEqualToTheBalanceLeavesNothingPending() {
        balance("5.00");

        rideEndingAt(PositionStatus.OUTSIDE_HUB, null);

        assertWallet("0.00", "0.00");
    }

    @Test
    void tripWithoutFeesKeepsTheBalance() {
        balance("5.00");

        rideEndingAt(PositionStatus.AT_HUB, null);

        assertWallet("5.00", "0.00");
    }

    @Test
    void confirmedDamageOnlyAddsTheDamageFeeToWhatWasAlreadyCharged() {
        balance("20.00");
        rideEndingAt(PositionStatus.OUTSIDE_HUB, new DamageReport("Cracked deck"));
        assertWallet("15.00", "0.00");
        Long technicianId = users.save(new UserAccount("PT-56 technician", TECHNICIAN_EMAIL, "no-login",
                Role.TECHNICIAN, null)).getId();
        MaintenanceTicket ticket = tickets.findAll().getFirst();
        ticket.assignToTechnician(technicianId);
        Long ticketId = tickets.save(ticket).getId();

        ticketService.confirmDamage(ticketId, technicianId, new BigDecimal("25.00"));

        assertWallet("0.00", "10.00");
    }
}
