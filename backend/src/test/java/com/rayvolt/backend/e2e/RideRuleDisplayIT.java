package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.web.resources.static-locations=file:../frontend/dist/",
        "spring.datasource.url=jdbc:h2:mem:ride-rule-display", "rayvolt.bookings.expiry-enabled=false"})
@Tag("PT-52")
class RideRuleDisplayIT extends RideJourneySupport {
    @ParameterizedTest
    @ValueSource(ints = {0, 30, 100})
    void batteryHintMatchesConfiguredDiscoveryThresholdIncludingZeroAndOneHundred(int minimum, Page page) {
        jdbc.sql("UPDATE trip_rules SET minimum_battery = :minimum").param("minimum", minimum).update();
        jdbc.sql("UPDATE scooter_state SET battery = :minimum WHERE scooter_id = :id")
                .param("minimum", minimum).param("id", scooterId).update();
        open(page);
        assertThat(page.getByText("Only scooters with at least " + minimum + "% battery are shown.",
                new Page.GetByTextOptions().setExact(true))).isVisible();
        assertThat(book(page)).isEnabled();
        if (minimum > 0) {
            jdbc.sql("UPDATE scooter_state SET battery = :below WHERE scooter_id = :id")
                    .param("below", minimum - 1).param("id", scooterId).update();
            page.reload();
            assertThat(page.getByText("Only scooters with at least " + minimum + "% battery are shown.",
                    new Page.GetByTextOptions().setExact(true))).isVisible();
            assertThat(book(page)).hasCount(0);
        }
    }
}
