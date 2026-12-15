package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.UserAccountRepository;
import com.rayvolt.backend.service.FleetService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/", "spring.datasource.url=jdbc:h2:mem:fleet-management"})
@UsePlaywright(FleetDashboardIT.NoAnimations.class)
@Tag("PT-32")
@Tag("PT-34")
class FleetManagementIT {
    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired FleetService fleet;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;
    @TestBean Clock clock;
    static Clock clock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
    private Long mainGate;
    private Long warehouse;

    @BeforeEach
    void emptyFleet() {
        for (String table : new String[] {"trip_bookings", "trips", "maintenance_tickets", "scooter_state_history",
                "scooter_state", "scooters"}) jdbc.sql("DELETE FROM " + table).update();
        jdbc.sql("UPDATE hubs SET capacity = 20").update();
        mainGate = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        warehouse = jdbc.sql("SELECT id FROM hubs WHERE name = 'Warehouse'").query(Long.class).single();
    }

    @Test
    void operatorAddsEditsAndConfirmsRetirementAndAnotherPageUpdatesLive(Page page) {
        open(page, Role.OPERATOR);
        try (Page observer = page.context().newPage()) {
            observer.clock().setFixedTime(java.util.Date.from(NOW));
            E2eLogin.serveAppRoutes(observer, port);
            observer.navigate("http://localhost:" + port + "/fleet");
            assertThat(observer.getByText("Live", new Page.GetByTextOptions().setExact(true))).isVisible();
            observer.evaluate("() => { window.fleetDocument = true }");
            button(page, "Add scooter").click();
            button(page, "Save scooter").click();
            assertThat(dialog(page).getByRole(AriaRole.ALERT)).hasText("Choose the hub.");
            E2eSelect.choose(page, "Scooter type", "Cargo");
            E2eSelect.choose(page, "Scooter hub", "Main Gate");
            assertThat(dialog(page).getByRole(AriaRole.ALERT)).hasCount(0);
            page.screenshot(new Page.ScreenshotOptions().setPath(java.nio.file.Path.of("target/fleet-management-dialog.png")));
            button(page, "Save scooter").click();
            assertThat(dialog(page)).not().isVisible();
            Long id = jdbc.sql("SELECT id FROM scooters").query(Long.class).single();
            assertThat(row(observer, id)).containsText("Cargo");
            assertThat(row(observer, id)).containsText("Available");
            page.screenshot(new Page.ScreenshotOptions().setPath(java.nio.file.Path.of("target/fleet-management-dashboard.png")).setFullPage(true));
            button(page, "Edit scooter #" + id).click();
            E2eSelect.choose(page, "Scooter type", "Patrol");
            E2eSelect.choose(page, "Scooter hub", "Warehouse");
            button(page, "Save scooter").click();
            assertThat(row(observer, id)).containsText("Patrol");
            assertThat(row(observer, id)).containsText("Warehouse");
            button(page, "Retire scooter #" + id).click();
            assertThat(dialog(page)).containsText("Retiring is permanent");
            button(page, "Cancel").click();
            assertThat(row(page, id)).isVisible();
            org.assertj.core.api.Assertions.assertThat(fleet.get(id).getStatus()).isEqualTo(ScooterStatus.AVAILABLE);
            button(page, "Retire scooter #" + id).click();
            dialog(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Retire scooter").setExact(true)).click();
            assertThat(row(page, id)).hasCount(0);
            assertThat(row(observer, id)).hasCount(0);
            org.assertj.core.api.Assertions.assertThat(observer.evaluate("() => window.fleetDocument")).isEqualTo(true);
            button(page, "State history for retired scooter #" + id).click();
            assertThat(dialog(page)).containsText("Available → Retired");
            assertThat(dialog(page).getByRole(AriaRole.LISTITEM)).hasCount(2);
            org.assertj.core.api.Assertions.assertThat(fleet.get(id).getStatus()).isEqualTo(ScooterStatus.RETIRED);
            org.assertj.core.api.Assertions.assertThat(fleet.history(id)).extracting(ScooterStateChange::getToStatus)
                    .containsExactly(ScooterStatus.AVAILABLE, ScooterStatus.RETIRED);
        }
    }

    @Test
    void operatorSeesFullHubErrorsForAddingAndMovingWithoutLosingTheForm(Page page) {
        Long id = fleet.add("Standard", mainGate).getId();
        fleet.add("Cargo", warehouse);
        jdbc.sql("UPDATE hubs SET capacity = 1 WHERE id = :id").param("id", warehouse).update();
        open(page, Role.OPERATOR);
        button(page, "Add scooter").click();
        E2eSelect.choose(page, "Scooter hub", "Warehouse");
        button(page, "Save scooter").click();
        assertThat(dialog(page).getByRole(AriaRole.ALERT)).hasText("Destination hub is full");
        button(page, "Cancel").click();
        button(page, "Edit scooter #" + id).click();
        E2eSelect.choose(page, "Scooter hub", "Warehouse");
        button(page, "Save scooter").click();
        assertThat(dialog(page).getByRole(AriaRole.ALERT)).hasText("Destination hub is full");
        assertThat(E2eSelect.dropdown(page, "Scooter hub")).containsText("Warehouse");
        org.assertj.core.api.Assertions.assertThat(fleet.get(id).getHubId()).isEqualTo(mainGate);
    }

    @ParameterizedTest
    @EnumSource(value = ScooterStatus.class, names = {"RESERVED", "IN_USE"})
    void protectedScootersShowEditAndRetirementRefusals(ScooterStatus status, Page page) {
        Long id = fleet.add("Standard", mainGate).getId();
        fleet.changeStatus(id, status, StateChangeCause.USER);
        open(page, Role.OPERATOR);
        button(page, "Edit scooter #" + id).click();
        E2eSelect.choose(page, "Scooter type", "Cargo");
        button(page, "Save scooter").click();
        assertThat(dialog(page).getByRole(AriaRole.ALERT)).containsText("cannot be changed");
        button(page, "Cancel").click();
        button(page, "Retire scooter #" + id).click();
        dialog(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Retire scooter").setExact(true)).click();
        assertThat(dialog(page).getByRole(AriaRole.ALERT)).containsText("Cannot change scooter state");
        org.assertj.core.api.Assertions.assertThat(fleet.get(id).getStatus()).isEqualTo(status);
    }

    @Test
    void operatorChangesMaintenanceStateAndReadsHistoryWithTimeAndCause(Page page) {
        Long id = fleet.add("Standard", mainGate).getId();
        open(page, Role.OPERATOR);
        button(page, "Send to maintenance scooter #" + id).click();
        dialog(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Send to maintenance").setExact(true)).click();
        assertThat(row(page, id)).containsText("Maintenance");
        button(page, "Return to available scooter #" + id).click();
        dialog(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Return to available").setExact(true)).click();
        assertThat(row(page, id)).containsText("Available");
        button(page, "State history for scooter #" + id).click();
        assertThat(dialog(page).getByRole(AriaRole.LISTITEM)).hasCount(3);
        assertThat(dialog(page)).containsText("Available → Maintenance");
        assertThat(dialog(page)).containsText("Maintenance → Available");
        assertThat(dialog(page).locator("time")).hasCount(3);
        assertThat(dialog(page).locator("time").first()).hasAttribute("datetime", NOW.toString());
        assertThat(dialog(page).getByText("Cause: Operator", new Locator.GetByTextOptions().setExact(true))).hasCount(3);
    }

    @Test
    void staleMaintenanceConfirmationShowsTheServerRefusal(Page page) {
        Long id = fleet.add("Standard", mainGate).getId();
        open(page, Role.OPERATOR);
        button(page, "Send to maintenance scooter #" + id).click();
        fleet.changeStatus(id, ScooterStatus.MAINTENANCE, StateChangeCause.TELEMETRY);
        dialog(page).getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Send to maintenance").setExact(true)).click();
        assertThat(dialog(page).getByRole(AriaRole.ALERT)).containsText("Cannot change scooter state");
        org.assertj.core.api.Assertions.assertThat(fleet.history(id)).hasSize(2);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"TECHNICIAN", "CLIENT_MANAGER"})
    void fleetReadersCanReadHistoryButHaveNoManagementActions(Role role, Page page) {
        Long id = fleet.add("Standard", mainGate).getId();
        open(page, role);
        assertThat(button(page, "Add scooter")).hasCount(0);
        assertThat(button(page, "Edit scooter #" + id)).hasCount(0);
        assertThat(button(page, "Retire scooter #" + id)).hasCount(0);
        assertThat(button(page, "Send to maintenance scooter #" + id)).hasCount(0);
        button(page, "State history for scooter #" + id).click();
        assertThat(dialog(page)).containsText("Created → Available");
    }

    private void open(Page page, Role role) {
        page.clock().setFixedTime(java.util.Date.from(NOW));
        E2eLogin.as(page, port, role, users, passwords);
        if (role == Role.TECHNICIAN) page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Fleet").setExact(true))).isVisible();
    }
    private Locator dialog(Page page) { return page.getByRole(AriaRole.DIALOG); }
    private Locator button(Page page, String name) { return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true)); }
    private Locator row(Page page, Long id) { return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHas(
            page.getByRole(AriaRole.ROWHEADER, new Page.GetByRoleOptions().setName("#" + id).setExact(true)))); }
}
