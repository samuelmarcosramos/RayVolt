package com.rayvolt.backend.e2e;

import com.microsoft.playwright.*;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import com.rayvolt.backend.support.BillingTestData;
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
        "spring.web.resources.static-locations=file:../frontend/dist/", "spring.datasource.url=jdbc:h2:mem:client-billing-page"})
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-100")
class ClientBillingPageIT {
    @LocalServerPort int port;
    @Autowired UserAccountRepository users;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwords;
    @Autowired JdbcClient jdbc;
    @TestBean Clock clock;
    static Clock clock() { return Clock.fixed(Instant.parse("2026-12-31T23:59:59Z"),ZoneOffset.UTC); }
    @BeforeEach void seed() { BillingTestData.seed(jdbc); }
    @AfterEach void clean() { BillingTestData.clear(jdbc); }
    private void open(Page page) {
        page.clock().setFixedTime(java.util.Date.from(clock.instant()));
        E2eLogin.as(page,port,Role.CLIENT_MANAGER,users,passwords);
        page.getByRole(AriaRole.LINK,new Page.GetByRoleOptions().setName("Billing").setExact(true)).click();
    }
    private Locator table(Page page,String caption) {
        return page.getByRole(AriaRole.TABLE,new Page.GetByRoleOptions().setName(caption));
    }
    @Test void managerSeesCurrentTotalsAndAllThreeReconciledBreakdowns(Page page) {
        open(page);
        assertThat(page.getByRole(AriaRole.HEADING,new Page.GetByRoleOptions().setName("December 2026"))).isVisible();
        for(String caption:new String[]{"By departure hub","By rider role","By scooter type"}) {
            assertThat(table(page,caption).getByRole(AriaRole.ROW).last().getByRole(AriaRole.CELL)).hasText(new String[]{"6.55","0.96 EUR"});
        }
        assertThat(table(page,"By departure hub").getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText("Main Gate")))
                .containsText("3.55");
        for(String label:new String[]{"Worker","Security guard","Unknown category"}) assertThat(table(page,"By rider role")).containsText(label);
        assertThat(table(page,"By scooter type")).containsText("Cargo");
        assertThat(table(page,"By scooter type")).containsText("Standard");
        page.reload();assertThat(table(page,"By departure hub")).containsText("0.96 EUR");
    }
    @Test void managerSelectsPastAndEmptyMonths(Page page) {
        open(page);assertThat(table(page,"By departure hub")).isVisible();
        page.getByLabel("Month",new Page.GetByLabelOptions().setExact(true)).fill("2026-11");
        page.getByRole(AriaRole.BUTTON,new Page.GetByRoleOptions().setName("Show month")).click();
        assertThat(page.getByRole(AriaRole.HEADING,new Page.GetByRoleOptions().setName("November 2026"))).isVisible();
        assertThat(table(page,"By departure hub").getByRole(AriaRole.ROW).last().getByRole(AriaRole.CELL)).hasText(new String[]{"4","1.20 EUR"});
        page.getByLabel("Month",new Page.GetByLabelOptions().setExact(true)).fill("2024-02");
        page.getByRole(AriaRole.BUTTON,new Page.GetByRoleOptions().setName("Show month")).click();
        assertThat(page.getByText("No completed trips in this month.")).isVisible();
        assertThat(table(page,"By departure hub").getByRole(AriaRole.ROW)).hasCount(2);
    }
    @Test void failedLoadClearsOldTotalsAndRetryRecovers(Page page) {
        open(page);assertThat(table(page,"By departure hub")).isVisible();
        page.route("**/api/billing?*",route->route.fulfill(new Route.FulfillOptions().setStatus(503)
                .setContentType("application/problem+json").setBody("{\"detail\":\"Unavailable\"}")));
        page.getByLabel("Month",new Page.GetByLabelOptions().setExact(true)).fill("2026-11");
        page.getByRole(AriaRole.BUTTON,new Page.GetByRoleOptions().setName("Show month")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Could not load billing. Try again.");
        assertThat(page.getByRole(AriaRole.TABLE)).hasCount(0);
        page.unroute("**/api/billing?*");
        page.getByRole(AriaRole.BUTTON,new Page.GetByRoleOptions().setName("Try again")).click();
        assertThat(table(page,"By departure hub")).containsText("1.20 EUR");
    }
    @Test void emptyAndFutureMonthsShowInlineValidation(Page page) {
        open(page);assertThat(table(page,"By departure hub")).isVisible();
        page.getByLabel("Month",new Page.GetByLabelOptions().setExact(true)).fill("");
        page.getByRole(AriaRole.BUTTON,new Page.GetByRoleOptions().setName("Show month")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Choose a month from year 0001.");
        page.getByLabel("Month",new Page.GetByLabelOptions().setExact(true)).fill("2027-01");
        page.getByRole(AriaRole.BUTTON,new Page.GetByRoleOptions().setName("Show month")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Choose the current month or an earlier month.");
        assertThat(page.getByRole(AriaRole.HEADING,new Page.GetByRoleOptions().setName("December 2026"))).isVisible();
    }
    @Test void operatorCannotSeeOrOpenManagerBilling(Page page) {
        E2eLogin.as(page,port,Role.OPERATOR,users,passwords);
        assertThat(page.getByRole(AriaRole.LINK,new Page.GetByRoleOptions().setName("Billing").setExact(true))).hasCount(0);
        page.navigate("http://localhost:"+port+"/billing");
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Your role does not have access to this page.");
    }
}
