package com.rayvolt.backend.e2e;

import com.microsoft.playwright.*;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.RulesFixture;
import com.rayvolt.backend.repository.TripRulesRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.convention.TestBean;
import java.time.*;
import java.time.Clock;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/", "spring.datasource.url=jdbc:h2:mem:rules-page"})
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-52")
class RulesPageIT {
    @LocalServerPort int port;
    @Autowired TripRulesRepository rules;
    @TestBean Clock clock;
    static Clock clock() { return Clock.fixed(Instant.parse("2026-12-08T12:00:00Z"), ZoneOffset.UTC); }

    @Autowired com.rayvolt.backend.repository.UserAccountRepository users;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwords;

    @BeforeEach void reset() {
        rules.deleteAll();
        rules.save(RulesFixture.defaults());
    }

    private void open(Page page) {
        page.clock().setFixedTime(java.util.Date.from(clock.instant()));
        E2eLogin.serveAppRoutes(page, port);
        String email = E2eLogin.account(users, passwords, "manager@e2e.valdren.example", "synthetic-manager",
                com.rayvolt.backend.model.Role.CLIENT_MANAGER, null);
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Rules").setExact(true)).click();
        assertThat(page.getByLabel("Minimum battery (%)")).hasValue("10");
    }

    @Test void managerSavesAllValuesAndTheySurviveReload(Page page) {
        open(page);
        page.getByLabel("Minimum battery (%)").fill("30");
        page.getByLabel("Grace period (minutes)").fill("8");
        page.getByLabel("Overtime fee per minute (EUR)").fill("1.25");
        page.getByLabel("No-hub fee (EUR)").fill("7");
        page.getByLabel("Damage fee (EUR)").fill("15");
        page.getByLabel("Speeding fee (EUR)").fill("3");
        page.getByLabel("Deposit (EUR)").fill("25");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save rules")).click();
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Rules saved. New trips will use these values.");
        assertThat(page.getByText("Last changed by", new Page.GetByTextOptions().setExact(false)))
                .containsText("Last changed by " + users.findByEmail("manager@e2e.valdren.example").orElseThrow().getId());
        page.reload();
        assertThat(page.getByLabel("Minimum battery (%)")).hasValue("30");
        assertThat(page.getByLabel("Grace period (minutes)")).hasValue("8");
        assertThat(page.getByLabel("Overtime fee per minute (EUR)")).hasValue("1.25");
        assertThat(page.getByLabel("No-hub fee (EUR)")).hasValue("7");
        assertThat(page.getByLabel("Damage fee (EUR)")).hasValue("15");
        assertThat(page.getByLabel("Speeding fee (EUR)")).hasValue("3");
        assertThat(page.getByLabel("Deposit (EUR)")).hasValue("25");
        var revisions = rules.findAllByOrderByIdDesc();
        org.assertj.core.api.Assertions.assertThat(revisions).hasSize(2);
        org.assertj.core.api.Assertions.assertThat(revisions.getFirst().getChangedAt()).isEqualTo(clock.instant());
        org.assertj.core.api.Assertions.assertThat(revisions.getLast().getValues().minimumBattery()).isEqualTo(10);
    }

    @Test void invalidBatteryCannotBeSavedAndDraftCanBeDiscarded(Page page) {
        open(page);
        page.getByLabel("Minimum battery (%)").fill("101");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save rules")).click();
        org.assertj.core.api.Assertions.assertThat(page.getByLabel("Minimum battery (%)").evaluate("input => input.validity.rangeOverflow"))
                .as("Browser prevents saving a battery threshold above 100%").isEqualTo(true);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Discard changes")).click();
        assertThat(page.getByLabel("Minimum battery (%)")).hasValue("10");
        org.assertj.core.api.Assertions.assertThat(rules.count()).isEqualTo(1);
    }

    @Test void failedSavePreservesDraftAndAllowsRetry(Page page) {
        open(page);
        page.route("**/api/rules", route -> {
            if (route.request().method().equals("PUT")) route.fulfill(new Route.FulfillOptions()
                    .setStatus(503).setContentType("application/problem+json").setBody("{\"detail\":\"Rules service unavailable\"}"));
            else route.resume();
        });
        page.getByLabel("Deposit (EUR)").fill("0");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save rules")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Rules service unavailable");
        assertThat(page.getByLabel("Deposit (EUR)")).hasValue("0");
        page.unroute("**/api/rules");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save rules")).click();
        assertThat(page.getByRole(AriaRole.STATUS)).containsText("Rules saved");
    }
}
