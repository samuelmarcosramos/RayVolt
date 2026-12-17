package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.dto.TripHistoryResponse;
import com.rayvolt.backend.service.TripReadService;
import io.cucumber.java.Before;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class MyTripsSteps {
    private static final String RIDER_A_EMAIL = "pt19.rider.a@acceptance.valdren.example";
    private static final String RIDER_B_EMAIL = "pt19.rider.b@acceptance.valdren.example";

    @Autowired private TripReadService service;
    @Autowired private JdbcClient jdbc;

    @Autowired private UserAccountRepository users;
    @Autowired private PasswordEncoder passwords;

    private Long riderAId;
    private Long riderBId;
    private List<TripHistoryResponse> riderAHistory;
    private List<TripHistoryResponse> riderBHistory;
    private Long mainGateHubId;
    private Long secondHubId;

    @Before("@PT-19")
    public void cleanDatabase() {
        jdbc.sql("DELETE FROM deposit_holds").update();
        jdbc.sql("DELETE FROM deposit_accounts").update();
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooter_state").update();
        jdbc.sql("DELETE FROM scooters").update();
        jdbc.sql("DELETE FROM trip_riders WHERE id IN (SELECT id FROM users WHERE email IN (:a, :b))")
                .param("a", RIDER_A_EMAIL)
                .param("b", RIDER_B_EMAIL)
                .update();
        jdbc.sql("DELETE FROM users WHERE email IN (:a, :b)")
                .param("a", RIDER_A_EMAIL)
                .param("b", RIDER_B_EMAIL)
                .update();
    }

    private Long createRider(String email, String name) {
        UserAccount saved = users.save(
                new UserAccount(name, email, passwords.encode("Password123!"), Role.USER, null));
        Long userId = saved.getId();

        jdbc.sql("INSERT INTO trip_riders (id, category, enabled) VALUES (:id, 'WORKER', true)")
                .param("id", userId)
                .update();
        return userId;
    }

    @Given("a rider has completed trips with overtime and outside hub charges")
    public void seedCompletedTrips() {
        List<Long> hubIds = jdbc.sql("SELECT id FROM hubs ORDER BY id ASC LIMIT 2")
                .query(Long.class)
                .list();
        mainGateHubId = hubIds.get(0);
        secondHubId = hubIds.size() > 1 ? hubIds.get(1) : mainGateHubId;

        riderAId = createRider(RIDER_A_EMAIL, "PT19 Rider A");
        riderBId = createRider(RIDER_B_EMAIL, "PT19 Rider B");

        Long scooterId = jdbc.sql(
                "INSERT INTO scooters (type, hub_id, status) VALUES ('Standard', :hub, 'AVAILABLE') RETURNING id")
                .param("hub", mainGateHubId)
                .query(Long.class)
                .single();
        
        Instant t1Start = Instant.parse("2026-12-10T08:00:00Z");
        Instant t1End = Instant.parse("2026-12-10T08:15:00Z");

        jdbc.sql("""
                INSERT INTO trips (rider_id, scooter_id, started_at, start_hub_id, start_odometer_km,
                                   max_minutes, overtime_rate, ended_at, end_hub_id, km_ridden,
                                   overtime_minutes, overtime_charge, no_hub_charge, unlock_confirmed,
                                   client_price_per_km)
                VALUES (:rider, :scooter, :started, :startHub, 10.0,
                        30, 0.50, :ended, :endHub, 2.5,
                        0, 0.00, 0.00, true, 0.25)
                """)
                .param("rider", riderAId)
                .param("scooter", scooterId)
                .param("started", Timestamp.from(t1Start))
                .param("startHub", mainGateHubId)
                .param("ended", Timestamp.from(t1End))
                .param("endHub", secondHubId)
                .update();

        Instant t2Start = Instant.parse("2026-12-10T10:00:00Z");
        Instant t2End = Instant.parse("2026-12-10T10:22:00Z");
                jdbc.sql("""
                INSERT INTO trips (rider_id, scooter_id, started_at, start_hub_id, start_odometer_km,
                                   max_minutes, overtime_rate, ended_at, end_hub_id, km_ridden,
                                   overtime_minutes, overtime_charge, no_hub_charge, unlock_confirmed,
                                   client_price_per_km)
                VALUES (:rider, :scooter, :started, :startHub, 10.0,
                        15, 0.50, :ended, NULL, 3.8,
                        2, 1.00, 5.00, true, 0.25)
                """)
                .param("rider", riderAId)
                .param("scooter", scooterId)
                .param("started", Timestamp.from(t2Start))
                .param("startHub", secondHubId)
                .param("ended", Timestamp.from(t2End))
                .update();

    }

    @Given("a rider has no completed trips")
    public void seedRiderWithoutTrips() {
        riderAId = createRider(RIDER_A_EMAIL, "PT19 Rider A");
        riderBId = createRider(RIDER_B_EMAIL, "PT19 Rider B");
    }

    @When("the rider lists their trip history")
    public void listTripHistory() {
        riderAHistory = service.history(riderAId, 0).trips();
        riderBHistory = service.history(riderBId, 0).trips();
    }

    @Then("the trips are returned newest first with start and end hubs, duration, distance and charges")
    public void verifyNewestFirstAndCharges() {
        assertThat(riderAHistory).hasSize(2);

        TripHistoryResponse newest = riderAHistory.get(0);
        assertThat(newest.startHubId()).isEqualTo(secondHubId);
        assertThat(newest.endHubId()).isNull();
        assertThat(newest.endHubName()).isEqualTo("Outside hub");
        assertThat(newest.durationMinutes()).isEqualTo(22L);
        assertThat(newest.kmRidden()).isEqualTo(3.8);
        assertThat(newest.totalCharged()).isEqualByComparingTo(new BigDecimal("6.00"));
        assertThat(newest.charges()).extracting("reason").containsExactly("overtime", "no hub");

        TripHistoryResponse oldest = riderAHistory.get(1);
        assertThat(oldest.startHubId()).isEqualTo(mainGateHubId);
        assertThat(oldest.endHubId()).isEqualTo(secondHubId);
        assertThat(oldest.durationMinutes()).isEqualTo(15L);
        assertThat(oldest.kmRidden()).isEqualTo(2.5);
        assertThat(oldest.charges()).isEmpty();
    }

    @And("another rider cannot see those trips")
    public void verifyIsolation() {
        assertThat(riderBHistory).isEmpty();
    }

    @Then("no trips are returned")
    public void verifyEmptyHistory() {
        assertThat(riderAHistory).isEmpty();
    }
}