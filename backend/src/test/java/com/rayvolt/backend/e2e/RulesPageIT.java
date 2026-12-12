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
                .containsText("Last changed by synthetic-manager");
        page.reload();
        assertThat(page.getByLabel("Minimum battery (%)")).hasValue("30");
        assertThat(page.getByText("Last changed by", new Page.GetByTextOptions().setExact(false)))
                .containsText("Last changed by synthetic-manager");
        assertThat(page.getByLabel("Grace period (minutes)")).hasValue("8");
        assertThat(page.getByLabel("Overtime fee per minute (EUR)")).hasValue("1.25");
        assertThat(page.getByLabel("No-hub fee (EUR)")).hasValue("7");
        assertThat(page.getByLabel("Damage fee (EUR)")).hasValue("15");
        assertThat(page.getByLabel("Speeding fee (EUR)")).hasValue("3");
        assertThat(page.getByLabel("Deposit (EUR)")).hasValue("25");
        var revisions = rules.findAllByOrderByIdDesc();
        org.assertj.core.api.Assertions.assertThat(revisions).hasSize(2);
        org.assertj.core.api.Assertions.assertThat(revisions.getFirst().getChangedAt()).isEqualTo(clock.instant());
        org.assertj.core.api.Assertions.assertThat(revisions.getFirst().getChangedBy()).isEqualTo(
                users.findByEmail("manager@e2e.valdren.example").orElseThrow().getId().toString());
        org.assertj.core.api.Assertions.assertThat(revisions.getLast().getValues().minimumBattery()).isEqualTo(10);
    }

    @Test void successfulSaveThenInvalidDraftDoesNotShowOldSuccess(Page page) {
        open(page);
        saveBattery(page);
        page.getByLabel("Minimum battery (%)").fill("101");
        assertThat(page.getByText("Rules saved. New trips will use these values.", new Page.GetByTextOptions().setExact(true))).hasCount(0);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save rules")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("The minimum battery must be between 0 and 100.");
        assertThat(page.getByText("Rules saved. New trips will use these values.", new Page.GetByTextOptions().setExact(true))).hasCount(0);
        org.assertj.core.api.Assertions.assertThat(rules.count()).isEqualTo(2);
    }

    @Test void successfulSaveThenServerFailureDoesNotShowOldSuccess(Page page) {
        open(page);
        saveBattery(page);
        page.route("**/api/rules", route -> {
            if (route.request().method().equals("PUT")) route.fulfill(new Route.FulfillOptions()
                    .setStatus(503).setContentType("application/problem+json").setBody("{\"detail\":\"Rules service unavailable\"}"));
            else route.resume();
        });
        page.getByLabel("Deposit (EUR)").fill("0");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save rules")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Rules service unavailable");
        assertThat(page.getByText("Rules saved. New trips will use these values.", new Page.GetByTextOptions().setExact(true))).hasCount(0);
        assertThat(page.getByLabel("Deposit (EUR)")).hasValue("0");
        org.assertj.core.api.Assertions.assertThat(rules.count()).isEqualTo(2);
    }

    @Test void successfulSaveThenInvalidRoleRuleDoesNotShowOldSuccess(Page page) {
        open(page);
        saveBattery(page);
        page.getByLabel("Max trip time for Worker (minutes)").fill("0");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save max trip time for Worker").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Max trip time must be at least 1 minute.");
        assertThat(page.getByText("Rules saved. New trips will use these values.", new Page.GetByTextOptions().setExact(true))).hasCount(0);
        org.assertj.core.api.Assertions.assertThat(rules.count()).isEqualTo(2);
    }

    private void saveBattery(Page page) {
        page.getByLabel("Minimum battery (%)").fill("30");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save rules")).click();
        assertThat(page.getByText("Rules saved. New trips will use these values.", new Page.GetByTextOptions().setExact(true))).isVisible();
    }

    @Test void invalidBatteryCannotBeSavedAndDraftCanBeDiscarded(Page page) {
        open(page);
        page.getByLabel("Minimum battery (%)").fill("101");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save rules")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("The minimum battery must be between 0 and 100.");
        assertThat(page.getByLabel("Minimum battery (%)")).isFocused();
        org.assertj.core.api.Assertions.assertThat(page.locator("form").filter(new com.microsoft.playwright.Locator.FilterOptions().setHasText("Trip settings"))
                        .evaluate("form => form.noValidate"))
                .as("Rules validation uses the form error area instead of native popups").isEqualTo(true);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Discard changes")).click();
        assertThat(page.getByLabel("Minimum battery (%)")).hasValue("10");
        org.assertj.core.api.Assertions.assertThat(rules.count()).isEqualTo(1);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "Grace period (minutes),1.5,The grace period must be a whole number.",
            "No-hub fee (EUR),-0.01,The no-hub fee must be between 0 and 9999999999.99.",
            "Deposit (EUR),'',Fill in the deposit."
    })
    void invalidFieldsShowOneMessageWithoutSaving(String label, String value, String message, Page page) {
        open(page);
        page.getByLabel(label).fill(value);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save rules")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText(message);
        assertThat(page.getByLabel(label)).isFocused();
        org.assertj.core.api.Assertions.assertThat(rules.count()).as("Invalid rules do not create a revision").isEqualTo(1);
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
