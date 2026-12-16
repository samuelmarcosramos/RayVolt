package com.rayvolt.backend.repository;

import java.math.BigDecimal;
import java.time.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Tag("PT-102")
class BillingRepositoryIT {
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");
    static { POSTGRES.start(); }
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @Autowired BillingRepository billing;
    @Autowired javax.sql.DataSource dataSource;
    JdbcClient jdbc;
    @BeforeEach void scooter() {
        jdbc = JdbcClient.create(dataSource);
        jdbc.sql("INSERT INTO scooters (id,type,hub_id,status) VALUES (9100,'Standard',1,'AVAILABLE')").update();
    }
    private void trip(String end, String distance, String rate, boolean cancelled) {
        jdbc.sql("""
                INSERT INTO trips (scooter_id, started_at, start_hub_id, start_odometer_km, max_minutes, overtime_rate,
                    ended_at, km_ridden, client_price_per_km, cancelled_at)
                VALUES (9100, '2025-01-01 00:00:00+00', 1, 0, 30, 0.50, :ended, :km, :price, :cancelled)
                """).param("ended", end == null ? null : java.time.OffsetDateTime.parse(end))
                .param("km", new BigDecimal(distance)).param("price", rate == null ? null : new BigDecimal(rate))
                .param("cancelled", cancelled ? java.time.OffsetDateTime.parse("2025-01-01T01:00:00Z") : null).update();
    }
    @Test void usesSavedTripPricesIncludesOnlyFinishedTripsAndKeepsHalfOpenMonthBoundaries() {
        trip("2026-12-01T00:00:00Z", "2.5", "0.10", false);
        trip("2026-12-31T23:59:59.999999Z", "3", "0.20", false);
        trip("2026-11-30T23:59:59.999999Z", "100", "0.10", false);
        trip("2027-01-01T00:00:00Z", "100", "0.10", false);
        trip(null, "100", null, false);
        trip(null, "100", null, true);
        jdbc.sql("UPDATE client_pricing SET price_per_km=0.99 WHERE id=1").update();
        var report = billing.totals(Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2027-01-01T00:00:00Z"));
        assertThat(report.getKmRidden()).as("Finished trips inside [month start,next month start) only").isEqualByComparingTo("5.5");
        assertThat(report.getAmountOwed()).as("Saved rates are used instead of the current price").isEqualByComparingTo("0.85");
    }
    @Test void roundsEachTripToCentsHalfUpBeforeSumming() {
        trip("2026-12-08T12:00:00Z", "0.05", "0.10", false);
        trip("2026-12-08T12:00:01Z", "0.049999", "0.10", false);
        trip("2026-12-08T12:00:02Z", "0.050001", "0.10", false);
        var report = billing.totals(Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2027-01-01T00:00:00Z"));
        assertThat(report.getKmRidden()).isEqualByComparingTo("0.15");
        assertThat(report.getAmountOwed()).as("Half a cent rounds up; just below rounds down").isEqualByComparingTo("0.02");
    }
    @Test void emptyMonthReturnsZeroRatherThanNull() {
        var report = billing.totals(Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2027-01-01T00:00:00Z"));
        assertThat(report.getKmRidden()).isEqualByComparingTo("0");
        assertThat(report.getAmountOwed()).isEqualByComparingTo("0");
    }
}
