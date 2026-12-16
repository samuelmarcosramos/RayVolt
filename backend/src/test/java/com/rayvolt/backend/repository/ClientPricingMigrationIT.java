package com.rayvolt.backend.repository;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import java.sql.DriverManager;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-101")
class ClientPricingMigrationIT {
    @Test void upgradesExistingTripsWithoutPricingUnfinishedOrCancelledTrips() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:18")) {
            postgres.start();
            Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .target("17").load().migrate();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                    var sql = connection.createStatement()) {
                sql.executeUpdate("INSERT INTO scooters (id, type, hub_id, status) VALUES (9100, 'Standard', 1, 'AVAILABLE')");
                sql.executeUpdate("""
                        INSERT INTO trips (scooter_id, started_at, start_hub_id, start_odometer_km, max_minutes, overtime_rate, ended_at, cancelled_at)
                        VALUES (9100, '2026-12-08 12:00:00+00', 1, 0, 30, 0.50, '2026-12-08 12:10:00+00', NULL),
                               (9100, '2026-12-08 12:00:00+00', 1, 0, 30, 0.50, NULL, NULL),
                               (9100, '2026-12-08 12:00:00+00', 1, 0, 30, 0.50, NULL, '2026-12-08 12:01:00+00')
                        """);
                var migration = Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()).load();
                migration.migrate();
                try (var rows = sql.executeQuery("SELECT ended_at, client_price_per_km FROM trips ORDER BY id")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getBigDecimal("client_price_per_km")).as("Legacy finished trips use the specified default").isEqualByComparingTo("0.10");
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getBigDecimal("client_price_per_km")).as("Active trips have no applied price").isNull();
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getBigDecimal("client_price_per_km")).as("Cancelled trips have no applied price").isNull();
                }
                assertThatThrownBy(() -> sql.executeUpdate("UPDATE client_pricing SET price_per_km = 0"))
                        .as("Database also rejects non-positive pricing").isInstanceOf(java.sql.SQLException.class);
                assertThat(migration.migrate().migrationsExecuted).as("Restart preserves existing configuration").isZero();
            }
        }
    }
}
