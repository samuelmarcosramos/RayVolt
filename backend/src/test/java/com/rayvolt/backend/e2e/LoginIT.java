package com.rayvolt.backend.e2e;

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
import java.time.LocalDate;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-9")
class LoginIT {
    @LocalServerPort int port;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;

    private String url(String path) { return "http://localhost:" + port + path; }

    private void expectLoginPage(Page page) {
        assertThat(page).hasURL(url("/login"));
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Log in"))).isVisible();
    }

    @Test
    void operatorLogsInAndLandsOnTheFleetPage(Page page) {
        String email = E2eLogin.account(users, passwords, "operator.login@e2e.valdren.example", Role.OPERATOR, null);
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
        assertThat(page).hasURL(url("/fleet"));
        assertThat(page.getByText("E2E operator")).isVisible();
    }

    @Test
    void userLogsInAndLandsOnFindAScooter(Page page) {
        String email = E2eLogin.account(users, passwords, "user.login@e2e.valdren.example", Role.USER, null);
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
        assertThat(page).hasURL(url("/availability"));
    }

    @Test
    void wrongPasswordShowsAnErrorAndKeepsTheUserLoggedOut(Page page) {
        String email = E2eLogin.account(users, passwords, "wrong.pass@e2e.valdren.example", Role.OPERATOR, null);
        E2eLogin.submit(page, port, email, "not-the-password");
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Invalid email or password");
        page.navigate(url("/fleet"));
        expectLoginPage(page);
    }

    @Test
    void accountWhoseEndDatePassedCannotLogIn(Page page) {
        String email = E2eLogin.account(users, passwords, "expired@e2e.valdren.example", Role.USER,
                LocalDate.now().minusDays(1));
        E2eLogin.submit(page, port, email, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("This account has expired");
        expectLoginPage(page);
    }

    @Test
    void afterLogoutProtectedPagesAskForLoginAgain(Page page) {
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out")).click();
        expectLoginPage(page);
        page.navigate(url("/hubs"));
        expectLoginPage(page);
        page.goBack();
        expectLoginPage(page);
    }
}
