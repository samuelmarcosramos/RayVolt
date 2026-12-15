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
@Tag("PT-1164")
class TabTitleIT {
    @LocalServerPort int port;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;

    @Test
    void theLoginPageHasItsOwnTitle(Page page) {
        E2eLogin.serveAppRoutes(page, port);
        page.navigate("http://localhost:" + port + "/login");

        assertThat(page).hasTitle("Log in | RayVolt");
    }

    @Test
    void theTabTitleFollowsThePageOpenedFromTheMenu(Page page) {
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        assertThat(page).hasTitle("Fleet | RayVolt");

        menuLink(page, "Hubs").click();
        assertThat(page).hasTitle("Hubs | RayVolt");

        menuLink(page, "Home").click();
        assertThat(page).hasTitle("Home | RayVolt");
    }

    @Test
    void aRiderSeesTheMenuNameOfTheScooterPage(Page page) {
        E2eLogin.as(page, port, Role.USER, users, passwords);

        assertThat(page).hasTitle("Find a scooter | RayVolt");
    }

    private Locator menuLink(Page page, String name) {
        return page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Main"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }
}
