package com.rayvolt.backend.e2e;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.model.DepositAccount;
import com.rayvolt.backend.model.PositionStatus;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.RuleValues;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterState;
import com.rayvolt.backend.model.TelemetryReading;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.model.TripPolicy;
import com.rayvolt.backend.repository.DepositAccountRepository;
import com.rayvolt.backend.repository.ScooterRepository;
import com.rayvolt.backend.repository.ScooterStateRepository;
import com.rayvolt.backend.repository.TripPolicyRepository;
import com.rayvolt.backend.repository.TripRepository;
import com.rayvolt.backend.service.TripRulesService;
import com.rayvolt.backend.service.TripStartTransaction;
import com.rayvolt.backend.service.UserService;
import com.rayvolt.backend.service.WorkerWalletService;
import io.cucumber.java.Before;
import io.cucumber.java.After;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import static org.assertj.core.api.Assertions.assertThat;

public class CompanyCardWalletSteps {
    @Autowired JdbcClient jdbc;
    @Autowired UserService userService;
    @Autowired TripPolicyRepository policies;
    @Autowired DepositAccountRepository accounts;
    @Autowired TripRepository trips;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired TripRulesService rules;
    @Autowired WorkerWalletService walletService;
    @Autowired TripStartTransaction tripStart;

    private Long workerId;
    private Long hubId;
    private Long scooterId;
    private Exception lastError;

    @Before(value = "@PT-56", order = 20000)
    public void cleanState() {
        lastError = null;
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "trips", "trip_riders",
                "trip_policy_types", "trip_policies", "maintenance_tickets", "scooter_state_history",
                "scooter_state", "scooters", "users")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        rules.update(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"),
                new BigDecimal("7.50"), new BigDecimal("2.00"), new BigDecimal("20.00")), "pt56-bdd");
        policies.save(new TripPolicy(RiderCategory.WORKER, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon",
                30, Set.of("Standard")));
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
        Instant now = Instant.now();
        states.save(new ScooterState(new TelemetryReading(scooterId, now, 80, true, 0, hubId,
                40, -8, PositionStatus.AT_HUB, false), now));
    }

    @After("@PT-56")
    public void tearDown() {
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "trips", "trip_riders",
                "trip_policy_types", "trip_policies", "maintenance_tickets", "scooter_state_history",
                "scooter_state", "scooters", "users")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
    }


    @Given("a worker account {string} exists with zero balance")
    public void workerExistsWithZeroBalance(String email) {
        workerId = userService.create("BDD Worker", email, E2eLogin.PASSWORD, Role.USER,
                LocalDate.of(2027, 12, 31), RiderCategory.WORKER).getId();
    }

    @Given("a worker account {string} exists with a linked card and {double} EUR balance")
    public void workerExistsWithLinkedCardAndBalance(String email, double balance) {
        workerExistsWithZeroBalance(email);
        DepositAccount account = new DepositAccount(workerId, BigDecimal.valueOf(balance).setScale(2));
        account.linkCard("sbx_tok_bdd_initial", "4242");
        accounts.save(account);
    }

    @And("the worker has an ended trip with an unpaid penalty of {double} EUR")
    public void workerHasEndedTripWithPenalty(double penalty) {
        Instant start = Instant.now().minusSeconds(600);
        Instant end = Instant.now().minusSeconds(60);
        ScooterState endState = new ScooterState(new TelemetryReading(scooterId, end, 80, true, 0,
                hubId, 40, -8, PositionStatus.AT_HUB, false), end);
        Trip trip = new Trip(workerId, scooterId, start, hubId, 0.0, 30, new BigDecimal("0.50"));
        trip.end(end, endState, hubId);
        trip.setPendingCharge(BigDecimal.valueOf(penalty).setScale(2));
        trips.save(trip);
    }

    @When("the worker links sandbox card {string} expiring {string} with CVC {string}")
    public void workerLinksCard(String number, String expiry, String cvc) {
        walletService.linkCard(workerId, number, expiry, cvc);
    }

    @When("the worker attempts to link sandbox card {string} expiring {string} with CVC {string}")
    public void workerAttemptsToLinkCard(String number, String expiry, String cvc) {
        try {
            walletService.linkCard(workerId, number, expiry, cvc);
        } catch (Exception ex) {
            lastError = ex;
        }
    }

    @When("the worker tops up the wallet by {double} EUR")
    public void workerTopsUp(double amount) {
        walletService.topUp(workerId, BigDecimal.valueOf(amount).setScale(2));
    }

    @When("the worker tries to start a new trip on an available scooter")
    public void workerTriesToStartTrip() {
        try {
            tripStart.prepare(workerId, scooterId);
            lastError = null;
        } catch (Exception ex) {
            lastError = ex;
        }
    }

    @Then("the wallet has a linked sandbox token ending in {string}")
    public void walletHasLinkedToken(String last4) {
        WorkerWalletService.WalletSummary summary = walletService.summary(workerId);
        assertThat(summary.hasCard()).isTrue();
        assertThat(summary.cardToken()).startsWith("sbx_tok_");
        assertThat(summary.cardLast4()).isEqualTo(last4);
    }

    @Then("the available wallet balance is {double} EUR")
    public void availableBalanceIs(double expected) {
        assertThat(walletService.summary(workerId).availableBalance())
                .isEqualByComparingTo(BigDecimal.valueOf(expected).setScale(2));
    }

    @Then("the card link fails with {string}")
    public void cardLinkFailsWith(String expectedFragment) {
        assertThat(lastError).isInstanceOf(BadRequestException.class)
                .hasMessageContaining(expectedFragment);
    }

    @And("the wallet has no linked card")
    public void walletHasNoLinkedCard() {
        assertThat(walletService.summary(workerId).hasCard()).isFalse();
    }

    @Then("the trip start is blocked due to pending penalty charges")
    public void tripStartIsBlocked() {
        assertThat(lastError).isInstanceOf(ConflictException.class)
                .hasMessageContaining("pending penalty charge");
    }

    @Then("the pending penalty charge is {double} EUR")
    public void pendingChargeIs(double expected) {
        assertThat(walletService.summary(workerId).pendingCharge())
                .isEqualByComparingTo(BigDecimal.valueOf(expected).setScale(2));
    }

    @And("the worker can start a new trip on an available scooter")
    public void workerCanStartTrip() {
        Trip started = tripStart.prepare(workerId, scooterId);
        assertThat(started.getId()).isNotNull();
    }
}
