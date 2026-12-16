package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.LocalDate;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-11")
class TemporaryAccountsPageIT {
    private static final String EMAIL = "visitor@e2e.valdren.example";

    @LocalServerPort int port;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void removeTheVisitor() {
        jdbc.sql("DELETE FROM deposit_accounts WHERE rider_id IN (SELECT id FROM users WHERE email = :email)")
                .param("email", EMAIL).update();
        jdbc.sql("DELETE FROM trip_riders WHERE id IN (SELECT id FROM users WHERE email = :email)")
                .param("email", EMAIL).update();
        jdbc.sql("DELETE FROM users WHERE email = :email").param("email", EMAIL).update();
    }

    private void fillVisitor(Page page) {
        page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true)).fill("Vera Visitor");
        page.getByLabel("Email", new Page.GetByLabelOptions().setExact(true)).fill(EMAIL);
        page.getByLabel("Initial password").fill(E2eLogin.PASSWORD);
        E2eSelect.choose(page, "Role", "User");
        E2eSelect.choose(page, "Rider category", "Visitor");
    }

    @Test
    void adminRegistersAVisitorWithARequiredEndDateAndSeesTheDeposit(Page page) {
        E2eLogin.as(page, port, Role.ADMIN, users, passwords);
        fillVisitor(page);
        Locator endDate = page.getByLabel("End date", new Page.GetByLabelOptions().setExact(true));
        assertThat(endDate).hasAttribute("min", LocalDate.now().toString());
        Locator create = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account"));

        create.click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Fill in the end date.");
        assertThat(users.findByEmail(EMAIL)).as("Nothing is sent without an end date").isEmpty();

        String end = LocalDate.now().plusDays(30).toString();
        endDate.fill(end);
        create.click();
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Account created.");
        Locator visitor = page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText(EMAIL));
        assertThat(visitor).containsText("Visitor");
        assertThat(visitor).containsText("Ends " + end);
        assertThat(visitor).containsText("Pays deposit");
    }

    @Test
    void aWorkerNeedsNoEndDateAndPaysNoDeposit(Page page) {
        E2eLogin.as(page, port, Role.ADMIN, users, passwords);
        fillVisitor(page);
        E2eSelect.choose(page, "Rider category", "Worker");
        assertThat(page.getByText("End date (optional)")).isVisible();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account")).click();
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Account created.");
        Locator worker = page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText(EMAIL));
        assertThat(worker).containsText("Worker");
        assertThat(worker).not().containsText("Pays deposit");
    }

    /** Bug 6: a contractor without an end date is told what is missing and stays a contractor. */
    @Test
    void aContractorWithoutAnEndDateIsToldToFillItAndStaysAContractor(Page page) {
        E2eLogin.as(page, port, Role.ADMIN, users, passwords);
        fillVisitor(page);
        E2eSelect.choose(page, "Rider category", "Contractor");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Fill in the end date.");
        assertThat(E2eSelect.dropdown(page, "Rider category")).containsText("Contractor");
        assertThat(users.findByEmail(EMAIL)).as("Nothing is sent without an end date").isEmpty();
    }
}

