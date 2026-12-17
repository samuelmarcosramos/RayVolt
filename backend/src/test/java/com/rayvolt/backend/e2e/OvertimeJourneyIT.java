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
@Tag("PT-57")
class OvertimeJourneyIT extends RideJourneySupport {
    @ParameterizedTest @Tag("PT-57")
    @CsvSource({"1801,0,€0.00", "2100,0,€0.00", "2101,1,€0.50", "2160,1,€0.50", "2161,2,€1.00"})
    void savedOvertimeAppearsOnTripsPage(long seconds, int minutes, String charge, Page page) {
        open(page); start(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        advance(page, seconds);
        jdbc.sql("UPDATE scooter_state SET reading_at = :now WHERE scooter_id = :id")
                .param("now", NOW.plusSeconds(seconds)).param("id", scooterId).update();
        finish(page);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("My trips").setExact(true)).click();
        Locator trip = page.locator(".trip-card").first();
        String overtime = minutes == 0 ? "No charges applied" : minutes + " min overtime";
        assertThat(trip).containsText(overtime);
        assertThat(trip).containsText(charge);
        page.reload();
        assertThat(page.locator(".trip-card").first()).containsText(overtime);
        assertThat(page.locator(".trip-card").first()).containsText(charge);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Next").setExact(true))).isDisabled();
    }


    @Test @Tag("PT-57")
    void tripsPageExplainsEmptyHistoryAndRecoversFromLoadFailure(Page page) {
        open(page);
        page.route("**/api/trips?page=0", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(503).setContentType("application/problem+json").setBody("{}")));
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("My trips").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.ALERT)).containsText("Trips could not be loaded");
        page.unroute("**/api/trips?page=0");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Try again")).click();
        assertThat(page.getByText("No trips yet", new Page.GetByTextOptions().setExact(true))).isVisible();
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Previous").setExact(true))).isDisabled();
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Next").setExact(true))).isDisabled();
    }
}
