package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Clock;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import java.net.URI;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/",
        "spring.datasource.url=jdbc:h2:mem:ride-polling", "rayvolt.bookings.expiry-enabled=false"})
@Tag("PT-15")
@Tag("PT-17")
class RidePollingIT extends RideJourneySupport {
    private final Reads reads = new Reads();

    @BeforeEach
    void defaultDeposit() { jdbc.sql("UPDATE trip_rules SET deposit_amount = 20.00").update(); }

    @Test
    void idlePageMakesNoRecurringReadsAndFocusRefreshesTerms(Page page) {
        openControlled(page);
        reads.reset();
        page.clock().runFor(60000);
        reads.assertCounts(0, 0, 0);
        page.evaluate("window.dispatchEvent(new Event('focus'))");
        awaitReads(page, 1);
        reads.assertCounts(1, 1, 1);
    }

    @Test
    void bookingPollsEveryFifteenSecondsWithoutTermsAndCancellationStopsPolling(Page page) {
        openControlled(page);
        bookAndSettle(page);
        reads.reset();
        assertThat(page.getByLabel("Time left on booking")).hasText("9:00");
        page.clock().runFor(1000);
        assertThat(page.getByLabel("Time left on booking")).hasText("8:59");
        page.clock().runFor(13999);
        reads.assertCounts(0, 0, 0);
        page.clock().runFor(1);
        awaitReads(page, 1);
        for (int i = 2; i <= 4; i++) {
            page.clock().runFor(15000);
            awaitReads(page, i);
        }
        reads.assertCounts(4, 4, 0);
        int before = reads.terms.get();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel booking").setExact(true)).click();
        assertThat(page.getByText("Booking cancelled at no cost.")).isVisible();
        awaitTerms(page, before + 1);
        reads.reset();
        page.clock().runFor(60000);
        reads.assertCounts(0, 0, 0);
    }

    @Test
    void confirmedTripPollsSlowlyAndEndingStopsPolling(Page page) {
        openControlled(page);
        startAndSettle(page);
        reads.reset();
        page.clock().runFor(14999);
        reads.assertCounts(0, 0, 0);
        page.clock().runFor(1);
        awaitReads(page, 1);
        reads.assertCounts(1, 1, 0);
        finish(page);
        awaitTerms(page, 1);
        reads.reset();
        page.clock().runFor(60000);
        reads.assertCounts(0, 0, 0);
    }

    @Test
    void hiddenPageDoesNotPollAndBecomingVisibleRefreshesTheWholeSession(Page page) {
        openControlled(page);
        bookAndSettle(page);
        reads.reset();
        visibility(page, "hidden");
        page.clock().runFor(60000);
        reads.assertCounts(0, 0, 0);
        visibility(page, "visible");
        awaitReads(page, 1);
        reads.assertCounts(1, 1, 1);
    }

    @Test
    void slowReadIsNotAbortedOrDuplicatedByTheNextPoll(Page page) {
        openControlled(page);
        startAndSettle(page);
        pendingUnlock(page);
        reads.reset();
        AtomicReference<Route> pending = new AtomicReference<>();
        page.route("**/api/trips/current", pending::set);
        page.clock().runFor(3000);
        page.waitForCondition(() -> pending.get() != null && reads.active.get() == 1);
        page.clock().runFor(3000);
        reads.assertCounts(1, 1, 0);
        org.assertj.core.api.Assertions.assertThat(reads.failed.get()).isZero();
        page.unroute("**/api/trips/current");
        pending.get().resume();
        awaitReads(page, 1);
        page.clock().runFor(3000);
        awaitReads(page, 2);
        reads.assertCounts(2, 2, 0);
    }

