package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.*;
import io.cucumber.java.en.*;
import io.cucumber.java.Before;
import io.cucumber.java.After;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import java.math.BigDecimal;
import com.rayvolt.backend.errors.ConflictException;
import java.util.List;
import java.util.concurrent.*;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static org.assertj.core.api.Assertions.*;

public class TripSteps {
    @Autowired TripService service;
    @Autowired TelemetryService telemetry;
    @Autowired TripRepository trips;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired JdbcClient jdbc;
    private Long id;
    private Trip ended;
    private ConflictException rejection;
    private List<Boolean> concurrentResults;

    @Before("@PT-17")
    @After("@PT-17")
    public void cleanTripData() {
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooter_state").update();
        jdbc.sql("DELETE FROM scooters").update();
    }

    @Given("a persisted trip lasting {int} seconds ending {word} with damage {word}")
    public void trip(int seconds, String location, String damage) {
        Long startHub = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        Long endHub = jdbc.sql("SELECT id FROM hubs WHERE name = 'Production Hall'").query(Long.class).single();
        Scooter scooter = scooters.save(new Scooter("Standard", startHub));
        scooter.changeStatus(ScooterStatus.IN_USE);
        scooters.save(scooter);
        id = trips.save(new Trip(scooter.getId(), NOW.minusSeconds(seconds), startHub, 0,
                30, new BigDecimal("0.50"))).getId();
        boolean atHub = location.equals("at-hub");
        ScooterState state = new ScooterState(new TelemetryReading(scooter.getId(), NOW.minusSeconds(1),
                80, false, 10, null, 40, -8, PositionStatus.MOVING, false), NOW.minusSeconds(1));
        PositionStatus position = location.equals("moving") ? PositionStatus.MOVING
                : atHub ? PositionStatus.AT_HUB : PositionStatus.OUTSIDE_HUB;
        states.save(state);
        telemetry.record(new TelemetryReading(scooter.getId(), NOW, 80, false,
                position == PositionStatus.MOVING ? 10 : 0, atHub ? endHub : null,
                40.001, -8, position,
                Boolean.parseBoolean(damage)));
    }

    @When("the trip is ended")
    public void end() {
        try { ended = service.end(id); }
        catch (ConflictException exception) { rejection = exception; }
    }

    @When("two requests end the trip concurrently")
    public void concurrentEnd() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> end = () -> {
                if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Start timed out");
                try { service.end(id); return true; }
                catch (ConflictException exception) { return false; }
            };
            Future<Boolean> first = executor.submit(end);
            Future<Boolean> second = executor.submit(end);
            start.countDown();
            concurrentResults = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
        ended = trips.findById(id).orElseThrow();
    }

    @Then("exactly one trip end succeeds and the other is rejected")
    public void oneEndSucceeds() {
        assertThat(concurrentResults).as("Only one end request succeeds").containsExactlyInAnyOrder(true, false);
    }

    @Then("the moving trip remains active without any end charges")
    public void movingTripNotEnded() {
        assertThat(rejection).isInstanceOf(ConflictException.class)
                .hasMessage("Wait for stationary telemetry before ending the trip");
        Trip stored = trips.findById(id).orElseThrow();
        assertThat(stored.getEndedAt()).isNull();
        assertThat(stored.getNoHubCharge()).isNull();
        assertThat(stored.getOvertimeCharge()).isNull();
        assertThat(scooters.findById(stored.getScooterId()).orElseThrow().getStatus()).isEqualTo(ScooterStatus.IN_USE);
    }

    @Then("the trip end records state change cause {word}")
    public void recordedCause(String cause) {
        String stored = jdbc.sql("SELECT cause FROM scooter_state_history WHERE scooter_id = :id ORDER BY id DESC LIMIT 1")
                .param("id", ended.getScooterId()).query(String.class).single();
        assertThat(stored).isEqualTo(cause);
    }

    @Then("the persisted trip has end telemetry, scooter state {word}, no-hub charge {int} and {int} overtime minutes")
    public void saved(String status, int noHub, int overtime) {
        assertThat(rejection).as("Stationary trip end succeeds").isNull();
        Trip saved = trips.findById(id).orElseThrow();
        assertThat(saved.getEndedAt()).isEqualTo(NOW);
        assertThat(saved.getEndLat()).isEqualTo(40.001);
        assertThat(saved.getEndLon()).isEqualTo(-8);
        assertThat(saved.getKmRidden()).isCloseTo(0.111195, within(0.000001));
        assertThat(saved.getNoHubCharge()).isEqualByComparingTo(BigDecimal.valueOf(noHub));
        assertThat(saved.getOvertimeMinutes()).isEqualTo(overtime);
        assertThat(saved.getOvertimeCharge()).isEqualByComparingTo(new BigDecimal("0.50").multiply(BigDecimal.valueOf(overtime)));
        assertThat(scooters.findById(ended.getScooterId()).orElseThrow().getStatus())
                .isEqualTo(ScooterStatus.valueOf(status));
    }
}
