package com.rayvolt.backend.repository;

import java.sql.DriverManager;
import java.util.LinkedHashMap;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("PT-55")
class SandboxAccountMigrationIT {
    @Test
    void upgradeFundsOnlyMissingEligibleAccountsAndNeverRefillsExistingBalances() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:18")) {
            postgres.start();
            Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .target("16").load().migrate();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                    var sql = connection.createStatement()) {
                sql.executeUpdate("INSERT INTO users (id, name, email, password_hash, role) "
                        + "SELECT n, 'Migration rider', 'migration-' || n || '@valdren.example', 'no-login', 'USER' "
                        + "FROM generate_series(9551, 9556) n");
                sql.executeUpdate("INSERT INTO trip_riders (id, category, enabled, valid_until) VALUES "
                        + "(9551, 'CONTRACTOR', true, '2099-12-31'), (9552, 'VISITOR', true, '2099-12-31'), "
                        + "(9553, 'WORKER', true, null), (9554, 'SECURITY_GUARD', true, null), "
                        + "(9555, 'CONTRACTOR', true, '2099-12-31'), (9556, 'VISITOR', true, '2099-12-31')");
                sql.executeUpdate("INSERT INTO deposit_accounts VALUES (9555, 0.00), (9556, 12.34)");
                var migration = Flyway.configure()
                        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()).load();
                migration.migrate();
                migration.migrate();
                Map<Long, String> balances = new LinkedHashMap<>();
                try (var rows = sql.executeQuery("SELECT rider_id, available_balance FROM deposit_accounts ORDER BY rider_id")) {
                    while (rows.next()) balances.put(rows.getLong(1), rows.getBigDecimal(2).toPlainString());
                }
                assertThat(balances).containsExactlyInAnyOrderEntriesOf(
                        Map.of(9551L, "40.00", 9552L, "40.00", 9555L, "0.00", 9556L, "12.34"));
            }
        }
    }
}
