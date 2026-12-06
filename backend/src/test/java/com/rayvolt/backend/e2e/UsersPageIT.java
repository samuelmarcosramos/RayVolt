package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-10")
class UsersPageIT {
    @LocalServerPort int port;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;

    private void fillAccount(Page page, String name, String email, String role) {
        page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true)).fill(name);
        page.getByLabel("Email", new Page.GetByLabelOptions().setExact(true)).fill(email);
        page.getByLabel("Initial password").fill(E2eLogin.PASSWORD);
        page.getByLabel("Role", new Page.GetByLabelOptions().setExact(true)).selectOption(role);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account")).click();
    }

    private void logOut(Page page) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out")).click();
    }

    @Test
    void adminCreatesAnAccountThatCanLogInAndADuplicateEmailIsRejected(Page page) {
        E2eLogin.as(page, port, Role.ADMIN, users, passwords);
        assertThat(page).hasURL("http://localhost:" + port + "/users");
        users.findByEmail("new.tech@e2e.valdren.example").ifPresent(users::delete);

        fillAccount(page, "New Technician", "new.tech@e2e.valdren.example", "TECHNICIAN");
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Account created.");
        Locator list = page.getByRole(AriaRole.LIST, new Page.GetByRoleOptions().setName("Accounts"));
        assertThat(list).containsText("new.tech@e2e.valdren.example");
        assertThat(page.getByLabel("Role for new.tech@e2e.valdren.example")).hasValue("TECHNICIAN");

        fillAccount(page, "Someone Else", "NEW.TECH@e2e.valdren.example", "USER");
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("An account with this email already exists");

        logOut(page);
        E2eLogin.submit(page, port, "new.tech@e2e.valdren.example", E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
    }

    @Test
    void roleChangedByTheAdminAppliesAtTheNextLogin(Page page) {
        String email = E2eLogin.account(users, passwords, "promoted@e2e.valdren.example", Role.USER, null);
        E2eLogin.as(page, port, Role.ADMIN, users, passwords);
        page.getByLabel("Role for " + email).selectOption("OPERATOR");
        assertThat(page.getByRole(AriaRole.STATUS)).containsText("applies at their next login");

        logOut(page);
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
        assertThat(page).hasURL("http://localhost:" + port + "/fleet");
    }

    @Test
    void otherRolesDoNotSeeAccountsAndAreDeniedThePage(Page page) {
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        assertThat(page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Accounts"))).hasCount(0);
        page.navigate("http://localhost:" + port + "/users");
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Your role does not have access to this page.");
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account"))).hasCount(0);
    }
}
