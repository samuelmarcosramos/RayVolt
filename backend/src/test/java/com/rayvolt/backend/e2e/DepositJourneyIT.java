package com.rayvolt.backend.e2e;

import com.microsoft.playwright.*;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.TripRulesService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/", "spring.datasource.url=jdbc:h2:mem:deposit-journey"})
@UsePlaywright(RideJourneyIT.NoAnimations.class)
@Tag("PT-55")
class DepositJourneyIT {
    private static final Instant NOW = RideJourneyIT.NOW;
    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired TripRiderRepository riders;
    @Autowired TripPolicyRepository policies;
    @Autowired DepositAccountRepository accounts;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired TripRulesService rules;
    @TestBean java.time.Clock clock;
    static java.time.Clock clock() { return new RideJourneyIT.RideClock(); }
    private Long riderId;
    private Long scooterId;
    private Long hubId;

    @BeforeEach void reset() {
        ((RideJourneyIT.RideClock) clock).now.set(NOW);
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "trips", "trip_riders",
                "maintenance_tickets", "scooter_state_history", "scooter_state", "scooters", "users")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        rules.update(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"),
                new BigDecimal("7.50"), new BigDecimal("2.00"), new BigDecimal("20.00")), "pt55-browser");
    }

    private void open(Page page, RiderCategory category, String balance) {
        String email = E2eLogin.account(users, passwords, "deposit@e2e.valdren.example", Role.USER, null);
        riderId = users.findByEmail(email).orElseThrow().getId();
        riders.save(new TripRider(riderId, category, true, LocalDate.of(2026, 12, 31)));
        policies.save(new TripPolicy(category, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon",
                30, Set.of("Standard")));
        accounts.save(new DepositAccount(riderId, new BigDecimal(balance)));
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
        states.save(new ScooterState(new TelemetryReading(scooterId, NOW, 80, true, 0, hubId, 40, -8, PositionStatus.AT_HUB, false), NOW));
        page.clock().setFixedTime(Date.from(NOW));
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Find a scooter").setExact(true)).click();
        page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Valdren Works site map"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Main Gate")).click();
    }

    private void requestStart(Page page) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start trip on scooter #" + scooterId).setExact(true)).click();
    }

    private void confirm(Page page) {
        page.getByRole(AriaRole.DIALOG).getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Start trip").setExact(true)).click();
    }

    private void finish(Page page, int seconds, PositionStatus position, boolean damage) {
        Instant end = NOW.plusSeconds(seconds);
        ((RideJourneyIT.RideClock) clock).now.set(end);
        page.clock().setFixedTime(Date.from(end));
        states.save(new ScooterState(new TelemetryReading(scooterId, end, 80, false, 0,
                position == PositionStatus.AT_HUB ? hubId : null, 40, -8, position, damage), end));
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("End trip").setExact(true)).click();
        page.getByRole(AriaRole.DIALOG).getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("End trip").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Trip complete"))).isVisible();
    }

    private Locator amount(Page page, String label) {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Trip complete"))
                .getByText(label, new Locator.GetByTextOptions().setExact(true)).locator("..");
    }

    @ParameterizedTest @EnumSource(value = RiderCategory.class, names = {"CONTRACTOR", "VISITOR"})
    void eligibleRidersSeeTwentyEuroBeforeStartingAndTheFullRefundAtACorrectEnd(RiderCategory category, Page page) {
        open(page, category, "20.00");
        assertThat(page.getByText("A €20.00 deposit is held when you start.", new Page.GetByTextOptions().setExact(false))).isVisible();
        requestStart(page);
        assertThat(page.getByRole(AriaRole.DIALOG)).containsText("A €20.00 deposit will be held");
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT COUNT(*) FROM deposit_holds").query(Integer.class).single()).isZero();
        confirm(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip"))).isVisible();
        finish(page, 600, PositionStatus.AT_HUB, false);
        assertThat(amount(page, "Deposit held")).containsText("€20.00");
        assertThat(amount(page, "Taken from deposit")).containsText("€0.00");
        assertThat(amount(page, "Deposit returned")).containsText("€20.00");
        org.assertj.core.api.Assertions.assertThat(accounts.findById(riderId).orElseThrow().getAvailableBalance()).isEqualByComparingTo("20");
    }

    @ParameterizedTest @EnumSource(value = RiderCategory.class, names = {"CONTRACTOR", "VISITOR"})
    void insufficientBalanceShowsAnErrorAndLeavesNoActiveTrip(RiderCategory category, Page page) {
        open(page, category, "19.99");
        requestStart(page);
        confirm(page);
        assertThat(page.getByRole(AriaRole.ALERT)).containsText("Deposit hold failed: insufficient sandbox balance");
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip"))).not().isVisible();
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT COUNT(*) FROM trips").query(Integer.class).single()).isZero();
        org.assertj.core.api.Assertions.assertThat(accounts.findById(riderId).orElseThrow().getAvailableBalance()).isEqualByComparingTo("19.99");
    }

    @Test void summaryShowsCombinedChargesTakenFromTheHoldAndTheRemainder(Page page) {
        open(page, RiderCategory.CONTRACTOR, "40");
        requestStart(page); confirm(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip"))).isVisible();
        finish(page, 2101, PositionStatus.OUTSIDE_HUB, true);
        assertThat(amount(page, "Damage charge")).containsText("€7.50");
        assertThat(amount(page, "Total charges")).containsText("€13.00");
        assertThat(amount(page, "Taken from deposit")).containsText("€13.00");
        assertThat(amount(page, "Deposit returned")).containsText("€7.00");
        org.assertj.core.api.Assertions.assertThat(accounts.findById(riderId).orElseThrow().getAvailableBalance()).isEqualByComparingTo("27");
    }

    @ParameterizedTest @EnumSource(value = RiderCategory.class, names = {"WORKER", "SECURITY_GUARD"})
    void exemptRidersStartWithoutAConfirmationOrHold(RiderCategory category, Page page) {
        open(page, category, "0");
        assertThat(page.getByText("deposit is held when you start", new Page.GetByTextOptions().setExact(false))).not().isVisible();
        requestStart(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip"))).isVisible();
        assertThat(page.getByRole(AriaRole.DIALOG)).not().isVisible();
        finish(page, 600, PositionStatus.AT_HUB, false);
        assertThat(page.getByText("Deposit returned", new Page.GetByTextOptions().setExact(true))).not().isVisible();
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT COUNT(*) FROM deposit_holds").query(Integer.class).single()).isZero();
    }
}
