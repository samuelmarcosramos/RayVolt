package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.junit.UsePlaywright;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.PositionStatus;
import com.rayvolt.backend.model.TelemetryReading;
import com.rayvolt.backend.service.TelemetryService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** A rider speeding inside a zone sees the charge, with the zone and the speed, on the Trips page (PT-69). */
@UsePlaywright(RideJourneySupport.NoAnimations.class)
@Tag("PT-69")
class SpeedingJourneyIT extends RideJourneySupport {
    @Autowired TelemetryService telemetry;

    private void report(long second, double speed, double lat, double lon, PositionStatus status, boolean locked) {
        telemetry.record(new TelemetryReading(scooterId, NOW.plusSeconds(second), 80, locked, speed,
                status == PositionStatus.AT_HUB ? hubId : null, lat, lon, status, false));
    }

    @Test
    void theSpeedingChargeShowsWithTheZoneAndTheSpeed(Page page) {
        jdbc.sql("UPDATE speed_zones SET speed_limit_kmh = 10 WHERE name = 'Production yard'").update();
        open(page);
        start(page);
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Your trip")).first()).isVisible();
        advance(page, 60);
        report(20, 18.4, 40.6043, -8.7202, PositionStatus.MOVING, false);
        report(40, 21, 40.6043, -8.7202, PositionStatus.MOVING, false);
        report(60, 0, 40.6108, -8.7175, PositionStatus.AT_HUB, true);
        finish(page);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Trips").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.COLUMNHEADER, new Page.GetByRoleOptions().setName("Speeding charges")))
                .isVisible();
        assertThat(page.getByRole(AriaRole.CELL, new Page.GetByRoleOptions()
                .setName("€2.00 in Production yard, 18.4 km/h (limit 10 km/h)").setExact(true))).isVisible();
    }
}
