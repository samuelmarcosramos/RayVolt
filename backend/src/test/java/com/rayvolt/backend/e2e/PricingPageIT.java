package com.rayvolt.backend.e2e;

import com.microsoft.playwright.*;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import java.time.*;
import java.time.Clock;
import java.math.BigDecimal;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.convention.TestBean;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/", "spring.datasource.url=jdbc:h2:mem:pricing-page"})
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-101")
class PricingPageIT {
    @LocalServerPort int port;
    @Autowired ClientPricingRepository pricing;
    @Autowired UserAccountRepository users;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwords;
    @TestBean Clock clock;
    static Clock clock() { return Clock.fixed(Instant.parse("2026-12-08T12:00:00Z"), ZoneOffset.UTC); }
    @BeforeEach void reset() { pricing.save(new ClientPricing(new BigDecimal("0.10"), Instant.EPOCH, "system")); }
    private void open(Page page) {
        page.clock().setFixedTime(java.util.Date.from(clock.instant()));
        E2eLogin.serveAppRoutes(page, port);
        String email = E2eLogin.account(users, passwords, "admin@e2e.valdren.example", "synthetic-admin", Role.ADMIN, null);
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Pricing").setExact(true)).click();
        assertThat(page.getByLabel("Price per km (EUR)")).hasValue("0.10");
    }
    @Test void adminSavesNewPriceAndItSurvivesReload(Page page) {
        open(page);
        page.getByLabel("Price per km (EUR)").fill("0.20");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save price")).click();
        assertThat(page.getByRole(AriaRole.STATUS)).containsText("Price saved.");
        page.reload();
        assertThat(page.getByLabel("Price per km (EUR)")).hasValue("0.20");
        org.assertj.core.api.Assertions.assertThat(pricing.findById(1L).orElseThrow().getChangedBy())
                .isEqualTo(users.findByEmail("admin@e2e.valdren.example").orElseThrow().getId().toString());
    }
    @ParameterizedTest @ValueSource(strings = {"0", "-0.01", "0.001", ""})
    void invalidPriceShowsFormErrorWithoutSaving(String amount, Page page) {
        open(page);
        page.getByLabel("Price per km (EUR)").fill(amount);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save price")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).isVisible();
        assertThat(page.getByLabel("Price per km (EUR)")).isFocused();
        org.assertj.core.api.Assertions.assertThat(pricing.findById(1L).orElseThrow().getPricePerKm()).isEqualByComparingTo("0.10");
    }
    @Test void clientManagerCannotSeeOrOpenAdminPricing(Page page) {
        page.clock().setFixedTime(java.util.Date.from(clock.instant()));
        E2eLogin.as(page, port, Role.CLIENT_MANAGER, users, passwords);
        assertThat(page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Main"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Pricing").setExact(true))).hasCount(0);
        page.navigate("http://localhost:" + port + "/pricing");
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Your role does not have access to this page.");
        assertThat(page.getByLabel("Price per km (EUR)")).hasCount(0);
    }
    @Test void failedSavePreservesDraftAndCanBeRetried(Page page) {
        open(page);
        page.route("**/api/pricing", route -> {
            if (route.request().method().equals("PUT")) route.fulfill(new Route.FulfillOptions().setStatus(503)
                    .setContentType("application/problem+json").setBody("{\"detail\":\"Pricing service unavailable\"}"));
            else route.resume();
        });
        page.getByLabel("Price per km (EUR)").fill("0.25");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save price")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Pricing service unavailable");
        assertThat(page.getByLabel("Price per km (EUR)")).hasValue("0.25");
        page.unroute("**/api/pricing");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save price")).click();
        assertThat(page.getByRole(AriaRole.STATUS)).containsText("Price saved.");
    }
}
