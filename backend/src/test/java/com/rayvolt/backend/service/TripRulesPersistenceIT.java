package com.rayvolt.backend.service;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.postgresql.PostgreSQLContainer;
import java.math.BigDecimal;
import java.time.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Transactional
@Tag("PT-52")
class TripRulesPersistenceIT {
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");
    static { POSTGRES.start(); }
    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @TestBean Clock clock;
    static Clock clock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
    @Autowired TripRulesService rules;
    @Autowired TripRulesRepository revisions;
    @Autowired TripStartTransaction starts;
    @Autowired TripRepository trips;
    @Autowired TripRiderRepository riders;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired DepositAccountRepository accounts;
    @Autowired DepositHoldRepository holds;
    @Autowired HubRepository hubs;
    @Autowired EntityManager entityManager;
    @Autowired org.springframework.jdbc.core.simple.JdbcClient jdbc;

    @Test void migrationSeedsTheSpecifiedDefaults() {
        var values = rules.current().getValues();
        assertThat(values.minimumBattery()).isEqualTo(10);
        assertThat(values.graceMinutes()).isEqualTo(5);
        assertThat(values.overtimeRate()).isEqualByComparingTo("0.50");
        assertThat(values.noHubFee()).isEqualByComparingTo("5");
        assertThat(values.damageFee()).isEqualByComparingTo("50");
        assertThat(values.speedingFee()).isEqualByComparingTo("2");
        assertThat(values.depositAmount()).isEqualByComparingTo("20");
        assertThat(rules.current().getChangedBy()).isEqualTo("system");
    }

    @Test void theDefaultDamageFeeIsANewRevisionSoTheFirstOneKeepsItsZero() {
        var damageFees = jdbc.sql("SELECT damage_fee FROM trip_rules ORDER BY id").query(BigDecimal.class).list();
        assertThat(damageFees).hasSize(2);
        assertThat(damageFees.get(0)).isEqualByComparingTo("0");
        assertThat(damageFees.get(1)).isEqualByComparingTo("50");
    }

    @Test void categoryPoliciesHaveNoGlobalRuleColumns() {
        var columns = jdbc.sql("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'trip_policies'
                """).query(String.class).list();
        assertThat(columns).as("Global settings are stored only in trip_rules")
                .doesNotContain("minimum_battery", "overtime_rate")
                .contains("max_minutes", "allowed_from", "allowed_until", "time_zone");
    }

    @Test void newTripsCaptureChangedRulesAndOldTripsRetainTheirPricesAndDepositAfterReload() {
        var original = rules.current();
        Long oldScooter = scooterFor(9101L);
        Long oldId = starts.prepare(9101L, oldScooter).getId();
        var changed = rules.update(new RuleValues(30, 10, new BigDecimal("1.25"), new BigDecimal("8"),
                new BigDecimal("15"), new BigDecimal("3"), new BigDecimal("25")), "synthetic-manager");
        Long newScooter = scooterFor(9102L);
        Long newId = starts.prepare(9102L, newScooter).getId();
        entityManager.flush();
        entityManager.clear();
        var old = trips.findById(oldId).orElseThrow();
        var recent = trips.findById(newId).orElseThrow();
        assertThat(old.getRules().getId()).isEqualTo(original.getId());
        assertThat(recent.getRules().getId()).isEqualTo(changed.getId());
        old.end(NOW.plusSeconds(2401), states.findById(oldScooter).orElseThrow(), null);
        recent.end(NOW.plusSeconds(2401), states.findById(newScooter).orElseThrow(), null);
        assertThat(old.getOvertimeCharge()).isEqualByComparingTo("3.00");
        assertThat(old.getNoHubCharge()).isEqualByComparingTo("5");
        assertThat(recent.getOvertimeCharge()).isEqualByComparingTo("1.25");
        assertThat(recent.getNoHubCharge()).isEqualByComparingTo("8");
        assertThat(holds.findByTripIdForUpdate(oldId).orElseThrow().getAmount()).isEqualByComparingTo("20");
        assertThat(holds.findByTripIdForUpdate(newId).orElseThrow().getAmount()).isEqualByComparingTo("25");
        assertThat(revisions.findAllByOrderByIdDesc()).extracting(TripRules::getId).startsWith(changed.getId(), original.getId());
        var audit = revisions.findById(changed.getId()).orElseThrow();
        assertThat(audit.getChangedBy()).isEqualTo("synthetic-manager");
        assertThat(audit.getChangedAt()).isEqualTo(NOW);
    }

    private Long scooterFor(Long riderId) {
        Long hub = hubs.findAll().getFirst().getId();
        com.rayvolt.backend.support.TestRiders.save(jdbc, riders,
                new TripRider(riderId, RiderCategory.VISITOR, true, LocalDate.of(2026, 12, 31)));
        accounts.save(new DepositAccount(riderId, new BigDecimal("50")));
        Long id = scooters.save(new Scooter("Standard", hub)).getId();
        states.save(new ScooterState(new TelemetryReading(id, NOW, 80, true, 0, hub, 40, -8, PositionStatus.AT_HUB, false), NOW));
        return id;
    }
}
