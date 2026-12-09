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
        "spring.web.resources.static-locations=file:../frontend/dist/", "spring.datasource.url=jdbc:h2:mem:allowed-hours"})
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-50")
class AllowedHoursPageIT {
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

    private TripPolicy stored(RiderCategory category) {
        return policies.findById(category).orElseThrow();
    }

    @Test
    void clientManagerSetsTheHoursOfOneRoleOnTheRulesPage(Page page) {
        openRules(page);
        assertThat(page.getByLabel("Start hour for Worker")).hasValue("00:00");
        page.getByLabel("Start hour for Worker").fill("08:00");
        page.getByLabel("End hour for Worker").fill("18:00");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save allowed hours for Worker")).click();
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Allowed hours for Worker saved.");
        assertThat(stored(RiderCategory.WORKER).getAllowedFrom()).isEqualTo(LocalTime.of(8, 0));
        assertThat(stored(RiderCategory.WORKER).getAllowedUntil()).isEqualTo(LocalTime.of(18, 0));
        assertThat(stored(RiderCategory.VISITOR).getAllowedFrom()).as("Other roles unchanged").isEqualTo(LocalTime.MIN);

        page.reload();
        assertThat(page.getByLabel("Start hour for Worker")).hasValue("08:00");
        assertThat(page.getByLabel("End hour for Worker")).hasValue("18:00");
        assertThat(page.getByLabel("Start hour for Visitor")).hasValue("00:00");
    }

    @Test
    void anEmptyEndHourCannotBeSaved(Page page) {
        openRules(page);
        Locator end = page.getByLabel("End hour for Worker");
        page.getByLabel("Start hour for Worker").fill("08:00");
        end.fill("");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save allowed hours for Worker")).click();
        assertThat((Boolean) end.evaluate("input => input.validity.valueMissing"))
                .as("The browser asks for the end hour").isTrue();
        assertThat(stored(RiderCategory.WORKER).getAllowedFrom()).as("Hours unchanged").isEqualTo(LocalTime.MIN);
    }
}
