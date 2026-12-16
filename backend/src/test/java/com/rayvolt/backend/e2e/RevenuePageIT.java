package com.rayvolt.backend.e2e;

import com.microsoft.playwright.*;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import java.time.*;
import java.time.Clock;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.jdbc.core.simple.JdbcClient;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/", "spring.datasource.url=jdbc:h2:mem:revenue-page"})
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-102")
class RevenuePageIT {
    @LocalServerPort int port;
    @Autowired UserAccountRepository users;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwords;
    @Autowired ScooterRepository scooters;
    @Autowired HubRepository hubs;
    @Autowired JdbcClient jdbc;
    @TestBean Clock clock;
    static Clock clock() { return Clock.fixed(Instant.parse("2026-12-13T12:00:00Z"), ZoneOffset.UTC); }
    @BeforeEach void data() {
        jdbc.sql("DELETE FROM trips").update();
        Long hub = hubs.findAll().getFirst().getId();
        Long scooter = scooters.save(new Scooter("Standard", hub)).getId();
        for (String end : new String[]{"2026-12-08 12:00:00+00", "2026-11-08 12:00:00+00", "2025-11-08 12:00:00+00"}) {
            jdbc.sql("""
                    INSERT INTO trips (scooter_id, started_at, start_hub_id, start_odometer_km, max_minutes, overtime_rate,
                        ended_at, km_ridden, client_price_per_km)
                    VALUES (:scooter, '2025-01-01 00:00:00+00', :hub, 0, 30, 0.50, CAST(:ended AS TIMESTAMP WITH TIME ZONE), 2.5, 0.10)
                    """).param("scooter", scooter).param("hub", hub).param("ended", end).update();
        }
    }
    private void login(Page page, Role role) {
        page.clock().setFixedTime(java.util.Date.from(clock.instant()));
        E2eLogin.as(page, port, role, users, passwords);
    }
    private void open(Page page) {
        login(page, Role.OPERATOR);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Revenue").setExact(true)).click();
    }
    @Test void operatorSeesExactlyTwelveMonthsWithRealTotalsAndEmptyMonths(Page page) {
        open(page);
        var table = page.getByRole(AriaRole.TABLE, new Page.GetByRoleOptions().setName("Monthly revenue"));
        assertThat(table.getByRole(AriaRole.ROW)).hasCount(13);
        assertThat(table.getByRole(AriaRole.ROW).nth(1).getByRole(AriaRole.ROWHEADER)).hasText("December 2026");
        assertThat(table.getByRole(AriaRole.ROW).nth(1).getByRole(AriaRole.CELL)).hasText(new String[]{"2.5", "0.25 EUR"});
        assertThat(table.getByRole(AriaRole.ROW).nth(2).getByRole(AriaRole.ROWHEADER)).hasText("November 2026");
        assertThat(table.getByRole(AriaRole.ROW).nth(2).getByRole(AriaRole.CELL)).hasText(new String[]{"2.5", "0.25 EUR"});
        assertThat(table.getByRole(AriaRole.ROW).nth(3).getByRole(AriaRole.ROWHEADER)).hasText("October 2026");
        assertThat(table.getByRole(AriaRole.ROW).nth(3).getByRole(AriaRole.CELL)).hasText(new String[]{"0", "0.00 EUR"});
        assertThat(table.getByRole(AriaRole.ROW).nth(12)).containsText("January 2026");
        assertThat(table.getByText("November 2025")).hasCount(0);
        page.reload();
        assertThat(table.getByRole(AriaRole.ROW)).hasCount(13);
    }
    @Test void completelyEmptyHistoryStillListsTwelveZeroMonths(Page page) {
        jdbc.sql("DELETE FROM trips").update();
        open(page);
        var table = page.getByRole(AriaRole.TABLE, new Page.GetByRoleOptions().setName("Monthly revenue"));
        assertThat(table.getByRole(AriaRole.ROW)).hasCount(13);
        assertThat(table.getByRole(AriaRole.CELL, new Locator.GetByRoleOptions().setName("0.00 EUR").setExact(true))).hasCount(12);
    }
    @Test void failedLoadShowsRetryAndRecovers(Page page) {
        page.route("**/api/billing/monthly", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(503).setContentType("application/problem+json").setBody("{\"detail\":\"Unavailable\"}")));
        open(page);
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Could not load monthly revenue. Try again.");
        assertThat(page.getByRole(AriaRole.TABLE)).hasCount(0);
        page.unroute("**/api/billing/monthly");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Try again")).click();
        assertThat(page.getByRole(AriaRole.TABLE)).isVisible();
        assertThat(page.getByRole(AriaRole.ALERT)).hasCount(0);
    }
    @Test void riderCannotOpenOperatorRevenue(Page page) {
        login(page, Role.USER);
        assertThat(page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Main"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Revenue").setExact(true))).hasCount(0);
        page.navigate("http://localhost:" + port + "/revenue");
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Your role does not have access to this page.");
    }
}
