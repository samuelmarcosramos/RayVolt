package com.rayvolt.backend.repository;

import com.rayvolt.backend.service.BillingService;
import com.rayvolt.backend.support.BillingTestData;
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
@Tag("PT-100")
class ClientBillingRepositoryIT {
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");
    static { POSTGRES.start(); }
    @DynamicPropertySource static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username",POSTGRES::getUsername);
        r.add("spring.datasource.password",POSTGRES::getPassword);
    }
    @Autowired BillingRepository repository;
    @Autowired javax.sql.DataSource dataSource;
    JdbcClient jdbc;
    BillingService service;
    @BeforeEach void seed() {
        jdbc=JdbcClient.create(dataSource); BillingTestData.seed(jdbc);
        service=new BillingService(repository,Clock.fixed(Instant.parse("2026-12-31T23:59:59Z"),ZoneOffset.UTC));
    }
    @Test void breakdownsReconcileWithRevenueUseSavedPricesAndIncludeOnlyFinishedTripsWithinMonth() {
        jdbc.sql("UPDATE client_pricing SET price_per_km=0.99 WHERE id=1").update();
        var report=service.detail("2026-12");
        assertThat(report.kmRidden()).isEqualByComparingTo("6.55");
        assertThat(report.amountOwed()).as("Per-trip half-up rounding, without penalties").isEqualByComparingTo("0.96");
        var revenue=service.month(YearMonth.parse("2026-12"));
        assertThat(report.kmRidden()).isEqualByComparingTo(revenue.kmRidden());
        assertThat(report.amountOwed()).isEqualByComparingTo(revenue.amountOwed());
        for (var breakdown:java.util.List.of(report.byHub(),report.byRole(),report.byScooterType())) {
            assertThat(breakdown.stream().map(x->x.kmRidden()).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(report.kmRidden());
            assertThat(breakdown.stream().map(x->x.amountOwed()).reduce(BigDecimal.ZERO,BigDecimal::add)).isEqualByComparingTo(report.amountOwed());
        }
        assertThat(report.byHub()).extracting(x->x.key()).containsExactly("1","2");
        assertThat(report.byHub().getFirst().kmRidden()).as("Departure hub, including outside-hub arrivals").isEqualByComparingTo("3.55");
        assertThat(report.byRole()).extracting(x->x.key()).containsExactly("SECURITY_GUARD","UNKNOWN","WORKER");
        assertThat(report.byRole().getLast().amountOwed()).isEqualByComparingTo("0.26");
        assertThat(report.byScooterType()).extracting(x->x.key()).containsExactly("cargo","standard");
    }
    @Test void olderTripsWithMissingDistanceDoNotBreakTheReportOrDisagreeWithRevenue() {
        jdbc.sql("UPDATE trips SET km_ridden=NULL WHERE scooter_id IN (99101,99102)").update();
        var report=service.detail("2026-12");
        assertThat(report.kmRidden()).isZero();assertThat(report.amountOwed()).isZero();
        assertThat(service.month(YearMonth.parse("2026-12")).amountOwed()).isEqualByComparingTo(report.amountOwed());
        assertThat(report.byHub()).allSatisfy(row->{assertThat(row.kmRidden()).isZero();assertThat(row.amountOwed()).isZero();});
    }
    @Test void pastAndEmptyMonthsAreAvailable() {
        assertThat(service.detail("2026-11").amountOwed()).isEqualByComparingTo("1.20");
        var empty=service.detail("2024-02");
        assertThat(empty.kmRidden()).isZero(); assertThat(empty.amountOwed()).isZero();
        assertThat(empty.byHub()).isEmpty();assertThat(empty.byRole()).isEmpty();assertThat(empty.byScooterType()).isEmpty();
    }
}
