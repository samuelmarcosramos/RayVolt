package com.rayvolt.backend.e2e;

import com.microsoft.playwright.*;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.RulesFixture;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.TripRulesRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** The client manager sets the speed limit of each zone on the Rules page and sees it on the map (PT-68). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/", "spring.datasource.url=jdbc:h2:mem:speed-limits"})
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-68")
class SpeedLimitsPageIT {
    private static final String YARD_LIMIT = "Speed limit for Production yard (km/h)";
    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired TripRulesRepository rules;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;

    @BeforeEach void seededLimits() {
        rules.deleteAll();
        rules.save(RulesFixture.defaults());
        jdbc.sql("UPDATE speed_zones SET speed_limit_kmh = 10 WHERE name IN ('Gate plaza', 'Production yard')").update();
        jdbc.sql("UPDATE speed_zones SET speed_limit_kmh = 15 WHERE name IN ('Loading docks', 'Office square')").update();
    }

    private Locator map(Page page) {
        return page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Valdren Works site map"));
    }

    private void open(Page page) {
        E2eLogin.serveAppRoutes(page, port);
        String email = E2eLogin.account(users, passwords, "zones@e2e.valdren.example", "synthetic-manager",
                Role.CLIENT_MANAGER, null);
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Rules").setExact(true)).click();
        assertThat(page.getByLabel(YARD_LIMIT)).hasValue("10");
    }

    private void saveYard(Page page, String value) {
        page.getByLabel(YARD_LIMIT).fill(value);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save speed limit for Production yard"))
                .click();
    }

    @Test void everyZoneAndItsLimitIsShownOnTheMap(Page page) {
        open(page);
        for (String label : new String[] {"Gate plaza · 10 km/h", "Production yard · 10 km/h",
                "Loading docks · 15 km/h", "Office square · 15 km/h"}) {
            assertThat(map(page).getByText(label, new Locator.GetByTextOptions().setExact(true))).isVisible();
        }
    }

    @Test void aNewLimitIsSavedAndShownOnTheMapAfterReload(Page page) {
        open(page);
        saveYard(page, "25");
        assertThat(page.getByText("Speed limit of Production yard saved: 25 km/h.")).isVisible();
        assertThat(map(page).getByText("Production yard · 25 km/h")).isVisible();
        page.reload();
        assertThat(page.getByLabel(YARD_LIMIT)).hasValue("25");
        assertThat(map(page).getByText("Production yard · 25 km/h")).isVisible();
        org.assertj.core.api.Assertions.assertThat(jdbc.sql(
                "SELECT speed_limit_kmh FROM speed_zones WHERE name = 'Production yard'").query(Integer.class).single())
                .isEqualTo(25);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "4,Speed limit must be between 5 and 25 km/h.",
            "26,Speed limit must be between 5 and 25 km/h.",
            "12.5,Speed limit must be a whole number of km/h.",
            "'',Fill in the speed limit."
    })
    void anInvalidLimitShowsTheRuleWithoutSaving(String value, String message, Page page) {
        open(page);
        saveYard(page, value);
        assertThat(page.getByText(message, new Page.GetByTextOptions().setExact(true))).isVisible();
        assertThat(page.getByLabel(YARD_LIMIT)).isFocused();
        assertThat(map(page).getByText("Production yard · 10 km/h")).isVisible();
        org.assertj.core.api.Assertions.assertThat(jdbc.sql(
                "SELECT speed_limit_kmh FROM speed_zones WHERE name = 'Production yard'").query(Integer.class).single())
                .as("Invalid limits are not saved").isEqualTo(10);
    }
}
