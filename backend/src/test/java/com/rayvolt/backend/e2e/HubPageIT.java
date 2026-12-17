package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Page;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.service.FleetService;
import com.rayvolt.backend.model.HubDetails;
import com.rayvolt.backend.service.HubService;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-33")
class HubPageIT {
    @LocalServerPort int port;
    @Autowired private UserAccountRepository users;
    @Autowired private PasswordEncoder passwords;
    @Autowired HubService hubs;
    @Autowired FleetService fleet;

    @Test
    void operatorCreatesAndEditsHubFromNavbarWithOccupancyValidation(Page page) {
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Hubs").setExact(true)).click();
        assertThat(page).hasURL("http://localhost:" + port + "/hubs");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add hub")).click();
        assertThat(page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true))).isFocused();
        page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true)).fill("Browser gate");
        page.getByLabel("Department").fill("Security");
        page.getByLabel("Capacity").fill("3");
        page.getByLabel("Latitude").fill("40.6");
        page.getByLabel("Longitude").fill("-8.7");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save hub")).click();
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Hub saved.");
        assertThat(page.getByText("Browser gate", new Page.GetByTextOptions().setExact(true))).isVisible();
        Long id = hubs.list().stream().filter(h -> h.getName().equals("Browser gate")).findFirst().orElseThrow().getId();
        fleet.add("Standard", id);
        fleet.add("Standard", id);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Edit Browser gate")).click();
        assertThat(page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true))).isFocused();
        page.getByLabel("Capacity").fill("1");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save hub")).click();
        assertThat(page.getByRole(AriaRole.ALERT)).containsText("current scooter count (2)");
        assertThat(page.getByLabel("Capacity")).hasValue("1");
        page.getByLabel("Capacity").fill("2");
        page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true)).fill("Updated browser gate");
        page.getByLabel("Department").fill("Logistics");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save hub")).click();
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Hub saved.");
        page.navigate("http://localhost:" + port + "/");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Hubs").setExact(true)).click();
        assertThat(page.getByText("Updated browser gate", new Page.GetByTextOptions().setExact(true))).isVisible();
        assertThat(page.getByText("Logistics · Capacity: 2")).isVisible();
    }

    /** Bug 9: a double click on Save hub sends one request and creates one hub. */
    @Test
    void aDoubleClickOnSaveHubSendsOneRequest(Page page) {
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        page.navigate("http://localhost:" + port + "/hubs");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add hub")).click();
        assertThat(page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true))).isFocused();
        page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true)).fill("Double click gate");
        page.getByLabel("Department").fill("Security");
        page.getByLabel("Capacity").fill("3");
        page.getByLabel("Latitude").fill("40.6");
        page.getByLabel("Longitude").fill("-8.7");
        AtomicInteger posts = new AtomicInteger();
        page.onRequest(request -> {
            if (request.method().equals("POST") && request.url().endsWith("/api/hubs")) posts.incrementAndGet();
        });
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save hub")).dblclick();
        assertThat(page.getByRole(AriaRole.STATUS)).hasText("Hub saved.");
        org.assertj.core.api.Assertions.assertThat(posts.get()).as("POST /api/hubs requests").isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(hubs.list().stream()
                .filter(hub -> hub.getName().equals("Double click gate"))).hasSize(1);
    }

    /** Bug 10: a long department and a big capacity wrap in the hub card instead of being cut off. */
    @Test
    void theHubCardShowsTheWholeCapacity(Page page) {
        hubs.add(new HubDetails("Wide gate", "Logistics, maintenance and external contractors of the north yard",
                2147483647, 40.61, -8.71));
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        page.navigate("http://localhost:" + port + "/hubs");
        var card = page.locator(".hub-tile").filter(new com.microsoft.playwright.Locator.FilterOptions().setHasText("Wide gate"));
        var meta = card.locator(".hub-tile-meta");
        assertThat(meta).containsText("Capacity: 2147483647");
        org.assertj.core.api.Assertions.assertThat((Boolean) meta.evaluate("el => el.scrollWidth <= el.clientWidth"))
                .as("the capacity line is not cut off").isTrue();
        var load = card.locator(".hub-load-text");
        org.assertj.core.api.Assertions.assertThat((Boolean) load.evaluate("el => el.scrollWidth <= el.clientWidth"))
                .as("the load text is not cut off").isTrue();
    }
}

