package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.TripPolicy;
import com.rayvolt.backend.repository.TripPolicyRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Set;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/", "spring.datasource.url=jdbc:h2:mem:max-trip-time"})
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-49")
class MaxTripTimePageIT {
    @LocalServerPort int port;
    @Autowired TripPolicyRepository policies;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;

    @BeforeEach
    void everyRoleHasThirtyMinutes() {
        for (RiderCategory category : RiderCategory.values()) {
            policies.save(new TripPolicy(category, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon", 10, 30,
                    new BigDecimal("0.50"), Set.of("Standard")));
        }
    }

    private void openRules(Page page) {
        E2eLogin.as(page, port, Role.CLIENT_MANAGER, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Rules").setExact(true)).click();
        assertThat(page.getByLabel("Max trip time for Visitor (minutes)")).hasValue("30");
    }

    private int storedMax(RiderCategory category) {
        return policies.findById(category).orElseThrow().getMaxMinutes();
    }

    @Test
    void clientManagerSetsTheMaxTripTimeOfOneRoleOnTheRulesPage(Page page) {
        openRules(page);
        page.getByLabel("Max trip time for Visitor (minutes)").fill("45");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save max trip time for Visitor")).click();
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Max trip time for Visitor saved. New trips will use it.");
        assertThat(storedMax(RiderCategory.VISITOR)).as("Saved max time").isEqualTo(45);
        assertThat(storedMax(RiderCategory.WORKER)).as("Other roles unchanged").isEqualTo(30);

        page.reload();
        assertThat(page.getByLabel("Max trip time for Visitor (minutes)")).hasValue("45");
        assertThat(page.getByLabel("Max trip time for Worker (minutes)")).hasValue("30");
    }

    @Test
    void zeroMinutesCannotBeSaved(Page page) {
        openRules(page);
        Locator visitor = page.getByLabel("Max trip time for Visitor (minutes)");
        visitor.fill("0");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save max trip time for Visitor")).click();
        assertThat((Boolean) visitor.evaluate("input => input.validity.rangeUnderflow"))
                .as("The browser blocks a max time below 1 minute").isTrue();
        assertThat(storedMax(RiderCategory.VISITOR)).as("Max time unchanged").isEqualTo(30);
    }
}
