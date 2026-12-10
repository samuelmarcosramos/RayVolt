package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.*;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import com.rayvolt.backend.support.TestRiders;
import javax.sql.DataSource;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional
@Tag("PT-57")
class TripHistoryIT {
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");
    static { POSTGRES.start(); }
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @Autowired TripRepository trips;
    @Autowired ScooterRepository scooters;
    @Autowired TripRiderRepository riders;
    @Autowired DataSource dataSource;

    @Test
    void historyExcludesOtherRidersAndUnfinishedTripsAndPaginatesStably() {
        JdbcClient jdbc = JdbcClient.create(dataSource);
        TestRiders.save(jdbc, riders, new TripRider(5701L, RiderCategory.WORKER, true, null));
        TestRiders.save(jdbc, riders, new TripRider(5702L, RiderCategory.WORKER, true, null));
        Long hub = jdbc.sql("SELECT id FROM hubs ORDER BY id LIMIT 1").query(Long.class).single();
        Long scooter = scooters.save(new Scooter("Standard", hub)).getId();
        Instant start = Instant.parse("2026-11-25T10:00:00Z");
        ScooterState state = new ScooterState(new TelemetryReading(scooter, start, 90, true, 0, hub,
                40, -8, PositionStatus.AT_HUB, false), start);
        Trip first = new Trip(5701L, scooter, start, hub, 0, 30, new BigDecimal("0.50"));
        first.end(start.plusSeconds(2101), state, hub);
        trips.saveAndFlush(first);
        Trip second = new Trip(5701L, scooter, start, hub, 0, 30, BigDecimal.ONE);
        second.end(start.plusSeconds(2161), state, hub);
        trips.saveAndFlush(second);
        trips.save(new Trip(5701L, scooter, start, hub, 0, 30, BigDecimal.ONE));
        Trip cancelled = new Trip(5701L, scooter, start, hub, 0, 30, BigDecimal.ONE);
        cancelled.cancel(start, "Rejected unlock");
        trips.save(cancelled);
        Trip other = new Trip(5702L, scooter, start, hub, 0, 30, BigDecimal.ONE);
        other.end(start.plusSeconds(2101), state, hub);
        trips.saveAndFlush(other);
        var page = trips.findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(5701L, PageRequest.of(0, 1));
        assertThat(page.getContent()).extracting(Trip::getId).containsExactly(second.getId());
        assertThat(page.hasNext()).as("Another completed trip remains").isTrue();
        var last = trips.findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(5701L, PageRequest.of(1, 1));
        assertThat(last.getContent()).extracting(Trip::getId).containsExactly(first.getId());
        assertThat(last.hasNext()).as("Active, cancelled and other riders' trips are excluded").isFalse();
        assertThat(last.getContent().getFirst().getOvertimeCharge()).isEqualByComparingTo("0.50");
    }
}
