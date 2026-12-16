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
        assertThat(rule(page, "Minimum battery")).containsText("10%");
    }

    private Locator rule(Page page, String name) {
        return page.getByRole(AriaRole.LIST, new Page.GetByRoleOptions().setName("Rules for everyone"))
                .getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText(name));
    }

    private void edit(Page page, String name) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Edit " + name.toLowerCase())).click();
        assertThat(page.getByRole(AriaRole.DIALOG)).isVisible();
    }

    private void save(Page page) {
        page.getByRole(AriaRole.DIALOG).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save")
                .setExact(true)).click();
    }

    @Test void managerEditsOneRuleInItsDialogAndItSurvivesReload(Page page) {
        open(page);
        edit(page, "Minimum battery");
        page.getByLabel("Minimum battery (%)").fill("30");
        save(page);
        assertThat(page.getByRole(AriaRole.DIALOG)).isHidden();
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Minimum battery saved. New trips will use it.");
        assertThat(rule(page, "Minimum battery")).containsText("30%");
        assertThat(page.getByText("Last changed by", new Page.GetByTextOptions().setExact(false)))
                .containsText("Last changed by synthetic-manager");

        edit(page, "Deposit");
        page.getByLabel("Deposit (EUR)").fill("25");
        save(page);
        assertThat(rule(page, "Deposit")).containsText("€25.00");

        page.reload();
        assertThat(rule(page, "Minimum battery")).containsText("30%");
        assertThat(rule(page, "Deposit")).containsText("€25.00");
        assertThat(rule(page, "Grace period")).containsText("5 minutes");
        assertThat(page.getByText("Last changed by", new Page.GetByTextOptions().setExact(false)))
                .containsText("Last changed by synthetic-manager");
        var revisions = rules.findAllByOrderByIdDesc();
        org.assertj.core.api.Assertions.assertThat(revisions.getFirst().getChangedBy()).isEqualTo(
                users.findByEmail("manager@e2e.valdren.example").orElseThrow().getId().toString());
        org.assertj.core.api.Assertions.assertThat(revisions).hasSize(3);
        org.assertj.core.api.Assertions.assertThat(revisions.getFirst().getChangedAt()).isEqualTo(clock.instant());
        org.assertj.core.api.Assertions.assertThat(revisions.getFirst().getValues().minimumBattery()).isEqualTo(30);
        org.assertj.core.api.Assertions.assertThat(revisions.getLast().getValues().minimumBattery()).isEqualTo(10);
    }

    @Test void successfulSaveThenInvalidDraftDoesNotShowOldSuccess(Page page) {
        open(page);
        saveBattery(page);
        edit(page, "Minimum battery");
        page.getByLabel("Minimum battery (%)").fill("101");
        assertThat(page.getByText("Minimum battery saved. New trips will use it.", new Page.GetByTextOptions().setExact(true))).hasCount(0);
        save(page);
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("The minimum battery must be between 0 and 100.");
        assertThat(page.getByText("Minimum battery saved. New trips will use it.", new Page.GetByTextOptions().setExact(true))).hasCount(0);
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
        edit(page, "Deposit");
        page.getByLabel("Deposit (EUR)").fill("0");
        save(page);
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Rules service unavailable");
        assertThat(page.getByText("Minimum battery saved. New trips will use it.", new Page.GetByTextOptions().setExact(true))).hasCount(0);
        assertThat(page.getByLabel("Deposit (EUR)")).hasValue("0");
        org.assertj.core.api.Assertions.assertThat(rules.count()).isEqualTo(2);
    }

    @Test void successfulSaveThenInvalidRoleRuleDoesNotShowOldSuccess(Page page) {
        open(page);
        saveBattery(page);
        edit(page, "Max trip time");
        page.getByLabel("Max trip time for Worker (minutes)").fill("0");
        save(page);
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Max trip time must be at least 1 minute.");
        assertThat(page.getByText("Minimum battery saved. New trips will use it.", new Page.GetByTextOptions().setExact(true))).hasCount(0);
        org.assertj.core.api.Assertions.assertThat(rules.count()).isEqualTo(2);
    }

    private void saveBattery(Page page) {
        edit(page, "Minimum battery");
        page.getByLabel("Minimum battery (%)").fill("30");
        save(page);
        assertThat(page.getByText("Minimum battery saved. New trips will use it.", new Page.GetByTextOptions().setExact(true))).isVisible();
    }

    @Test void invalidBatteryCannotBeSavedAndTheDialogCanBeCancelled(Page page) {
        open(page);
        edit(page, "Minimum battery");
        page.getByLabel("Minimum battery (%)").fill("101");
        save(page);
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("The minimum battery must be between 0 and 100.");
        assertThat(page.getByLabel("Minimum battery (%)")).isFocused();
        org.assertj.core.api.Assertions.assertThat(page.getByRole(AriaRole.DIALOG).locator("form")
                        .evaluate("form => form.noValidate"))
                .as("Rules validation uses the dialog error area instead of native popups").isEqualTo(true);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel")).click();
        assertThat(page.getByRole(AriaRole.DIALOG)).isHidden();
        assertThat(rule(page, "Minimum battery")).containsText("10%");
        org.assertj.core.api.Assertions.assertThat(rules.count()).isEqualTo(1);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "Grace period,Grace period (minutes),1.5,The grace period must be a whole number.",
            "No-hub fee,No-hub fee (EUR),-0.01,The no-hub fee must be between 0 and 9999999999.99.",
            "Deposit,Deposit (EUR),'',Fill in the deposit."
    })
    void invalidFieldsShowOneMessageWithoutSaving(String name, String label, String value, String message, Page page) {
        open(page);
        edit(page, name);
        page.getByLabel(label).fill(value);
        save(page);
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
        edit(page, "Deposit");
        page.getByLabel("Deposit (EUR)").fill("0");
        save(page);
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Rules service unavailable");
        assertThat(page.getByLabel("Deposit (EUR)")).hasValue("0");
        page.unroute("**/api/rules");
        save(page);
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Deposit saved. New trips will use it.");
        assertThat(rule(page, "Deposit")).containsText("€0.00");
    }
}
