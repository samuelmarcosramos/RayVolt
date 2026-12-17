package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-24")
class RoleMenusIT {
    @LocalServerPort int port;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;

    @ParameterizedTest(name = "{0} sees {1}")
    @CsvSource(delimiter = ';', value = {
            "USER;           Home,My trips,Company card,Find a scooter;  /fleet",
            "OPERATOR;       Home,Fleet,Hubs,Revenue;      /availability",
            "TECHNICIAN;     Home,Fleet,Technician tickets; /hubs",
            "CLIENT_MANAGER; Home,Fleet,Metrics,Rules,Billing,KPIs; /hubs",
            "ADMIN;          Home,Metrics,Accounts,Pricing; /fleet"})
    void eachRoleSeesOnlyItsOwnMenuAndPages(Role role, String menu, String forbiddenPage, Page page) {
        E2eLogin.as(page, port, role, users, passwords);
        assertThat(page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Main"))
                .getByRole(AriaRole.LINK)).hasText(menu.split(","));

        page.navigate("http://localhost:" + port + forbiddenPage);
        assertThat(page.getByRole(AriaRole.ALERT)).hasText("Your role does not have access to this page.");
    }

    @Test
    void anExpiredOrRejectedTokenLogsTheUserOut(Page page) {
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        page.evaluate("() => { const s = JSON.parse(localStorage.getItem('rayvolt.session'));"
                + " s.token = 'tampered'; localStorage.setItem('rayvolt.session', JSON.stringify(s)); }");
        page.navigate("http://localhost:" + port + "/hubs");
        assertThat(page).hasURL("http://localhost:" + port + "/login");
    }
}
