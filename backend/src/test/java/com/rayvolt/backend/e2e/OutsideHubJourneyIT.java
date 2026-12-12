package com.rayvolt.backend.e2e;

import com.rayvolt.backend.support.TestRiders;
import com.microsoft.playwright.*;
import com.microsoft.playwright.junit.*;
import com.microsoft.playwright.options.*;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.StubScooterGateway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/",
        "spring.datasource.url=jdbc:h2:mem:ride-journey", "rayvolt.bookings.expiry-enabled=false"})
@UsePlaywright(RideJourneyIT.NoAnimations.class)
@Tag("PT-58")
class OutsideHubJourneyIT extends RideJourneySupport {
    @Autowired UserAccountRepository users;
    @Autowired com.rayvolt.backend.service.TelemetryService telemetry;
    @ParameterizedTest @Tag("PT-58")
    @CsvSource({"OUTSIDE_HUB,€5.00,Outside hub", "AT_HUB,€0.00,At hub"})
    void outsideHubChargeIsSavedInHistoryAndTheOperatorSeesTheTelemetryPosition(
            PositionStatus position, String charge, String location, Page page) {
        open(page); start(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        try (BrowserContext operatorContext = page.context().browser().newContext()) {
            Page operator = operatorContext.newPage();
            operator.clock().setFixedTime(Date.from(NOW));
            E2eLogin.as(operator, port, Role.OPERATOR, users, passwords);
            operator.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();
            Locator fleetRow = operator.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHas(
                    operator.getByRole(AriaRole.ROWHEADER, new Page.GetByRoleOptions().setName("#" + scooterId).setExact(true))));
            assertThat(operator.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText("Live"))).isVisible();
            assertThat(fleetRow).containsText("In use");
            assertThat(fleetRow).containsText("At hub");
            operator.evaluate("() => { window.pt58Document = true }");
            advance(page, 600);
            operator.clock().setFixedTime(Date.from(NOW.plusSeconds(600)));
            // Outside telemetry can still carry the previous hub id; its position status is authoritative.
            telemetry.record(new TelemetryReading(scooterId, NOW.plusSeconds(600), 80, true, 0,
                    hubId, 40, -8, position, false));
            assertThat(fleetRow).containsText(location);
            finish(page);
            assertThat(fleetRow).containsText("Available");
            assertThat(fleetRow).containsText(location);
            org.assertj.core.api.Assertions.assertThat(operator.evaluate("() => window.pt58Document")).isEqualTo(true);
            page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Trips").setExact(true)).click();
            Locator trips = page.getByRole(AriaRole.TABLE);
            // Data cells: started, ended, extra minutes, overtime, outside-hub, speeding.
            Locator outsideHubCell = trips.getByRole(AriaRole.ROW).nth(1).getByRole(AriaRole.CELL).nth(4);
            assertThat(trips.getByRole(AriaRole.COLUMNHEADER, new Locator.GetByRoleOptions().setName("Outside-hub charge"))).isVisible();
            assertThat(outsideHubCell).hasText(charge);
            page.reload();
            assertThat(outsideHubCell).hasText(charge);
            operator.reload();
            assertThat(fleetRow).containsText(location);
            assertThat(fleetRow).containsText("Available");
        }
    }
}
