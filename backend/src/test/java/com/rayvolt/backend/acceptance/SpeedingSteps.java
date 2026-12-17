package com.rayvolt.backend.acceptance;

import com.jayway.jsonpath.JsonPath;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.*;
import com.rayvolt.backend.support.TestRiders;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Steps for the speeding charge from telemetry (PT-69). */
public class SpeedingSteps {
    private static final Long RIDER = 8601L;
    /** Main Gate hub: outside every speed zone. */
    private static final double OUTSIDE_LAT = 40.6108;
    private static final double OUTSIDE_LON = -8.7175;

    @Autowired MockMvc mvc;
    @Autowired Clock clock;
    @Autowired JdbcClient jdbc;
    @Autowired CommandService commands;
    @Autowired TripRiderRepository riders;
    @Autowired TripRulesService rules;
    @Autowired ScooterRepository scooters;
    @Autowired TripRepository trips;
    @Autowired TripService tripService;
    @Autowired TelemetryService telemetry;
    private final List<Long> scooterIds = new ArrayList<>();
    private Long tripId;
    private Long scooterId;
    private Long hubId;
    private Instant readingAt;

    @Before("@PT-69")
    @After("@PT-69")
    public void clean() {
        ((AdjustableClock) clock).set(NOW);
        RideTestData.clear(jdbc, commands);
        List<Long> ids = scooterIds.isEmpty() ? List.of(-1L) : scooterIds;
        for (String table : List.of("scooter_state_history", "scooter_state")) {
            jdbc.sql("DELETE FROM " + table + " WHERE scooter_id IN (:ids)").param("ids", ids).update();
        }
        jdbc.sql("DELETE FROM scooters WHERE id IN (:ids)").param("ids", ids).update();
        SpeedZoneSteps.restoreSeededLimits(jdbc);
        scooterIds.clear();
    }

    @Given("the speeding fee is {int} EUR and the speed limit of {string} is {int} km\\/h")
    public void speedingRules(int fee, String zone, int kmh) {
        rules.update(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"), BigDecimal.ZERO,
                BigDecimal.valueOf(fee), BigDecimal.ZERO), "synthetic-manager");
        jdbc.sql("UPDATE speed_zones SET speed_limit_kmh = :limit WHERE name = :name")
                .param("limit", kmh).param("name", zone).update();
    }

    @Given("a rider is on a trip")
    public void riderOnTrip() {
        TestRiders.save(jdbc, riders, new TripRider(RIDER, RiderCategory.WORKER, true, null));
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        Scooter scooter = scooters.save(new Scooter("Standard", hubId));
        scooter.changeStatus(ScooterStatus.IN_USE);
        scooterId = scooters.save(scooter).getId();
        scooterIds.add(scooterId);
        Instant start = NOW.minusSeconds(600);
        tripId = trips.save(new Trip(RIDER, scooterId, start, hubId, 0, 30, rules.current())).getId();
        readingAt = start;
    }

    private void report(double speed, double lat, double lon, PositionStatus status, boolean locked) {
        readingAt = readingAt.plusSeconds(10);
        telemetry.record(new TelemetryReading(scooterId, readingAt, 80, locked, speed,
                status == PositionStatus.AT_HUB ? hubId : null, lat, lon, status, false));
    }

    @When("telemetry reports {double} km\\/h inside {string}")
    public void insideZone(double speed, String zone) {
        Map<String, Object> centre = jdbc.sql("SELECT lat, lon FROM speed_zones WHERE name = :name")
                .param("name", zone).query().singleRow();
        report(speed, ((Number) centre.get("lat")).doubleValue(), ((Number) centre.get("lon")).doubleValue(),
                PositionStatus.MOVING, false);
    }

    @When("telemetry reports {double} km\\/h outside every zone")
    public void outsideZones(double speed) {
        report(speed, OUTSIDE_LAT, OUTSIDE_LON, PositionStatus.MOVING, false);
    }

    @When("the rider ends the trip at a hub")
    public void endAtHub() {
        report(0, OUTSIDE_LAT, OUTSIDE_LON, PositionStatus.AT_HUB, true);
        tripService.end(tripId);
    }

    @Then("the trip has {int} speeding charges totalling {int} EUR")
    public void speedingCharges(int count, int total) {
        assertThat(jdbc.sql("SELECT COUNT(*) FROM speeding_charges WHERE trip_id = :id").param("id", tripId)
                .query(Integer.class).single()).as("Speeding charges of the trip").isEqualTo(count);
        BigDecimal sum = jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM speeding_charges WHERE trip_id = :id")
                .param("id", tripId).query(BigDecimal.class).single();
        assertThat(sum).as("Speeding total in EUR").isEqualByComparingTo(BigDecimal.valueOf(total));
    }

    @Then("the trip's total charge is {int} EUR")
    public void totalCharge(int total) {
        assertThat(trips.findById(tripId).orElseThrow().getTotalCharge()).as("Total charge of the trip")
                .isEqualByComparingTo(BigDecimal.valueOf(total));
    }

    @Then("the rider's trips show a {int} EUR speeding charge in {string} at {double} km\\/h")
    public void historyShowsCharge(int amount, String zone, double speed) throws Exception {
        MvcResult history = mvc.perform(get("/api/trips").with(rider(RIDER.toString()))).andReturn();
        assertThat(history.getResponse().getStatus()).as("Trip history request").isEqualTo(200);
        String body = history.getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(body, "$.trips[0].speedingCharges[*].zoneName")).containsExactly(zone);
        assertThat(JsonPath.<List<Double>>read(body, "$.trips[0].speedingCharges[*].speedKmh")).containsExactly(speed);
        assertThat(JsonPath.<List<Number>>read(body, "$.trips[0].speedingCharges[*].amount"))
                .singleElement().satisfies(value -> assertThat(value.doubleValue()).isEqualTo(amount));
    }
}
