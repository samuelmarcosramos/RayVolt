package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.dto.BusinessKpisResponse;
import com.rayvolt.backend.model.KpiPeriod;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import com.rayvolt.backend.service.BusinessKpiService;
import com.rayvolt.backend.model.MaintenanceTicketType;
import io.cucumber.java.Before;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

public class BusinessKpisSteps {
    private static final String RIDER_EMAIL = "pt53.rider@acceptance.valdren.example";

    @Autowired private BusinessKpiService service;
    @Autowired private JdbcClient jdbc;
    @Autowired private UserAccountRepository users;
    @Autowired private PasswordEncoder passwords;

    private BusinessKpisResponse response;

    @Before("@PT-53")
    public void cleanDatabase() {
        jdbc.sql("DELETE FROM deposit_holds").update();
        jdbc.sql("DELETE FROM deposit_accounts").update();
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooter_state").update();
        jdbc.sql("DELETE FROM scooters").update();
        jdbc.sql("DELETE FROM trip_riders WHERE id IN (SELECT id FROM users WHERE email = :email)")
                .param("email", RIDER_EMAIL).update();
        jdbc.sql("DELETE FROM users WHERE email = :email")
                .param("email", RIDER_EMAIL).update();
    }

    @Given("completed trips, active fleet scooters, penalties and closed maintenance tickets exist")
    public void seedBusinessData() {
        List<Long> hubIds = jdbc.sql("SELECT id FROM hubs ORDER BY id ASC LIMIT 2")
                .query(Long.class).list();
        Long firstHubId = hubIds.get(0);
        Long secondHubId = hubIds.size() > 1 ? hubIds.get(1) : firstHubId;

        UserAccount rider = users.save(
                new UserAccount("PT53 Rider", RIDER_EMAIL, passwords.encode("Password123!"), Role.USER, null));
        jdbc.sql("INSERT INTO trip_riders (id, category, enabled) VALUES (:id, 'WORKER', true)")
                .param("id", rider.getId()).update();

        // 4 active scooters: 1 IN_USE, 3 AVAILABLE -> 25% fleet usage
        Long inUseScooterId = insertScooter("IN_USE", firstHubId);
        insertScooter("AVAILABLE", firstHubId);
        insertScooter("AVAILABLE", secondHubId);
        insertScooter("AVAILABLE", secondHubId);

        Instant now = Instant.now();
        // Trip 1: overtime (€1.50) + no hub (€5.00)
        insertTrip(rider.getId(), inUseScooterId, firstHubId, null,
                now.minus(1, ChronoUnit.DAYS).minus(20, ChronoUnit.MINUTES),
                now.minus(1, ChronoUnit.DAYS), 3, "1.50", "5.00", null);
        // Trip 2: damage (€12.00)
        insertTrip(rider.getId(), inUseScooterId, secondHubId, firstHubId,
                now.minus(2, ChronoUnit.HOURS),
                now.minus(1, ChronoUnit.HOURS), 0, "0.00", "0.00", "12.00");

        // 2 closed tickets: 1 on time, 1 late -> 50% SLA
        String ticketType = MaintenanceTicketType.values()[0].name();
        jdbc.sql("""
                INSERT INTO maintenance_tickets
                    (scooter_id, ticket_type, description, priority, created_at, sla_deadline,
                     fault_related, close_note, closed_at, closed_late, status)
                VALUES
                    (:sc, :type, 'On-time repair', 'HIGH', :c1, :d1, false, 'Fixed', :cl1, false, 'CLOSED'),
                    (:sc, :type, 'Late repair', 'HIGH', :c2, :d2, false, 'Fixed late', :cl2, true, 'CLOSED')
                """)
                .param("sc", inUseScooterId)
                .param("type", ticketType)
                .param("c1", Timestamp.from(now.minus(5, ChronoUnit.HOURS)))
                .param("d1", Timestamp.from(now.minus(1, ChronoUnit.HOURS)))
                .param("cl1", Timestamp.from(now.minus(2, ChronoUnit.HOURS)))
                .param("c2", Timestamp.from(now.minus(10, ChronoUnit.HOURS)))
                .param("d2", Timestamp.from(now.minus(6, ChronoUnit.HOURS)))
                .param("cl2", Timestamp.from(now.minus(3, ChronoUnit.HOURS)))
                .update();
    }

    @When("the client manager requests business KPIs for {string}")
    public void requestBusinessKpis(String periodLabel) {
        response = service.summarize(KpiPeriod.fromParam(periodLabel));
    }

    @Then("the KPI summary shows trips per day and per hub for the last 7 days")
    public void verifyTripsPerDayAndHub() {
        assertThat(response.totalTrips()).isEqualTo(2);
        assertThat(response.tripsPerDay()).hasSize(7);
        assertThat(response.tripsPerHub()).extracting(BusinessKpisResponse.HubTripCount::count)
                .contains(1L);
    }

    @And("fleet usage shows the share of scooters currently in use")
    public void verifyFleetUsage() {
        assertThat(response.fleetUsage().inUseCount()).isEqualTo(1L);
        assertThat(response.fleetUsage().activeFleetCount()).isEqualTo(4L);
        assertThat(response.fleetUsage().usageShare()).isCloseTo(0.25, offset(0.0001));
    }

    @And("penalties show the count and total amount per type")
    public void verifyPenalties() {
        assertThat(response.penalties()).containsExactly(
                new BusinessKpisResponse.PenaltyKpi("OVERTIME", 1L, new BigDecimal("1.50")),
                new BusinessKpisResponse.PenaltyKpi("NO_HUB", 1L, new BigDecimal("5.00")),
                new BusinessKpisResponse.PenaltyKpi("DAMAGE", 1L, new BigDecimal("12.00")),
                new BusinessKpisResponse.PenaltyKpi("SPEEDING", 0L, BigDecimal.ZERO)
        );
    }

    @And("SLA shows the percentage of tickets closed before their deadline")
    public void verifySla() {
        assertThat(response.sla().onTimeCount()).isEqualTo(1L);
        assertThat(response.sla().closedCount()).isEqualTo(2L);
        assertThat(response.sla().complianceRate()).isCloseTo(0.50, offset(0.0001));
    }

    private Long insertScooter(String status, Long hubId) {
        return jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES ('Standard', :hub, :status) RETURNING id")
                .param("hub", hubId)
                .param("status", status)
                .query(Long.class)
                .single();
    }

    private void insertTrip(Long riderId, Long scooterId, Long startHubId, Long endHubId,
            Instant startedAt, Instant endedAt, long otMinutes, String otCharge, String noHubCharge,
            String damageCharge) {
        jdbc.sql("""
                INSERT INTO trips (rider_id, scooter_id, started_at, start_hub_id, start_odometer_km,
                   max_minutes, overtime_rate, ended_at, end_hub_id, km_ridden,
                   overtime_minutes, overtime_charge, no_hub_charge, damage_charge,
                   unlock_confirmed, client_price_per_km)
                VALUES (:rider, :scooter, :started, :startHub, 10.0,
                        15, 0.50, :ended, :endHub, 2.0,
                        :otMin, CAST(:ot AS NUMERIC), CAST(:nh AS NUMERIC), CAST(:dmg AS NUMERIC),
                        true, 0.25)
                """)
                .param("rider", riderId)
                .param("scooter", scooterId)
                .param("started", Timestamp.from(startedAt))
                .param("startHub", startHubId)
                .param("ended", Timestamp.from(endedAt))
                .param("endHub", endHubId)
                .param("otMin", otMinutes)
                .param("ot", otCharge)
                .param("nh", noHubCharge)
                .param("dmg", damageCharge)
                .update();
    }
}