    @Test
    @Tag("PT-16")
    void pendingUnlockKeepsFastReadsThenSwitchesToFifteenSeconds(Page page) {
        openControlled(page);
        startAndSettle(page);
        pendingUnlock(page);
        reads.reset();
        page.clock().runFor(2999);
        reads.assertCounts(0, 0, 0);
        jdbc.sql("UPDATE scooter_state SET locked = false WHERE scooter_id = :id").param("id", scooterId).update();
        page.clock().runFor(1);
        awaitReads(page, 1);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("End trip").setExact(true))).isEnabled();
        page.clock().runFor(14999);
        reads.assertCounts(1, 1, 0);
        page.clock().runFor(1);
        awaitReads(page, 2);
        reads.assertCounts(2, 2, 0);
    }

    private void pendingUnlock(Page page) {
        jdbc.sql("UPDATE trips SET unlock_confirmed = false WHERE ended_at IS NULL").update();
        jdbc.sql("UPDATE scooter_state SET locked = true WHERE scooter_id = :id").param("id", scooterId).update();
        int before = reads.terms.get();
        page.evaluate("window.dispatchEvent(new Event('focus'))");
        awaitTerms(page, before + 1);
        assertThat(page.getByText("Waiting for the scooter to confirm the unlock…")).isVisible();
    }

    @Test
    void startConfirmationRefreshesTheDepositInsteadOfUsingCachedTerms(Page page) {
        openControlled(page);
        jdbc.sql("UPDATE trip_rules SET deposit_amount = 25.00").update();
        int before = reads.terms.get();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start trip on scooter #" + scooterId).setExact(true)).click();
        awaitTerms(page, before + 1);
        assertThat(page.getByRole(AriaRole.DIALOG)).containsText("€25.00");
        org.assertj.core.api.Assertions.assertThat(jdbc.sql("SELECT count(*) FROM trips").query(Integer.class).single()).isZero();
    }

    @Test
    void bookingExpiryChecksStateImmediatelyWithoutFetchingTerms(Page page) {
        openControlled(page);
        bookAndSettle(page);
        reads.reset();
        ((RideClock) clock).now.set(NOW.plusSeconds(600));
        page.clock().fastForward(540000);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your booking").setExact(true))).not().isVisible();
        awaitReads(page, 1);
        reads.assertCounts(1, 1, 0);
    }

    private void openControlled(Page page) {
        page.clock().install(new Clock.InstallOptions().setTime(Date.from(NOW)));
        page.onRequest(reads::started);
        page.onRequestFinished(reads::finished);
        page.onRequestFailed(reads::failed);
        E2eLogin.submit(page, port, RIDER_EMAIL, E2eLogin.PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Find a scooter").setExact(true)).click();
        mapHub(page).click();
        assertThat(book(page)).isEnabled();
        page.clock().pauseAt(Date.from(NOW.plusSeconds(60)));
        page.waitForCondition(() -> reads.active.get() == 0);
    }

    private void bookAndSettle(Page page) {
        int before = reads.terms.get();
        book(page).click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your booking").setExact(true))).isVisible();
        awaitTerms(page, before + 1);
    }

    private void startAndSettle(Page page) {
        int before = reads.terms.get();
        start(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip").setExact(true))).isVisible();
        awaitTerms(page, before + 2);
    }

    private void awaitTerms(Page page, int count) {
        page.waitForCondition(() -> reads.terms.get() >= count && reads.active.get() == 0);
        page.evaluate("() => Promise.resolve()");
    }
    private void awaitReads(Page page, int count) {
        page.waitForCondition(() -> reads.booking.get() >= count && reads.trip.get() >= count && reads.active.get() == 0);
        page.evaluate("() => Promise.resolve()");
    }
    private void visibility(Page page, String state) {
        page.evaluate("state => { Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => state }); document.dispatchEvent(new Event('visibilitychange')); }", state);
    }

    private static class Reads {
        final AtomicInteger booking = new AtomicInteger();
        final AtomicInteger trip = new AtomicInteger();
        final AtomicInteger terms = new AtomicInteger();
        final AtomicInteger active = new AtomicInteger();
        final AtomicInteger failed = new AtomicInteger();
        private AtomicInteger counter(Request request) {
            if (!"GET".equals(request.method())) return null;
            return switch (URI.create(request.url()).getPath()) {
                case "/api/bookings/current" -> booking;
                case "/api/trips/current" -> trip;
                case "/api/trips/terms" -> terms;
                default -> null;
            };
        }
        void started(Request request) { AtomicInteger counter = counter(request); if (counter != null) { counter.incrementAndGet(); active.incrementAndGet(); } }
        void finished(Request request) { if (counter(request) != null) active.decrementAndGet(); }
        void failed(Request request) { if (counter(request) != null) { active.decrementAndGet(); failed.incrementAndGet(); } }
        void reset() { org.assertj.core.api.Assertions.assertThat(active.get()).isZero(); booking.set(0); trip.set(0); terms.set(0); failed.set(0); }
        void assertCounts(int b, int t, int r) {
            org.assertj.core.api.Assertions.assertThat(new int[] {booking.get(), trip.get(), terms.get()})
                    .as("Booking, trip and terms GET counts").containsExactly(b, t, r);
        }
    }
}
