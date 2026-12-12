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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.LocalTime;
import java.util.Locale;
import java.util.Set;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/", "spring.datasource.url=jdbc:h2:mem:scooter-types"})
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-51")
class ScooterTypesPageIT {
    @LocalServerPort int port;
    @Autowired TripPolicyRepository policies;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void everyRoleMayUseEveryType() {
        for (RiderCategory category : RiderCategory.values()) {
            policies.save(new TripPolicy(category, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon", 30,
                    Set.of("standard", "cargo", "patrol")));
        }
    }

    private void openRules(Page page) {
        E2eLogin.as(page, port, Role.CLIENT_MANAGER, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Rules").setExact(true)).click();
        edit(page, "scooter types");
        assertThat(page.getByLabel("Cargo scooters for Security guard")).isChecked();
    }

    private void edit(Page page, String rule) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Edit " + rule)).click();
        assertThat(page.getByRole(AriaRole.DIALOG)).isVisible();
    }

    private void save(Page page) {
        page.getByRole(AriaRole.DIALOG).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save")
                .setExact(true)).click();
    }

    private void onlyTypes(RiderCategory category, String... types) {
        TripPolicy policy = policies.findById(category).orElseThrow();
        policy.changeTypes(Set.of(types));
        policies.save(policy);
    }

    private void logInAsRider(Page page, RiderCategory category) {
        String email = category.name().toLowerCase(Locale.ROOT) + ".types@e2e.valdren.example";
        jdbc.sql("DELETE FROM trip_riders WHERE id IN (SELECT id FROM users WHERE email = :email)")
                .param("email", email).update();
        E2eLogin.account(users, passwords, email, Role.USER, null);
        Long id = users.findByEmail(email).orElseThrow().getId();
        jdbc.sql("INSERT INTO trip_riders (id, category, enabled) VALUES (:id, :category, TRUE)")
                .param("id", id).param("category", category.name()).update();
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
    }

    private Locator typePills(Page page) {
        return page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Filter by scooter type"))
                .getByRole(AriaRole.BUTTON);
    }

    @Test
    void clientManagerChoosesTheScooterTypesOfOneRole(Page page) {
        openRules(page);

        page.getByLabel("Cargo scooters for Security guard").uncheck();
        save(page);

        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Scooter types saved. It applies to bookings and new trips.");
        assertThat(page.getByRole(AriaRole.LIST, new Page.GetByRoleOptions().setName("Rules per role"))
                .getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText("Scooter types")))
                .containsText("Security guardStandard, Patrol");
        assertThat(policies.findById(RiderCategory.SECURITY_GUARD).orElseThrow().getAllowedTypes())
                .containsExactly("standard", "patrol");
        assertThat(policies.findById(RiderCategory.WORKER).orElseThrow().getAllowedTypes())
                .as("Other roles unchanged").containsExactly("standard", "cargo", "patrol");
        page.reload();
        edit(page, "scooter types");
        assertThat(page.getByLabel("Cargo scooters for Security guard")).not().isChecked();
        assertThat(page.getByLabel("Patrol scooters for Security guard")).isChecked();
        assertThat(page.getByLabel("Cargo scooters for Worker")).isChecked();
    }

    @Test
    void aRoleCannotBeLeftWithoutAnyType(Page page) {
        openRules(page);

        page.getByLabel("Standard scooters for Visitor").uncheck();
        page.getByLabel("Cargo scooters for Visitor").uncheck();
        page.getByLabel("Patrol scooters for Visitor").uncheck();
        save(page);

        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Choose at least one scooter type for Visitor.");
        assertThat(policies.findById(RiderCategory.VISITOR).orElseThrow().getAllowedTypes())
                .containsExactly("standard", "cargo", "patrol");
    }

    @Test
    void aRiderWithEveryTypeSeesAllThePills(Page page) {
        logInAsRider(page, RiderCategory.WORKER);

        assertThat(typePills(page)).hasCount(4);
        assertThat(typePills(page)).containsText(new String[] {"All", "Standard", "Cargo", "Patrol"});
    }

    @Test
    void aRiderWithSomeTypesSeesOnlyThoseAndAll(Page page) {
        onlyTypes(RiderCategory.SECURITY_GUARD, "standard", "patrol");
        logInAsRider(page, RiderCategory.SECURITY_GUARD);

        assertThat(typePills(page)).hasCount(3);
        assertThat(typePills(page)).containsText(new String[] {"All", "Standard", "Patrol"});
    }

    @Test
    void aRiderWithOneTypeSeesOnlyThatPill(Page page) {
        onlyTypes(RiderCategory.SECURITY_GUARD, "patrol");
        logInAsRider(page, RiderCategory.SECURITY_GUARD);

        assertThat(typePills(page)).hasCount(1);
        assertThat(typePills(page)).containsText(new String[] {"Patrol"});
        assertThat(typePills(page)).hasAttribute("aria-pressed", "true");
    }
}
