package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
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
import com.rayvolt.backend.service.UserService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.convention.TestBean;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/",
        "spring.datasource.url=jdbc:h2:mem:company-card-wallet"
})
@UsePlaywright(RideJourneyIT.NoAnimations.class)
@Tag("PT-56")
class CompanyCardWalletIT {
    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");
    private static final String WORKER_EMAIL = "worker.wallet@e2e.valdren.example";

    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired UserService userService;
    @Autowired TripPolicyRepository policies;
    @Autowired DepositAccountRepository accounts;
    @Autowired TripRepository trips;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired TripRulesService rules;

    @TestBean java.time.Clock clock;
    static java.time.Clock clock() { return new RideJourneyIT.RideClock(); }

    private Long workerId;
    private Long hubId;
    private Long scooterId;

    @BeforeEach
    void reset() {
        ((RideJourneyIT.RideClock) clock).now.set(NOW);
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "trips", "trip_riders",
                "trip_policy_types", "trip_policies", "maintenance_tickets", "scooter_state_history",
                "scooter_state", "scooters", "users")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        rules.update(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"),
                new BigDecimal("7.50"), new BigDecimal("2.00"), new BigDecimal("20.00")), "pt56-browser");

        workerId = userService.create("Worker Wallet", WORKER_EMAIL, E2eLogin.PASSWORD, Role.USER,
                LocalDate.of(2027, 12, 31), RiderCategory.WORKER).getId();
        policies.save(new TripPolicy(RiderCategory.WORKER, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon",
                30, Set.of("Standard")));

        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
        states.save(new ScooterState(new TelemetryReading(scooterId, NOW, 80, true, 0, hubId,
                40, -8, PositionStatus.AT_HUB, false), NOW));
    }

    @Test
    void workerLinksSandboxCardTopsUpAndPendingChargeBlocksStartUntilSettled(Page page) {
        page.clock().setFixedTime(Date.from(NOW));
        E2eLogin.submit(page, port, WORKER_EMAIL, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();

        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Company card").setExact(true)).click();

        // Refused sandbox card is not saved
        page.getByLabel("Card number").fill("4000 0000 0000 0002");
        page.getByLabel("Expiry (MM/YY)").fill("12/29");
        page.getByLabel("CVC").fill("123");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Link sandbox card")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).containsText("refused");
        assertThat(page.getByTestId("wallet-card-status")).containsText("No company card linked yet");
        assertThat(accounts.findById(workerId)).isEmpty();

        // Valid sandbox card stores only a token and enables top-up
        page.getByLabel("Card number").fill("4242 4242 4242 4242");
        page.getByLabel("Expiry (MM/YY)").fill("12/29");
        page.getByLabel("CVC").fill("123");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Link sandbox card")).click();
        assertThat(page.getByTestId("wallet-card-status")).containsText("4242");
        assertThat(accounts.findById(workerId).orElseThrow().getCardToken()).startsWith("sbx_tok_");

        page.getByLabel("Amount (EUR)").fill("10.00");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Top up balance")).click();
        assertThat(page.getByTestId("wallet-balance")).containsText("10.00");

        // Seed an ended trip with an unpaid penalty charge larger than balance
        ScooterState endState = new ScooterState(new TelemetryReading(scooterId, NOW.minusSeconds(60), 80, true, 0,
                hubId, 40, -8, PositionStatus.AT_HUB, false), NOW.minusSeconds(60));
        Trip pendingTrip = new Trip(workerId, scooterId, NOW.minusSeconds(600), hubId, 0.0, 30, new BigDecimal("0.50"));
        pendingTrip.end(NOW.minusSeconds(60), endState, hubId);
        pendingTrip.setPendingCharge(new BigDecimal("15.00"));
        trips.save(pendingTrip);



        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Find a scooter").setExact(true)).click();
        assertThat(page.getByTestId("pending-charge-banner")).containsText("15.00");
        page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Valdren Works site map"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Main Gate")).click();
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start trip on scooter #" + scooterId).setExact(true)))
                .isDisabled();

        // Topping up settles the pending penalty and re-enables starting a trip
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Company card").setExact(true)).click();
        page.getByLabel("Amount (EUR)").fill("20.00");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Top up balance")).click();
        assertThat(page.getByTestId("wallet-pending")).containsText("0.00");
        assertThat(page.getByTestId("wallet-balance")).containsText("15.00");

        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Find a scooter").setExact(true)).click();
        assertThat(page.getByTestId("pending-charge-banner")).not().isVisible();
        page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Valdren Works site map"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Main Gate")).click();
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start trip on scooter #" + scooterId).setExact(true)))
                .isEnabled();
    }
}
