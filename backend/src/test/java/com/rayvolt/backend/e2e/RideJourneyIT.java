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
@Tag("PT-15") @Tag("PT-16") @Tag("PT-17") @Tag("PT-84")
class RideJourneyIT extends RideJourneySupport {
    @Test void bookingCountdownSurvivesRefreshAndCancellationIsFree(Page page) {
        open(page);
        book(page).click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your booking"))).isVisible();
        assertThat(page.getByLabel("Time left on booking")).hasText("10:00");
        assertThat(mapHub(page)).hasAttribute("title", "Main Gate, 0 available scooters");
        advance(page, 5);
        assertThat(page.getByLabel("Time left on booking")).hasText("9:55");
        page.reload();
        assertThat(page.getByLabel("Time left on booking")).hasText("9:55");
        assertThat(page).hasURL(java.util.regex.Pattern.compile(".*[?&]hub=" + hubId + "(?:&.*)?$"));
        assertThat(mapHub(page)).isVisible();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel booking")).click();
        assertThat(page.getByText("Booking cancelled at no cost.")).isVisible();
        assertThat(mapHub(page)).hasAttribute("title", "Main Gate, 1 available scooter");
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT COUNT(*) FROM deposit_holds").query(Integer.class).single()).isZero();
    }

    @Test void bookedRideCanStartAndEndWithSavedSummary(Page page) {
        open(page);
        book(page).click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start booked scooter")).click();
        confirmStart(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        advance(page, 120);
        jdbc.sql("UPDATE scooter_state SET reading_at = :now, odometer_km = 1.25 WHERE scooter_id = :id")
                .param("now", NOW.plusSeconds(120)).param("id", scooterId).update();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("End trip").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.DIALOG).getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Keep riding"))).isFocused();
        page.keyboard().press("Escape");
        assertThat(page.getByRole(AriaRole.DIALOG)).not().isVisible();
        finish(page);
        Locator summary = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Trip complete"));
        assertThat(summary).containsText("2 min 0 s");
        assertThat(summary).containsText("1.25 km");
        assertThat(summary).containsText("€0.00");
        page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("target/ride-journey-desktop.png")).setFullPage(true));
    }

    @Test void outsideHubAndOvertimeChargesAreShown(Page page) {
        open(page); start(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        advance(page, 2101);
        jdbc.sql("UPDATE scooter_state SET reading_at = :now, position_status = 'OUTSIDE_HUB', hub_id = NULL WHERE scooter_id = :id")
                .param("now", NOW.plusSeconds(2101)).param("id", scooterId).update();
        finish(page);
        Locator summary = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Trip complete"));
        assertThat(summary).containsText("Overtime (1 min)");
        assertThat(summary).containsText("€0.50");
        assertThat(summary).containsText("€5.00");
        assertThat(summary).containsText("€5.50");
    }

    @ParameterizedTest
    @CsvSource({"battery,Battery must be at least 10%", "hours,Scooter use is allowed from", "type,cannot use scooter type", "deposit,Deposit hold failed"})
    void refusalReasonIsVisibleWithoutAnActiveTrip(String kind, String message, Page page) {
        open(page);
        assertThat(book(page)).isEnabled();
        switch (kind) {
            case "battery" -> jdbc.sql("UPDATE scooter_state SET battery = 9 WHERE scooter_id = :id").param("id", scooterId).update();
            case "hours" -> jdbc.sql("UPDATE trip_policies SET allowed_from = '11:00', allowed_until = '12:00' WHERE category = 'CONTRACTOR'").update();
            case "type" -> {
                jdbc.sql("DELETE FROM trip_policy_types WHERE category = 'CONTRACTOR'").update();
                jdbc.sql("INSERT INTO trip_policy_types (category, scooter_type) VALUES ('CONTRACTOR', 'cargo')").update();
            }
            case "deposit" -> jdbc.sql("UPDATE deposit_accounts SET available_balance = 19.99 WHERE rider_id = 8103").update();
            default -> throw new IllegalArgumentException("Unknown refusal fixture");
        }
        start(page);
        assertThat(page.getByRole(AriaRole.ALERT)).containsText(message);
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT COUNT(*) FROM trips WHERE ended_at IS NULL AND cancelled_at IS NULL")
                .query(Integer.class).single()).isZero();
    }

    @Test void rejectedUnlockIsExplainedAndDepositIsReleased(Page page) {
        open(page);
        gateway.rejectNextUnlock("SCOOTER_FAULT");
        start(page);
        assertThat(page.getByRole(AriaRole.ALERT)).containsText("The scooter reported a fault");
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT available_balance FROM deposit_accounts WHERE rider_id = 8103")
                .query(java.math.BigDecimal.class).single()).isEqualByComparingTo("40.00");
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT status FROM deposit_holds").query(String.class).single()).isEqualTo("RELEASED");
    }

    @Test void anonymousUsersAreSentToLoginBeforeBooking(Page page) {
        E2eLogin.serveAppRoutes(page, port);
        page.navigate("http://localhost:" + port + "/availability");
        assertThat(page).hasURL("http://localhost:" + port + "/login");
        assertThat(book(page)).not().isVisible();
    }

    @Test void narrowKeyboardFlowAndLightThemeRemainUsable(Page page) {
        page.setViewportSize(390, 844);
        open(page);
        mapHub(page).focus();
        assertThat(mapHub(page)).isFocused();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Switch to light theme")).click();
        book(page).focus(); book(page).press("Enter");
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your booking"))).isVisible();
        page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("target/ride-journey-mobile.png")).setFullPage(true));
        org.assertj.core.api.Assertions.assertThat((Boolean) page.evaluate("document.documentElement.scrollWidth <= innerWidth")).isTrue();
        org.assertj.core.api.Assertions.assertThat((String) page.evaluate("getComputedStyle(document.documentElement).scrollbarColor")).isNotEqualTo("auto");
    }

    @Test void offlineReadClosesUnsubmittedConfirmationAndRecovers(Page page) {
        open(page); book(page).click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start booked scooter")).click();
        assertThat(page.getByRole(AriaRole.DIALOG)).isVisible();
        page.context().setOffline(true);
        assertThat(page.getByRole(AriaRole.DIALOG)).not().isVisible();
        assertThat(page.getByRole(AriaRole.ALERT)).isVisible();
        page.context().setOffline(false);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start booked scooter"))).isEnabled();
        assertThat(page.getByRole(AriaRole.ALERT)).not().isVisible();
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT COUNT(*) FROM trips").query(Integer.class).single()).isZero();
    }

    @Test void lostEndResponseReadsTheSavedOutcomeWithoutSendingAnotherEnd(Page page) {
        open(page); start(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        AtomicInteger endRequests = new AtomicInteger();
        page.route("**/api/trips/*/end", route -> {
            endRequests.incrementAndGet();
            route.fetch();
            route.abort("failed");
        });
        finish(page);
        org.assertj.core.api.Assertions.assertThat(endRequests.get()).isEqualTo(1);
    }

}
